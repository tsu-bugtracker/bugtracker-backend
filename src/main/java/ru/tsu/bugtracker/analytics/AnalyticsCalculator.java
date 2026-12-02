package ru.tsu.bugtracker.analytics;

import org.springframework.stereotype.Component;
import ru.tsu.bugtracker.analytics.dto.NamedCountDto;
import ru.tsu.bugtracker.analytics.dto.TrendPointDto;
import ru.tsu.bugtracker.bug.Bug;
import ru.tsu.bugtracker.bug.BugHistory;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Component
public class AnalyticsCalculator {

    private static final String UNASSIGNED_KEY = "UNASSIGNED";
    private static final String UNASSIGNED_LABEL = "Unassigned";
    private static final String UNKNOWN_KEY = "UNKNOWN";
    private static final String STATUS_FIELD = "status";
    private static final String IN_REVIEW = "IN_REVIEW";
    private static final String CLOSED = "CLOSED";
    private static final String RETURNED = "RETURNED";
    private static final String REOPENED = "REOPENED";

    public List<NamedCountDto> countByStatus(List<Bug> bugs) {
        Map<String, Long> counts = new LinkedHashMap<>();
        if (bugs != null) {
            for (Bug bug : bugs) {
                if (bug == null) {
                    continue;
                }
                String key = bug.getStatus() == null ? UNKNOWN_KEY : String.valueOf(bug.getStatus());
                counts.merge(key, 1L, Long::sum);
            }
        }
        return toSortedCounts(counts);
    }

    public List<NamedCountDto> countByPriority(List<Bug> bugs) {
        Map<String, Long> counts = new LinkedHashMap<>();
        if (bugs != null) {
            for (Bug bug : bugs) {
                if (bug == null) {
                    continue;
                }
                String key = bug.getPriority() == null ? UNKNOWN_KEY : String.valueOf(bug.getPriority());
                counts.merge(key, 1L, Long::sum);
            }
        }
        return toSortedCounts(counts);
    }

    public List<NamedCountDto> countByComponent(List<Bug> bugs) {
        Map<String, NamedCountDto> counts = new LinkedHashMap<>();
        if (bugs != null) {
            for (Bug bug : bugs) {
                if (bug == null) {
                    continue;
                }
                String key;
                String label;
                if (bug.getComponent() == null) {
                    key = UNASSIGNED_KEY;
                    label = UNASSIGNED_LABEL;
                } else {
                    key = bug.getComponent().getId() == null
                            ? Objects.toString(bug.getComponent().getName(), UNASSIGNED_KEY)
                            : String.valueOf(bug.getComponent().getId());
                    label = Objects.toString(bug.getComponent().getName(), key);
                }
                counts.merge(key, new NamedCountDto(key, label, 1L),
                        (existing, added) -> new NamedCountDto(key, existing.label(), existing.count() + added.count()));
            }
        }
        return sortNamedCounts(counts.values());
    }

    public List<NamedCountDto> countByAssignee(List<Bug> bugs) {
        Map<String, NamedCountDto> counts = new LinkedHashMap<>();
        if (bugs != null) {
            for (Bug bug : bugs) {
                if (bug == null) {
                    continue;
                }
                String key;
                String label;
                if (bug.getAssignee() == null) {
                    key = UNASSIGNED_KEY;
                    label = UNASSIGNED_LABEL;
                } else {
                    key = bug.getAssignee().getId() == null
                            ? Objects.toString(bug.getAssignee().getFullName(), UNASSIGNED_KEY)
                            : String.valueOf(bug.getAssignee().getId());
                    label = Objects.toString(bug.getAssignee().getFullName(), key);
                }
                counts.merge(key, new NamedCountDto(key, label, 1L),
                        (existing, added) -> new NamedCountDto(key, existing.label(), existing.count() + added.count()));
            }
        }
        return sortNamedCounts(counts.values());
    }

    public Double averageResolutionHours(List<Bug> bugs) {
        if (bugs == null || bugs.isEmpty()) {
            return null;
        }
        double totalHours = 0.0;
        long resolved = 0L;
        for (Bug bug : bugs) {
            if (bug == null || bug.getCreatedAt() == null || bug.getClosedAt() == null) {
                continue;
            }
            if (bug.getClosedAt().isBefore(bug.getCreatedAt())) {
                continue;
            }
            totalHours += Duration.between(bug.getCreatedAt(), bug.getClosedAt()).toMillis() / 3_600_000.0;
            resolved++;
        }
        if (resolved == 0L) {
            return null;
        }
        return round(totalHours / resolved, 2);
    }

    public Double averageVerificationHours(List<BugHistory> histories, Instant from, Instant to) {
        List<BugHistory> inRange = filterHistories(histories, from, to);
        if (inRange.isEmpty()) {
            return null;
        }

        Map<Object, List<BugHistory>> byBug = new LinkedHashMap<>();
        for (BugHistory history : inRange) {
            byBug.computeIfAbsent(history.getBug().getId(), ignored -> new ArrayList<>()).add(history);
        }

        double totalHours = 0.0;
        long verified = 0L;
        for (List<BugHistory> events : byBug.values()) {
            events.sort(Comparator.comparing(BugHistory::getCreatedAt));
            Instant reviewStartedAt = null;
            for (BugHistory event : events) {
                Instant eventTime = event.getCreatedAt().toInstant();
                if (isStatusTransition(event, IN_REVIEW)) {
                    reviewStartedAt = eventTime;
                } else if ((isStatusTransition(event, CLOSED) || isStatusTransition(event, RETURNED))
                        && reviewStartedAt != null) {
                    if (!eventTime.isBefore(reviewStartedAt)) {
                        totalHours += Duration.between(reviewStartedAt, eventTime).toMillis() / 3_600_000.0;
                        verified++;
                    }
                    reviewStartedAt = null;
                }
            }
        }

        if (verified == 0L) {
            return null;
        }
        return round(totalHours / verified, 2);
    }

    public double calculateReopenRate(List<Bug> bugs, List<BugHistory> histories, Instant from, Instant to) {
        int totalBugs = bugs == null ? 0 : bugs.size();
        if (totalBugs == 0) {
            return 0.0;
        }
        long reopened = countReopenedBugs(histories, from, to);
        return round(reopened / (double) totalBugs, 4);
    }

    public long countReopenedBugs(List<BugHistory> histories, Instant from, Instant to) {
        if (histories == null || histories.isEmpty()) {
            return 0L;
        }
        return histories.stream()
                .filter(Objects::nonNull)
                .filter(history -> history.getBug() != null && history.getBug().getId() != null)
                .filter(history -> history.getCreatedAt() != null)
                .filter(history -> isInRange(history.getCreatedAt().toInstant(), from, to))
                .filter(history -> isStatusTransition(history, REOPENED))
                .map(history -> history.getBug().getId())
                .distinct()
                .count();
    }

    public List<TrendPointDto> buildCreatedVsClosedTrend(List<Bug> bugs, LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to)) {
            return Collections.emptyList();
        }

        Map<LocalDate, long[]> counts = new LinkedHashMap<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            counts.put(date, new long[]{0L, 0L});
        }

        if (bugs != null) {
            for (Bug bug : bugs) {
                if (bug == null) {
                    continue;
                }
                if (bug.getCreatedAt() != null) {
                    LocalDate createdDate = bug.getCreatedAt().atZone(ZoneOffset.UTC).toLocalDate();
                    long[] created = counts.get(createdDate);
                    if (created != null) {
                        created[0]++;
                    }
                }
                if (bug.getClosedAt() != null) {
                    LocalDate closedDate = bug.getClosedAt().atZone(ZoneOffset.UTC).toLocalDate();
                    long[] closed = counts.get(closedDate);
                    if (closed != null) {
                        closed[1]++;
                    }
                }
            }
        }

        List<TrendPointDto> trend = new ArrayList<>(counts.size());
        counts.forEach((date, values) -> trend.add(new TrendPointDto(date, values[0], values[1])));
        return trend;
    }

    public Instant startOfDayUtc(LocalDate from) {
        return from.atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    public Instant endOfDayExclusiveUtc(LocalDate to) {
        return to.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    public boolean isInRange(Instant ts, Instant start, Instant endExclusive) {
        if (ts == null) {
            return false;
        }
        if (start != null && ts.isBefore(start)) {
            return false;
        }
        return endExclusive == null || ts.isBefore(endExclusive);
    }

    private List<BugHistory> filterHistories(List<BugHistory> histories, Instant from, Instant to) {
        List<BugHistory> result = new ArrayList<>();
        if (histories == null) {
            return result;
        }
        for (BugHistory history : histories) {
            if (history == null
                    || history.getBug() == null
                    || history.getBug().getId() == null
                    || history.getCreatedAt() == null) {
                continue;
            }
            if (isInRange(history.getCreatedAt().toInstant(), from, to)) {
                result.add(history);
            }
        }
        return result;
    }

    private boolean isStatusTransition(BugHistory history, String newValue) {
        return history.getFieldName() != null
                && history.getFieldName().equalsIgnoreCase(STATUS_FIELD)
                && history.getNewValue() != null
                && history.getNewValue().equalsIgnoreCase(newValue);
    }

    private List<NamedCountDto> toSortedCounts(Map<String, Long> counts) {
        List<NamedCountDto> result = new ArrayList<>(counts.size());
        counts.forEach((key, count) -> result.add(new NamedCountDto(key, key, count)));
        result.sort(Comparator.comparingLong(NamedCountDto::count).reversed()
                .thenComparing(NamedCountDto::key));
        return result;
    }

    private List<NamedCountDto> sortNamedCounts(Iterable<NamedCountDto> counts) {
        List<NamedCountDto> result = new ArrayList<>();
        counts.forEach(result::add);
        result.sort(Comparator.comparingLong(NamedCountDto::count).reversed()
                .thenComparing(NamedCountDto::key));
        return result;
    }

    private double round(double value, int scale) {
        return BigDecimal.valueOf(value)
                .setScale(scale, RoundingMode.HALF_UP)
                .doubleValue();
    }
}
