package ru.tsu.bugtracker.bug;

import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BugHistoryRepository extends JpaRepository<BugHistory, UUID> {

	Page<BugHistory> findAllByBugIdOrderByCreatedAtDesc(UUID bugId, Pageable pageable);

	@Query("select h from BugHistory h join fetch h.bug b where b.project.id = :projectId order by h.createdAt asc")
	List<BugHistory> findAllByProjectIdOrderByCreatedAtAsc(@Param("projectId") UUID projectId);

}
