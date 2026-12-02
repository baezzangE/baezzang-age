package com.club.clubsite.auth;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;

@Entity
class ArchiveSemester {
    @Id
    Integer id;

    protected ArchiveSemester() {}

    ArchiveSemester(int id) {
        this.id = id;
    }
}
