package ru.tsu.bugtracker.analytics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import ru.tsu.bugtracker.analytics.dto.SummaryAnalyticsDto;
import ru.tsu.bugtracker.analytics.dto.TrendPointDto;
import ru.tsu.bugtracker.bug.Bug;
import ru.tsu.bugtracker.bug.BugHistory;
import ru.tsu.bugtracker.bug.BugHistoryRepository;
import ru.tsu.bugtracker.bug.BugRepository;
import ru.tsu.bugtracker.bug.BugSupportService;
import ru.tsu.bugtracker.common.exception.BadRequestException;
import ru.tsu.bugtracker.common.exception.ForbiddenException;
import ru.tsu.bugtracker.project.Project;
import ru.tsu.bugtracker.project.ProjectAccessService;
import ru.tsu.bugtracker.project.ProjectMember;
import ru.tsu.bugtracker.project.ProjectMemberRepository;
import ru.tsu.bugtracker.project.ProjectRepository;

@ExtendWith(MockitoExtension.class)
class AnalyticsServiceTest {

	private final AnalyticsCalculator calculator = new AnalyticsCalculator();

	@Mock
	private ProjectAccessService projectAccessService;

	@Mock
	private BugRepository bugRepository;

	@Mock
	private BugHistoryRepository bugHistoryRepository;

	@Mock
	private BugSupportService bugSupportService;

	@Mock
	private ReportExportService reportExportService;

	@Mock
	private ProjectRepository projectRepository;

	@Mock
	private ProjectMemberRepository projectMemberRepository;

	@Test
	void calculator_averageResolutionAndVerificationHours() {
		Instant created = Instant.parse("2026-01-01T00:00:00Z");
		Bug resolved = bugWithLifetime(created, Instant.parse("2026-01-01T05:00:00Z"));
		Bug stillOpen = bugWithLifetime(created, null);

		assertEquals(5.0,
				calculator.averageResolutionHours(List.of(resolved, stillOpen)), 0.0001);
		assertNull(calculator.averageResolutionHours(List.of()));

		Bug bug = mock(Bug.class);
		when(bug.getId()).thenReturn(UUID.randomUUID());

		List<BugHistory> histories = List.of(
				statusHistory(bug, OffsetDateTime.of(2026, 1, 1, 10, 0, 0, 0, ZoneOffset.UTC),
						"IN_REVIEW"),
				statusHistory(bug, OffsetDateTime.of(2026, 1, 1, 12, 0, 0, 0, ZoneOffset.UTC),
						"CLOSED"));

		assertEquals(2.0, calculator.averageVerificationHours(histories, null, null), 0.0001);
	}

	@Test
	void calculator_reopenRateAndTrend() {
		Bug reopened = mock(Bug.class);
		when(reopened.getId()).thenReturn(UUID.randomUUID());
		List<Bug> bugs = List.of(reopened, mock(Bug.class), mock(Bug.class), mock(Bug.class));

		List<BugHistory> histories = List.of(
				statusHistory(reopened, OffsetDateTime.of(2026, 1, 1, 9, 0, 0, 0, ZoneOffset.UTC),
						"REOPENED"));

		assertEquals(0.25, calculator.calculateReopenRate(bugs, histories, null, null), 0.0001);

		Bug trendBug = mock(Bug.class);
		when(trendBug.getCreatedAt()).thenReturn(Instant.parse("2026-01-01T10:00:00Z"));
		when(trendBug.getClosedAt()).thenReturn(Instant.parse("2026-01-02T12:00:00Z"));

		List<TrendPointDto> trend = calculator.buildCreatedVsClosedTrend(
				List.of(trendBug), LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 2));

		assertEquals(2, trend.size());
		assertEquals(LocalDate.of(2026, 1, 1), trend.getFirst().date());
		assertEquals(1L, trend.getFirst().createdCount());
		assertEquals(0L, trend.getFirst().closedCount());
		assertEquals(LocalDate.of(2026, 1, 2), trend.get(1).date());
		assertEquals(0L, trend.get(1).createdCount());
		assertEquals(1L, trend.get(1).closedCount());
	}

	@Test
	void analyticsService_getProjectPeriodReport_throwsBadRequestWhenFromAfterTo() {
		UUID projectId = UUID.randomUUID();
		UUID userId = UUID.randomUUID();
		when(projectAccessService.requireProject(projectId)).thenReturn(mock(Project.class));

		AnalyticsService service = new AnalyticsService(
				projectAccessService,
				bugRepository,
				bugHistoryRepository,
				bugSupportService,
				calculator,
				reportExportService);

		assertThrows(BadRequestException.class, () -> service.getProjectPeriodReport(
				projectId,
				userId,
				LocalDate.of(2026, 1, 2),
				LocalDate.of(2026, 1, 1),
				null,
				null));
	}

	@Test
	void summaryAnalyticsService_throwsForbiddenForNonObserverAndReturnsForAdmin() {
		UUID userId = UUID.randomUUID();
		SummaryAnalyticsService service = new SummaryAnalyticsService(
				projectRepository,
				projectMemberRepository,
				bugRepository,
				bugHistoryRepository,
				bugSupportService,
				calculator);

		ProjectMember member = mock(ProjectMember.class);
		when(member.getRole()).thenReturn(null);
		when(projectMemberRepository.findAllByUserId(userId)).thenReturn(List.of(member));

		assertThrows(ForbiddenException.class,
				() -> service.getSummaryAnalytics(userId, false, null, null, null));

		UUID projectId = UUID.randomUUID();
		Project project = mock(Project.class);
		when(project.getId()).thenReturn(projectId);
		when(project.getName()).thenReturn("Test project");
		when(projectRepository.findAll()).thenReturn(List.of(project));
		when(bugRepository.findAllByProjectId(projectId)).thenReturn(List.of(mock(Bug.class)));
		when(bugHistoryRepository.findAllByProjectIdOrderByCreatedAtAsc(projectId))
				.thenReturn(List.of());

		SummaryAnalyticsDto summary = service.getSummaryAnalytics(userId, true, null, null, null);

		assertNotNull(summary);
		assertEquals(1L, summary.totalProjects());
		assertEquals(1L, summary.totalBugs());
		assertEquals(1L, summary.openBugs());
		assertEquals(0L, summary.closedBugs());
	}

	private Bug bugWithLifetime(Instant createdAt, Instant closedAt) {
		Bug bug = mock(Bug.class);
		when(bug.getCreatedAt()).thenReturn(createdAt);
		when(bug.getClosedAt()).thenReturn(closedAt);
		return bug;
	}

	private BugHistory statusHistory(Bug bug, OffsetDateTime createdAt, String newValue) {
		BugHistory history = mock(BugHistory.class);
		when(history.getBug()).thenReturn(bug);
		when(history.getCreatedAt()).thenReturn(createdAt);
		when(history.getFieldName()).thenReturn("status");
		when(history.getNewValue()).thenReturn(newValue);
		return history;
	}
}
