package com.club.clubsite.auth;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface ArchiveAttachmentRepository extends JpaRepository<ArchiveAttachment, Long> {
    @Query("""
            select new com.club.clubsite.auth.ArchiveFileInfo(a.id, a.course.id, a.exam, a.filename)
            from ArchiveAttachment a order by a.id
            """)
    List<ArchiveFileInfo> listFiles();

    long countByCourseIdAndIdIn(long courseId, Collection<Long> ids);

    @Modifying
    @Query("delete from ArchiveAttachment a where a.course.id = :courseId and a.id in :ids")
    void removeFiles(long courseId, Collection<Long> ids);

    @Modifying
    @Query("delete from ArchiveAttachment a where a.course.id = :courseId")
    void removeCourseFiles(long courseId);
}

record ArchiveFileInfo(Long id, Long courseId, ArchiveAttachment.Exam exam, String filename) {}
