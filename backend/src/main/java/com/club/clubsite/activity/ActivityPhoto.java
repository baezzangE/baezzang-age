package com.club.clubsite.activity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import java.util.UUID;

@Entity
class ActivityPhoto {
    @Id
    private UUID id;

    @Column(nullable = false, length = 24)
    private String contentType;

    @Lob
    @Column(nullable = false)
    private byte[] data;

    protected ActivityPhoto() {}

    ActivityPhoto(String contentType, byte[] data) {
        this.id = UUID.randomUUID();
        this.contentType = contentType;
        this.data = data;
    }

    UUID getId() { return id; }
    String getContentType() { return contentType; }
    byte[] getData() { return data; }
}
