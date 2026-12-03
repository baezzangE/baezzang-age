package com.club.clubsite.auth;

import jakarta.persistence.LockModeType;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface ArchiveCourseRepository extends JpaRepository<ArchiveCourse, Long> {
    @Query("select c from ArchiveCourse c order by c.academicYear desc, c.grade, c.semester, c.sortOrder, c.id")
    List<ArchiveCourse> findOrdered();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from ArchiveSemester s where s.id = :semester")
    ArchiveSemester lockSemester(int semester);
}
