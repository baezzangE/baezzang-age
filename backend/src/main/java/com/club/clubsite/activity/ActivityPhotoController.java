package com.club.clubsite.activity;

import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
class ActivityPhotoController {
    private final ActivityPhotoRepository photos;

    ActivityPhotoController(ActivityPhotoRepository photos) {
        this.photos = photos;
    }

    @GetMapping({ActivityService.PHOTO_PATH + "{id}", ActivityService.LEGACY_PHOTO_PATH + "{id}"})
    ResponseEntity<byte[]> photo(@PathVariable UUID id) {
        return photos.findById(id)
                .map(photo -> ResponseEntity.ok().contentType(MediaType.parseMediaType(photo.getContentType()))
                        .header("X-Content-Type-Options", "nosniff").body(photo.getData()))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
