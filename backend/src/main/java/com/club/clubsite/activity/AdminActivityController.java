package com.club.clubsite.activity;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/activities")
class AdminActivityController {
    private final ActivityService service;

    AdminActivityController(ActivityService service) {
        this.service = service;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    ActivityController.ActivityResponse create(
            @RequestParam @NotBlank String title,
            @RequestParam(defaultValue = "") @Size(max = 2200) String content,
            @RequestParam(required = false) String activityDate,
            @RequestParam(required = false) List<MultipartFile> images) {
        List<MultipartFile> files = images == null ? List.of() : images;
        validateImages(files, 0);
        LocalDate date = activityDate == null ? LocalDate.now(ActivityService.SEOUL) : parseDate(activityDate);
        return service.create(new ActivityController.ActivityInput(trimTitle(title), content, date, null, List.of()), files);
    }

    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ActivityController.ActivityResponse importSqlite(
            @RequestParam UUID importId,
            @RequestParam @NotBlank String title,
            @RequestParam(defaultValue = "") @Size(max = 2200) String content,
            @RequestParam String activityDate,
            @RequestParam(required = false) List<MultipartFile> images) {
        List<MultipartFile> files = images == null ? List.of() : images;
        validateImages(files, 0);
        return service.importSqlite(importId, new ActivityController.ActivityInput(trimTitle(title), content, parseDate(activityDate),
                null, List.of()), files);
    }

    @PutMapping(value = "/{id}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ActivityController.ActivityResponse update(
            @PathVariable long id,
            @RequestHeader("If-Match") String ifMatch,
            @RequestParam @NotBlank String title,
            @RequestParam(defaultValue = "") @Size(max = 2200) String content,
            @RequestParam(required = false) String activityDate,
            @RequestParam MultiValueMap<String, String> fields,
            @RequestParam(required = false) List<MultipartFile> images) {
        List<MultipartFile> files = images == null ? List.of() : images;
        List<String> urls = fields.getOrDefault("retainedImageUrls", List.of());
        validateImages(files, urls.size());
        LocalDate date = activityDate == null ? null : parseDate(activityDate);
        return service.update(id, new ActivityController.ActivityInput(trimTitle(title), content, date, null, urls),
                files, ifMatch);
    }

    @DeleteMapping("/{id}")
    Map<String, Boolean> delete(@PathVariable long id, @RequestHeader("If-Match") String ifMatch) {
        service.delete(id, ifMatch);
        return Map.of("deleted", true);
    }

    private LocalDate parseDate(String value) {
        if (value.matches("[1-9][0-9]{3}-[0-9]{2}-[0-9]{2}")) {
            try {
                return LocalDate.parse(value);
            } catch (DateTimeParseException ignored) {
                // The format matches, but the calendar date does not exist.
            }
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "유효한 활동 날짜를 YYYY-MM-DD 형식으로 입력해 주세요.");
    }

    private String trimTitle(String title) {
        String trimmed = title.strip();
        if (trimmed.isEmpty() || trimmed.length() > 120) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "제목은 1자에서 120자까지 입력해 주세요.");
        }
        return trimmed;
    }

    private void validateImages(List<MultipartFile> files, int retained) {
        if (retained + files.size() > 8) {
            throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE, "사진은 최대 8장까지 등록할 수 있어요.");
        }
        if (files.stream().mapToLong(MultipartFile::getSize).sum() > 32L * 1024 * 1024) {
            throw new ResponseStatusException(HttpStatus.CONTENT_TOO_LARGE, "한 번에 32MB까지 올릴 수 있어요.");
        }
    }
}
