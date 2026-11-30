package com.club.clubsite.activity;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.CONTENT_TOO_LARGE;
import static org.springframework.http.HttpStatus.NOT_FOUND;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
class ActivityService {
    static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    static final String PHOTO_PATH = "/activity-photos/";
    static final String LEGACY_PHOTO_PATH = "/api/activity-photos/";
    private static final int MAX_PHOTOS = 10;
    private static final int MAX_PHOTO_SIZE = 8 * 1024 * 1024;

    private final ActivityRepository activities;
    private final ActivityPhotoRepository photos;
    private final ActivityImageRepository images;

    ActivityService(ActivityRepository activities, ActivityPhotoRepository photos, ActivityImageRepository images) {
        this.activities = activities;
        this.photos = photos;
        this.images = images;
    }

    @Transactional
    public ActivityController.ActivityResponse create(ActivityController.ActivityInput input, List<MultipartFile> files) {
        return saveNew(input, files, null);
    }

    @Transactional
    public ActivityController.ActivityResponse importSqlite(UUID importId, ActivityController.ActivityInput input,
                                                             List<MultipartFile> files) {
        return activities.findBySqliteImportId(importId).map(ActivityController.ActivityResponse::from)
                .orElseGet(() -> saveNew(input, files, importId));
    }

    private ActivityController.ActivityResponse saveNew(ActivityController.ActivityInput input,
                                                        List<MultipartFile> files, UUID importId) {
        List<String> urls = prepareImages(input, files, List.of());
        Activity activity = new Activity(input.title().strip(), input.content(), input.activityDate(), urls);
        activity.setSqliteImportId(importId);
        return ActivityController.ActivityResponse.from(activities.save(activity));
    }

    @Transactional
    public ActivityController.ActivityResponse update(long id, ActivityController.ActivityInput input,
                                                       List<MultipartFile> files, String ifMatch) {
        Activity activity = findForUpdate(id);
        checkRevision(activity, ifMatch);
        if (input.activityDate() == null) {
            input = new ActivityController.ActivityInput(input.title(), input.content(), activity.getActivityDate(),
                    input.imageUrl(), input.imageUrls());
        }
        List<String> previous = activity.getImageUrls();
        if (ifMatch != null && !previous.containsAll(input.imageUrls())) {
            throw new ResponseStatusException(BAD_REQUEST, "현재 게시물에 포함된 사진만 유지할 수 있어요.");
        }
        List<String> urls = prepareImages(input, files, previous);
        activity.advanceRevision();
        activity.replaceDetails(input.title().strip(), input.content(), input.activityDate());
        if (!previous.equals(urls)) {
            activity.clearImages();
            activities.flush();
            activity.addImages(urls);
            activities.flush();
            removePhotos(previous, urls);
        }
        return ActivityController.ActivityResponse.from(activity);
    }

    @Transactional
    public void delete(long id, String ifMatch) {
        Activity activity = findForUpdate(id);
        checkRevision(activity, ifMatch);
        List<String> previous = activity.getImageUrls();
        activities.delete(activity);
        activities.flush();
        removePhotos(previous, List.of());
    }

    private void checkRevision(Activity activity, String ifMatch) {
        if (ifMatch != null && !ifMatch.equals("\"" + activity.getRevision() + "\"")) {
            throw new ResponseStatusException(CONFLICT,
                    "게시물이 변경되었어요. 목록을 새로 불러온 뒤 다시 시도해 주세요.");
        }
    }

    private Activity findForUpdate(long id) {
        return activities.findForUpdate(id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
    }

    private List<String> prepareImages(ActivityController.ActivityInput input, List<MultipartFile> files,
                                       List<String> previous) {
        LocalDate date = input.activityDate();
        if (date.getYear() < 1000 || date.getYear() > 9999) {
            throw new ResponseStatusException(BAD_REQUEST, "Invalid activity year");
        }
        if (input.imageUrl() != null && input.imageUrls() != null) {
            throw new ResponseStatusException(BAD_REQUEST, "Use either imageUrls or imageUrl");
        }
        List<String> urls = new ArrayList<>();
        if (input.imageUrls() != null) {
            urls.addAll(input.imageUrls());
        } else if (input.imageUrl() != null) {
            urls.add(input.imageUrl());
        }
        if (urls.size() + files.size() > MAX_PHOTOS) {
            throw new ResponseStatusException(BAD_REQUEST, "At most 10 photos are allowed");
        }
        for (String url : urls) {
            if (!isExternalUrl(url) && !previous.contains(url)) {
                throw new ResponseStatusException(BAD_REQUEST, "Invalid photo URL");
            }
        }
        for (MultipartFile file : files) {
            ActivityPhoto photo = photos.save(readPhoto(file));
            urls.add(PHOTO_PATH + photo.getId());
        }
        return urls;
    }

    private boolean isExternalUrl(String value) {
        try {
            URI uri = URI.create(value);
            return ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null && uri.getUserInfo() == null;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private ActivityPhoto readPhoto(MultipartFile file) {
        if (file.isEmpty()) throw new ResponseStatusException(BAD_REQUEST, "빈 사진 파일은 올릴 수 없어요.");
        if (file.getSize() > MAX_PHOTO_SIZE) {
            throw new ResponseStatusException(CONTENT_TOO_LARGE,
                    "사진 한 장은 8MB까지 등록할 수 있어요.");
        }
        try {
            byte[] data = file.getBytes();
            try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(data))) {
                var readers = ImageIO.getImageReaders(stream);
                if (readers.hasNext()) {
                    var reader = readers.next();
                    try {
                        String type = switch (reader.getFormatName().toLowerCase(Locale.ROOT)) {
                            case "jpeg" -> "image/jpeg";
                            case "png" -> "image/png";
                            case "webp" -> "image/webp";
                            default -> null;
                        };
                        reader.setInput(stream, false, true);
                        if (type != null && matchesDeclaredType(file.getContentType(), type)
                                && (long) reader.getWidth(0) * reader.getHeight(0) <= 40_000_000) {
                            var options = reader.getDefaultReadParam();
                            options.setSourceSubsampling(8, 8, 0, 0);
                            reader.read(0, options);
                            return new ActivityPhoto(type, data);
                        }
                    } finally {
                        reader.dispose();
                    }
                }
            }
        } catch (IOException ex) {
            throw new ResponseStatusException(BAD_REQUEST, "Unable to read photo");
        }
        throw new ResponseStatusException(BAD_REQUEST, "JPG, PNG, WebP 사진만 올릴 수 있어요. 사진은 4천만 픽셀 이하여야 해요.");
    }

    private boolean matchesDeclaredType(String declared, String actual) {
        return declared == null || "application/octet-stream".equalsIgnoreCase(declared)
                || actual.equalsIgnoreCase(declared);
    }

    private void removePhotos(List<String> previous, List<String> retained) {
        previous.stream().distinct().filter(url -> !retained.contains(url))
                .map(this::localPhotoId).filter(Objects::nonNull).distinct()
                .forEach(id -> {
                    List<String> aliases = List.of(PHOTO_PATH + id, LEGACY_PHOTO_PATH + id);
                    if (!images.existsByImageUrlIn(aliases) && !activities.existsByLegacyImageUrlIn(aliases)) {
                        photos.deleteById(id);
                    }
                });
    }

    private UUID localPhotoId(String url) {
        String prefix = url.startsWith(PHOTO_PATH) ? PHOTO_PATH : LEGACY_PHOTO_PATH;
        if (!url.startsWith(prefix)) return null;
        try {
            return UUID.fromString(url.substring(prefix.length()));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
