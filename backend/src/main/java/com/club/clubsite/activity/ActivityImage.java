package com.club.clubsite.activity;

import jakarta.persistence.*;

@Entity
@Table(name = "activity_image", uniqueConstraints = @UniqueConstraint(
        name = "uk_activity_image_order", columnNames = {"activity_id", "sort_order"}))
class ActivityImage {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "activity_id", nullable = false)
    private Activity activity;

    @Column(name = "image_url", nullable = false, length = 2048)
    private String imageUrl;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    protected ActivityImage() {}

    ActivityImage(Activity activity, String imageUrl, int sortOrder) {
        this.activity = activity;
        this.imageUrl = imageUrl;
        this.sortOrder = sortOrder;
    }

    String getImageUrl() {
        return imageUrl;
    }
}
