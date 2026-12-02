package com.club.clubsite.auth;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/archive")
class ArchiveController {
    private final Path directory;

    ArchiveController(@Value("${club.archive.directory:}") String directory) {
        this.directory = directory.isBlank() ? null : Path.of(directory).toAbsolutePath().normalize();
    }

    @GetMapping
    ResponseEntity<Map<String, List<String>>> list() {
        if (directory == null) {
            return listResponse(List.of());
        }
        try (var entries = Files.list(directory)) {
            return listResponse(entries.filter(ArchiveController::isArchiveFile)
                    .map(file -> file.getFileName().toString()).sorted().toList());
        } catch (IOException | UncheckedIOException error) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "자료집을 불러오지 못했어요.", error);
        }
    }

    @GetMapping("/download")
    ResponseEntity<InputStreamResource> download(@RequestParam("filename") String filename) {
        if (directory == null || !isVisibleFilename(filename)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        Path file;
        try {
            file = directory.resolve(filename);
        } catch (InvalidPathException error) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, null, error);
        }
        if (!directory.equals(file.getParent()) || !isArchiveFile(file)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }

        var disposition = ContentDisposition.attachment().filename(filename, StandardCharsets.UTF_8).build();
        try {
            var resource = new InputStreamResource(Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS));
            return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                    .contentType(MediaType.APPLICATION_OCTET_STREAM)
                    .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                    .body(resource);
        } catch (NoSuchFileException | AccessDeniedException error) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, null, error);
        } catch (IOException error) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "자료를 내려받지 못했어요.", error);
        }
    }

    private static ResponseEntity<Map<String, List<String>>> listResponse(List<String> files) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("files", files));
    }

    private static boolean isArchiveFile(Path file) {
        return isVisibleFilename(file.getFileName().toString())
                && Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS);
    }

    private static boolean isVisibleFilename(String filename) {
        return !filename.startsWith(".") && !filename.contains("/") && !filename.contains("\\")
                && filename.chars().noneMatch(Character::isISOControl);
    }
}
