package com.club.clubsite.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import org.hibernate.annotations.ColumnDefault;

@Entity
class ArchiveCourse {
    static final int LEGACY_YEAR = 2026;
    static final int LEGACY_GRADE = 1;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    @Column(nullable = false)
    @ColumnDefault("" + LEGACY_YEAR)
    int academicYear;

    @Column(nullable = false)
    @ColumnDefault("" + LEGACY_GRADE)
    int grade;

    int semester;
    int sortOrder;
    long revision;

    @Column(nullable = false, length = 120)
    String name;

    @Column(nullable = false, length = 100)
    String professor;

    @Column(nullable = false, length = 1000)
    String memo;

    protected ArchiveCourse() {}
}
