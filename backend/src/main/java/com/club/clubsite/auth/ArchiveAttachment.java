package com.club.clubsite.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.ManyToOne;

@Entity
class ArchiveAttachment {
    enum Exam { MIDTERM, FINAL }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    ArchiveCourse course;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    Exam exam;

    @Column(nullable = false, length = 255)
    String filename;

    @Column(nullable = false, length = 32)
    String contentType;

    @Lob
    @Column(nullable = false)
    byte[] data;

    protected ArchiveAttachment() {}

    ArchiveAttachment(ArchiveCourse course, Exam exam, String filename, String contentType, byte[] data) {
        this.course = course;
        this.exam = exam;
        this.filename = filename;
        this.contentType = contentType;
        this.data = data;
    }
}
