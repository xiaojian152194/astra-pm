package com.astra.pm.worklog;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public interface WorklogRepository extends JpaRepository<Worklog, Long> {

    List<Worklog> findByTaskIdOrderByWorkDateDesc(Long taskId);

    List<Worklog> findByProjectIdAndWorkDateBetween(Long projectId, LocalDate from, LocalDate to);

    List<Worklog> findByUserIdAndWorkDateBetween(Long userId, LocalDate from, LocalDate to);

    @Query("select coalesce(sum(w.hours), 0) from Worklog w where w.taskId = :taskId")
    BigDecimal sumHoursByTask(@Param("taskId") Long taskId);

    @Query("select w.userId, coalesce(sum(w.hours), 0) from Worklog w " +
            "where w.projectId = :projectId and w.workDate between :from and :to group by w.userId")
    List<Object[]> sumHoursByUser(@Param("projectId") Long projectId,
                                  @Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("select w.workDate, coalesce(sum(w.hours), 0) from Worklog w " +
            "where w.projectId = :projectId and w.workDate between :from and :to group by w.workDate order by w.workDate")
    List<Object[]> sumHoursByDate(@Param("projectId") Long projectId,
                                  @Param("from") LocalDate from, @Param("to") LocalDate to);

    void deleteByTaskId(Long taskId);

    void deleteByUserId(Long userId);

    void deleteByTaskIdIn(java.util.Collection<Long> taskIds);
}
