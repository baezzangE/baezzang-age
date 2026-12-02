package com.club.clubsite.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;

@Entity
class ArchiveCourse {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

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
