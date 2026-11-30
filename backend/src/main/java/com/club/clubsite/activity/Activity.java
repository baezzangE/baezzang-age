package com.club.clubsite.activity;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

@Entity
public class Activity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 120)
    private String title;

    @Column(length = 3000)
    private String content;

    @Column(nullable = false)
    private LocalDate activityDate;

    private Long revision = 1L;

    @Column(name = "sqlite_import_id", unique = true)
    private UUID sqliteImportId;

    @Column(name = "image_url", length = 2048)
    private String legacyImageUrl;

    @OneToMany(mappedBy = "activity", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private List<ActivityImage> images = new ArrayList<>();

    protected Activity() {}

    public Activity(String title, String content, LocalDate activityDate, List<String> imageUrls) {
        replaceDetails(title, content, activityDate);
        addImages(imageUrls);
    }

    void setSqliteImportId(UUID sqliteImportId) {
        this.sqliteImportId = sqliteImportId;
    }

    void replaceDetails(String title, String content, LocalDate activityDate) {
        this.title = title;
        this.content = content;
        this.activityDate = activityDate;
    }

    long getRevision() {
        return revision == null ? 0 : revision;
    }

    void advanceRevision() {
        revision = getRevision() + 1;
    }

    void clearImages() {
        images.clear();
        legacyImageUrl = null;
    }

    void addImages(List<String> imageUrls) {
        int sortOrder = 1;
        for (String url : imageUrls) {
            images.add(new ActivityImage(this, url, sortOrder++));
        }
    }

    public Long getId() { return id; }
    public String getTitle() { return title; }
    public String getContent() { return content; }
    public LocalDate getActivityDate() { return activityDate; }
    public List<String> getImageUrls() {
        if (images.isEmpty() && legacyImageUrl != null && !legacyImageUrl.isBlank()) {
            return List.of(legacyImageUrl);
        }
        return images.stream().map(ActivityImage::getImageUrl).toList();
    }
}
