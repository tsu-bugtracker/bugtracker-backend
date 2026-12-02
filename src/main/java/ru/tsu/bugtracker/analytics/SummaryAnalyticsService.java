package ru.tsu.bugtracker.analytics;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ru.tsu.bugtracker.analytics.dto.ProjectAnalyticsBriefDto;
import ru.tsu.bugtracker.analytics.dto.SummaryAnalyticsDto;
import ru.tsu.bugtracker.bug.Bug;
import ru.tsu.bugtracker.bug.BugHistory;
import ru.tsu.bugtracker.bug.BugHistoryRepository;
import ru.tsu.bugtracker.bug.BugRepository;
import ru.tsu.bugtracker.bug.BugStatus;
import ru.tsu.bugtracker.bug.BugSupportService;
import ru.tsu.bugtracker.common.exception.BadRequestException;
import ru.tsu.bugtracker.common.exception.ForbiddenException;
import ru.tsu.bugtracker.common.exception.NotFoundException;
import ru.tsu.bugtracker.project.Project;
import ru.tsu.bugtracker.project.ProjectMember;
import ru.tsu.bugtracker.project.ProjectMemberRepository;
import ru.tsu.bugtracker.project.ProjectRepository;
import ru.tsu.bugtracker.project.ProjectRole;

/**
 * Builds the cross-project analytics summary available to observers and admins.
 */
@Service
@Transactional(readOnly = true)
public class SummaryAnalyticsService {

	private static final String OBSERVER_ONLY =
			"Summary analytics is available only for OBSERVER or ADMIN";

	private static final String PROJECT_NOT_OBSERVED =
			"Project is not available for summary analytics";

	private final ProjectRepository projectRepository;

	private final ProjectMemberRepository projectMemberRepository;

	private final BugRepository bugRepository;

	private final BugHistoryRepository bugHistoryRepository;

	private final BugSupportService bugSupportService;

	private final AnalyticsCalculator analyticsCalculator;

	public SummaryAnalyticsService(
			ProjectRepository projectRepository,
			ProjectMemberRepository projectMemberRepository,
			BugRepository bugRepository,
			BugHistoryRepository bugHistoryRepository,
			BugSupportService bugSupportService,
			AnalyticsCalculator analyticsCalculator) {
		this.projectRepository = projectRepository;
		this.projectMemberRepository = projectMemberRepository;
		this.bugRepository = bugRepository;
		this.bugHistoryRepository = bugHistoryRepository;
		this.bugSupportService = bugSupportService;
		this.analyticsCalculator = analyticsCalculator;
	}

	/**
	 * Aggregates bug analytics across the projects visible to the current user.
	 *
	 * @param userId    current user identifier
	 * @param isAdmin   whether the current user is an administrator
	 * @param projectId optional project filter
	 * @param from      optional start of the creation period (inclusive)
	 * @param to        optional end of the creation period (inclusive)
	 * @return cross-project analytics summary
	 */
	public SummaryAnalyticsDto getSummaryAnalytics(
			UUID userId, boolean isAdmin, UUID projectId, LocalDate from, LocalDate to) {
		if (from != null && to != null && from.isAfter(to)) {
			throw new BadRequestException("'from' must not be after 'to'");
		}

		List<Project> projects = isAdmin
				? resolveAdminProjects(projectId)
				: resolveObservedProjects(userId, projectId);

		Instant start = from == null ? null : this.analyticsCalculator.startOfDayUtc(from);
		Instant end = to == null ? null : this.analyticsCalculator.endOfDayExclusiveUtc(to);

		List<ProjectAnalyticsBriefDto> briefs = new ArrayList<>(projects.size());
		List<Bug> allBugs = new ArrayList<>();

		long totalBugs = 0L;
		long openBugs = 0L;
		long closedBugs = 0L;
		long overdueBugs = 0L;

		for (Project project : projects) {
			List<Bug> projectBugs = filterByCreatedAt(
					this.bugRepository.findAllByProjectId(project.getId()), start, end);
			List<BugHistory> histories =
					this.bugHistoryRepository.findAllByProjectIdOrderByCreatedAtAsc(project.getId());

			long projectTotal = projectBugs.size();
			long projectClosed = projectBugs.stream()
					.filter(bug -> bug.getStatus() == BugStatus.CLOSED)
					.count();
			long projectOpen = projectTotal - projectClosed;
			long projectOverdue = projectBugs.stream()
					.filter(this.bugSupportService::isOverdue)
					.count();
			double reopenRate = this.analyticsCalculator.calculateReopenRate(
					projectBugs, histories, start, end);

			briefs.add(new ProjectAnalyticsBriefDto(
					project.getId(),
					project.getName(),
					projectTotal,
					projectOpen,
					projectClosed,
					projectOverdue,
					reopenRate));

			allBugs.addAll(projectBugs);
			totalBugs += projectTotal;
			openBugs += projectOpen;
			closedBugs += projectClosed;
			overdueBugs += projectOverdue;
		}

		Double avgResolutionTimeHours = this.analyticsCalculator.averageResolutionHours(allBugs);

		return new SummaryAnalyticsDto(
				projects.size(),
				totalBugs,
				openBugs,
				closedBugs,
				overdueBugs,
				avgResolutionTimeHours,
				briefs);
	}

	private List<Project> resolveAdminProjects(UUID projectId) {
		if (projectId != null) {
			return List.of(this.projectRepository.findById(projectId)
					.orElseThrow(() -> new NotFoundException("Project not found")));
		}
		return this.projectRepository.findAll();
	}

	private List<Project> resolveObservedProjects(UUID userId, UUID projectId) {
		List<Project> observed = this.projectMemberRepository.findAllByUserId(userId).stream()
				.filter(member -> member.getRole() == ProjectRole.OBSERVER)
				.map(ProjectMember::getProject)
				.toList();
		if (observed.isEmpty()) {
			throw new ForbiddenException(OBSERVER_ONLY);
		}
		if (projectId == null) {
			return observed;
		}
		return List.of(observed.stream()
				.filter(project -> projectId.equals(project.getId()))
				.findFirst()
				.orElseThrow(() -> new ForbiddenException(PROJECT_NOT_OBSERVED)));
	}

	private List<Bug> filterByCreatedAt(List<Bug> bugs, Instant start, Instant end) {
		if (start == null && end == null) {
			return bugs;
		}
		List<Bug> result = new ArrayList<>(bugs.size());
		for (Bug bug : bugs) {
			if (bug != null && this.analyticsCalculator.isInRange(bug.getCreatedAt(), start, end)) {
				result.add(bug);
			}
		}
		return result;
	}

}
