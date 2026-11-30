package com.club.clubsite.activity;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/activities")
class ActivityController {
    private final ActivityRepository activities;

    private final ActivityService service;

    ActivityController(ActivityRepository activities, ActivityService service) {
        this.activities = activities;
        this.service = service;
    }

    @GetMapping("/years")
    List<Integer> years() {
        return activities.findYears();
    }

    @GetMapping
    List<ActivityResponse> list(@RequestParam @Pattern(regexp = "[1-9][0-9]{3}") String year) {
        int value = Integer.parseInt(year);
        return activities.findForYear(LocalDate.of(value, 1, 1), LocalDate.of(value, 12, 31)).stream().map(ActivityResponse::from).toList();
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    ActivityResponse create(@Valid @RequestBody ActivityInput input) {
        return service.create(input, List.of());
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    ActivityResponse createWithPhotos(@Valid @RequestPart("activity") ActivityInput input,
                                      @RequestPart(name = "photos", required = false) List<MultipartFile> photos) {
        return service.create(input, photos == null ? List.of() : photos);
    }

    @PutMapping(value = "/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ActivityResponse update(@PathVariable long id, @Valid @RequestPart("activity") ActivityInput input,
                            @RequestPart(name = "photos", required = false) List<MultipartFile> photos) {
        return service.update(id, input, photos == null ? List.of() : photos, null);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable long id) {
        service.delete(id, null);
    }

    record ActivityInput(@NotBlank @Size(max = 100) String title, @Size(max = 3000) String content,
                         @NotNull LocalDate activityDate, @Size(max = 2048) String imageUrl,
                         List<@NotNull @Size(max = 2048) String> imageUrls) {}

    record ActivityResponse(Long id, String title, String content, LocalDate activityDate,
                            String imageUrl, List<String> imageUrls, long revision) {
        static ActivityResponse from(Activity activity) {
            List<String> urls = activity.getImageUrls();
            return new ActivityResponse(activity.getId(), activity.getTitle(), activity.getContent(),
                    activity.getActivityDate(), urls.isEmpty() ? null : urls.getFirst(), urls, activity.getRevision());
        }
    }
}
