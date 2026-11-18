package com.astra.pm.task;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface TaskRepository extends JpaRepository<Task, Long>, JpaSpecificationExecutor<Task> {

    List<Task> findByProjectIdAndArchivedFalseOrderByBoardRankAsc(Long projectId);

    Page<Task> findByProjectIdAndArchivedFalse(Long projectId, Pageable pageable);

    Optional<Task> findByIdAndWorkspaceId(Long id, Long workspaceId);

    List<Task> findByParentIdOrderByCreatedAtAsc(Long parentId);

    List<Task> findByWorkspaceIdAndAssigneeIdAndArchivedFalse(Long workspaceId, Long assigneeId);

    List<Task> findByProjectIdAndStatusNotAndArchivedFalse(Long projectId, TaskStatus status);

    long countByProjectIdAndArchivedFalse(Long projectId);

    long countByProjectIdAndStatusAndArchivedFalse(Long projectId, TaskStatus status);

    List<Task> findByProjectIdAndCompletedAtAfterAndArchivedFalse(Long projectId, Instant after);

    List<Task> findByWorkspaceIdAndDueDateBeforeAndStatusNotInAndArchivedFalse(
            Long workspaceId, java.time.LocalDate date, List<TaskStatus> statuses);

    long countByWorkspaceIdAndStatusNotInAndDueDateBeforeAndArchivedFalse(
            Long workspaceId, List<TaskStatus> statuses, java.time.LocalDate date);

    @Query("select t from Task t where t.workspaceId = :wsId and t.archived = false " +
            "and (lower(t.title) like lower(concat('%', :kw, '%')) or lower(t.taskKey) like lower(concat('%', :kw, '%')))")
    List<Task> search(@Param("wsId") Long workspaceId, @Param("kw") String keyword, Pageable pageable);

    @Query("select t.status, count(t) from Task t where t.projectId = :projectId and t.archived = false group by t.status")
    List<Object[]> countByStatusGroup(@Param("projectId") Long projectId);

    @Query("select t.assigneeId, count(t) from Task t where t.projectId = :projectId and t.archived = false " +
            "and t.status not in ('DONE','CANCELLED') group by t.assigneeId")
    List<Object[]> countOpenByAssignee(@Param("projectId") Long projectId);

    @Query("select t from Task t where t.projectId = :projectId and t.status <> 'CANCELLED' and t.archived = false " +
            "and t.startDate is not null and t.dueDate is not null")
    List<Task> findGanttTasks(@Param("projectId") Long projectId);

    /** 删除账号时把指派给他的任务置为未指派 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Task t set t.assigneeId = null where t.assigneeId = :userId")
    int clearAssignee(@Param("userId") Long userId);

    List<Task> findByWorkspaceId(Long workspaceId);

    long countByWorkspaceIdAndArchivedFalse(Long workspaceId);

    void deleteByWorkspaceId(Long workspaceId);
}
