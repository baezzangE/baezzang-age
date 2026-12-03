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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

@RestController
@RequestMapping("/api/archive")
class ArchiveController {
    private static final Catalog EMPTY_CATALOG = new Catalog(List.of(), List.of());

    private final Path directory;
    private final ObjectMapper json;
    private final ArchiveService archive;

    ArchiveController(@Value("${club.archive.directory:}") String directory, ObjectMapper json, ArchiveService archive) {
        this.directory = directory.isBlank() ? null : Path.of(directory).toAbsolutePath().normalize();
        this.json = json;
        this.archive = archive;
    }

    @GetMapping("/files/{id}")
    ResponseEntity<byte[]> file(@PathVariable long id) {
        ArchiveAttachment file = archive.file(id);
        var disposition = MediaType.APPLICATION_OCTET_STREAM_VALUE.equals(file.contentType)
                ? ContentDisposition.attachment() : ContentDisposition.inline();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(file.contentType))
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.filename(file.filename, StandardCharsets.UTF_8).build().toString())
                .body(file.data);
    }

    @GetMapping
    ResponseEntity<ArchiveContents> list() {
        if (directory == null) {
            return listResponse(List.of(), EMPTY_CATALOG);
        }
        try (var entries = Files.list(directory)) {
            var files = entries.filter(ArchiveController::isArchiveFile)
                    .map(file -> file.getFileName().toString()).sorted().toList();
            return listResponse(files, readCatalog());
        } catch (IOException | UncheckedIOException | JacksonException error) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "자료집을 불러오지 못했어요.", error);
        }
    }

    private Catalog readCatalog() throws IOException {
        try (var input = Files.newInputStream(directory.resolve(".catalog.json"), LinkOption.NOFOLLOW_LINKS)) {
            Catalog catalog = json.readValue(input, Catalog.class);
            return catalog == null ? EMPTY_CATALOG : catalog;
        } catch (NoSuchFileException error) {
            return EMPTY_CATALOG;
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

    private ResponseEntity<ArchiveContents> listResponse(List<String> files, Catalog catalog) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new ArchiveContents(files, catalog.firstSemester(), catalog.secondSemester(), archive.list(),
                        ArchiveCourse.LEGACY_YEAR, ArchiveCourse.LEGACY_GRADE));
    }

    private static boolean isArchiveFile(Path file) {
        return isVisibleFilename(file.getFileName().toString())
                && Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS);
    }

    private static boolean isVisibleFilename(String filename) {
        return !filename.startsWith(".") && !filename.contains("/") && !filename.contains("\\")
                && filename.chars().noneMatch(Character::isISOControl);
    }

    record ArchiveContents(List<String> files, List<Course> firstSemester, List<Course> secondSemester,
                           List<ArchiveService.CourseView> courses, int legacyAcademicYear, int legacyGrade) {}
    record Catalog(List<Course> firstSemester, List<Course> secondSemester) {}
    record Course(String name, String professor, List<String> midterm, List<String> finalExam, String memo) {}
}
