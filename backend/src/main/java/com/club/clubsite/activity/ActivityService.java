package com.club.clubsite.activity;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.NOT_FOUND;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
class ActivityService {
    static final String PHOTO_PATH = "/api/activity-photos/";
    private static final Pattern EXTERNAL_URL = Pattern.compile("https?://[^\\s]+");
    private static final int MAX_PHOTOS = 10;
    private static final int MAX_PHOTO_SIZE = 4 * 1024 * 1024;

    private final ActivityRepository activities;
    private final ActivityPhotoRepository photos;

    ActivityService(ActivityRepository activities, ActivityPhotoRepository photos) {
        this.activities = activities;
        this.photos = photos;
    }

    @Transactional
    public ActivityController.ActivityResponse create(ActivityController.ActivityInput input, List<MultipartFile> files) {
        List<String> urls = prepareImages(input, files, List.of());
        Activity activity = activities.save(new Activity(input.title().strip(), input.content(), input.activityDate(), urls));
        return ActivityController.ActivityResponse.from(activity);
    }

    @Transactional
    public ActivityController.ActivityResponse update(long id, ActivityController.ActivityInput input,
                                                       List<MultipartFile> files) {
        Activity activity = findForUpdate(id);
        List<String> previous = activity.getImageUrls();
        List<String> urls = prepareImages(input, files, previous);
        activity.replaceDetails(input.title().strip(), input.content(), input.activityDate());
        if (!previous.equals(urls)) {
            activity.clearImages();
            activities.flush();
            activity.addImages(urls);
            removePhotos(previous, urls);
        }
        return ActivityController.ActivityResponse.from(activity);
    }

    @Transactional
    public void delete(long id) {
        Activity activity = findForUpdate(id);
        List<String> previous = activity.getImageUrls();
        activities.delete(activity);
        removePhotos(previous, List.of());
    }

    private Activity findForUpdate(long id) {
        return activities.findForUpdate(id).orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
    }

    private List<String> prepareImages(ActivityController.ActivityInput input, List<MultipartFile> files,
                                       List<String> previous) {
        LocalDate date = input.activityDate();
        if (date.getYear() < 1000 || date.getYear() > 9998) {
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
            if (!EXTERNAL_URL.matcher(url).matches() && !previous.contains(url)) {
                throw new ResponseStatusException(BAD_REQUEST, "Invalid photo URL");
            }
        }
        for (MultipartFile file : files) {
            ActivityPhoto photo = photos.save(readPhoto(file));
            urls.add(PHOTO_PATH + photo.getId());
        }
        return urls;
    }

    private ActivityPhoto readPhoto(MultipartFile file) {
        if (file.isEmpty() || file.getSize() > MAX_PHOTO_SIZE) {
            throw new ResponseStatusException(BAD_REQUEST, "Photo must be between 1 byte and 4 MiB");
        }
        try {
            byte[] data = file.getBytes();
            try (var stream = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
                var readers = ImageIO.getImageReaders(stream);
                if (readers.hasNext()) {
                    var reader = readers.next();
                    try {
                        String type = switch (reader.getFormatName()) {
                            case "JPEG", "jpeg" -> "image/jpeg";
                            case "PNG", "png" -> "image/png";
                            default -> null;
                        };
                        reader.setInput(stream, true, true);
                        if (type != null && (long) reader.getWidth(0) * reader.getHeight(0) <= 40_000_000) {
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
        throw new ResponseStatusException(BAD_REQUEST, "Use a JPEG or PNG image up to 40 megapixels");
    }

    private void removePhotos(List<String> previous, List<String> retained) {
        previous.stream().distinct().filter(url -> url.startsWith(PHOTO_PATH) && !retained.contains(url))
                .map(url -> UUID.fromString(url.substring(PHOTO_PATH.length())))
                .forEach(photos::deleteById);
    }
}
