package com.club.clubsite.activity;

import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.Lock;

interface ActivityRepository extends JpaRepository<Activity, Long> {
    @Query("""
            select a from Activity a left join fetch a.images
            where a.activityDate between :start and :end
            order by a.activityDate desc, a.id desc
            """)
    List<Activity> findForYear(LocalDate start, LocalDate end);

    Optional<Activity> findBySqliteImportId(UUID sqliteImportId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Activity a where a.id = :id")
    Optional<Activity> findForUpdate(long id);

    boolean existsByLegacyImageUrlIn(List<String> urls);

    @Query("select distinct year(a.activityDate) from Activity a order by year(a.activityDate) desc")
    List<Integer> findYears();
}
