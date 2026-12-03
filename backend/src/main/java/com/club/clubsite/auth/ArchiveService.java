package com.club.clubsite.auth;

import jakarta.persistence.EntityManager;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
class ArchiveService implements ApplicationRunner {
    private static final Set<String> IMAGE_PREVIEWS = Set.of("image/png", "image/jpeg", "image/gif");
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final ArchiveCourseRepository courses;
    private final ArchiveAttachmentRepository attachments;
    private final EntityManager entities;

    ArchiveService(ArchiveCourseRepository courses, ArchiveAttachmentRepository attachments, EntityManager entities) {
        this.courses = courses;
        this.attachments = attachments;
        this.entities = entities;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        for (int semester = 1; semester <= 2; semester++) {
            if (entities.find(ArchiveSemester.class, semester) == null) {
                entities.persist(new ArchiveSemester(semester));
            }
        }
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<CourseView> list() {
        var ordered = courses.findOrdered();
        var files = attachments.listFiles().stream().collect(Collectors.groupingBy(ArchiveFileInfo::courseId));
        return ordered.stream().map(course -> {
            var courseFiles = files.getOrDefault(course.id, List.of());
            return new CourseView(course.id, course.revision, course.academicYear, course.grade, course.semester, course.sortOrder,
                    course.name, course.professor, course.memo, links(courseFiles, ArchiveAttachment.Exam.MIDTERM),
                    links(courseFiles, ArchiveAttachment.Exam.FINAL));
        }).toList();
    }

    @Transactional
    public void save(Long id, String ifMatch, CourseInput input) {
        lockSchedule();
        var ordered = courses.findOrdered();
        ArchiveCourse course = id == null ? new ArchiveCourse() : existing(id, ifMatch);
        var previousGroup = CourseGroup.of(course);
        int academicYear = input.academicYear() != null ? input.academicYear()
                : id == null ? LocalDate.now(SEOUL).getYear() : course.academicYear;
        int grade = input.grade() != null ? input.grade() : id == null ? ArchiveCourse.LEGACY_GRADE : course.grade;
        var destinationGroup = new CourseGroup(academicYear, grade, input.semester());
        var destination = groupCourses(ordered, destinationGroup, id);
        if (input.position() > destination.size() + 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "표 순서가 바뀌었어요. 목록을 새로고침한 뒤 위치를 선택해 주세요.");
        }

        course.academicYear = academicYear;
        course.grade = grade;
        course.semester = input.semester();
        course.name = input.name().strip();
        course.professor = text(input.professor());
        course.memo = text(input.memo());
        destination.add(input.position() - 1, course);
        renumber(destination, course);
        if (id != null) {
            course.revision++;
            if (!previousGroup.equals(destinationGroup)) {
                renumber(groupCourses(ordered, previousGroup, id), null);
            }
            removeFiles(id, input.removeAttachmentIds());
        } else {
            courses.save(course);
        }
        addFiles(course, ArchiveAttachment.Exam.MIDTERM, input.midtermFiles());
        addFiles(course, ArchiveAttachment.Exam.FINAL, input.finalFiles());
    }

    @Transactional
    public void delete(long id, String ifMatch) {
        lockSchedule();
        ArchiveCourse course = existing(id, ifMatch);
        var remaining = groupCourses(courses.findOrdered(), CourseGroup.of(course), id);
        attachments.removeCourseFiles(id);
        courses.delete(course);
        renumber(remaining, null);
    }

    ArchiveAttachment file(long id) {
        return attachments.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "자료를 찾을 수 없어요."));
    }

    private void lockSchedule() {
        // The semester rows serialize ordering changes even when both tables are empty.
        courses.lockSemester(1);
        courses.lockSemester(2);
    }

    private ArchiveCourse existing(long id, String ifMatch) {
        ArchiveCourse course = courses.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "과목을 찾을 수 없어요."));
        if (!("\"" + course.revision + "\"").equals(ifMatch)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "과목 정보가 변경됐어요. 목록을 새로고침해 주세요.");
        }
        return course;
    }

    private static ArrayList<ArchiveCourse> groupCourses(List<ArchiveCourse> ordered, CourseGroup group, Long excludedId) {
        return ordered.stream().filter(course -> !course.id.equals(excludedId) && group.equals(CourseGroup.of(course)))
                .collect(Collectors.toCollection(ArrayList::new));
    }

    private static void renumber(List<ArchiveCourse> ordered, ArchiveCourse edited) {
        int position = 0;
        for (ArchiveCourse course : ordered) {
            position++;
            if (course.sortOrder == position) continue;
            course.sortOrder = position;
            if (course != edited) course.revision++;
        }
    }

    private void removeFiles(long courseId, List<Long> requested) {
        if (requested == null || requested.isEmpty()) return;
        var ids = new HashSet<>(requested);
        if (attachments.countByCourseIdAndIdIn(courseId, ids) != ids.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "이 과목에 속한 자료만 삭제할 수 있어요.");
        }
        attachments.removeFiles(courseId, ids);
    }

    private void addFiles(ArchiveCourse course, ArchiveAttachment.Exam exam, List<MultipartFile> files) {
        if (files == null) return;
        for (MultipartFile file : files) {
            String filename = file.getOriginalFilename();
            if (file.isEmpty() && (filename == null || filename.isEmpty())) continue;
            if (file.isEmpty() || filename == null || filename.isBlank() || filename.length() > 255
                    || filename.contains("/") || filename.contains("\\") || filename.chars().anyMatch(Character::isISOControl)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "자료 파일 이름과 내용을 확인해 주세요.");
            }
            try {
                byte[] data = file.getBytes();
                attachments.save(new ArchiveAttachment(course, exam, filename, previewType(data), data));
            } catch (IOException error) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "자료 파일을 읽지 못했어요.", error);
            }
        }
    }

    private static String previewType(byte[] data) throws IOException {
        if (data.length >= 5 && new String(data, 0, 5, StandardCharsets.US_ASCII).equals("%PDF-")) {
            return MediaType.APPLICATION_PDF_VALUE;
        }
        String type = URLConnection.guessContentTypeFromStream(new ByteArrayInputStream(data));
        return type != null && IMAGE_PREVIEWS.contains(type) ? type : MediaType.APPLICATION_OCTET_STREAM_VALUE;
    }

    private static List<FileLink> links(List<ArchiveFileInfo> files, ArchiveAttachment.Exam exam) {
        return files.stream().filter(file -> file.exam() == exam)
                .map(file -> new FileLink(file.id(), file.filename())).toList();
    }

    private static String text(String value) {
        return value == null ? "" : value.strip();
    }

    private record CourseGroup(int academicYear, int grade, int semester) {
        static CourseGroup of(ArchiveCourse course) {
            return new CourseGroup(course.academicYear, course.grade, course.semester);
        }
    }

    record CourseInput(@Min(2000) @Max(9999) Integer academicYear, @Min(1) @Max(4) Integer grade,
                       @NotNull @Min(1) @Max(2) Integer semester, @NotNull @Min(1) Integer position,
                       @NotBlank @Size(max = 120) String name, @Size(max = 100) String professor,
                       @Size(max = 1000) String memo, List<MultipartFile> midtermFiles,
                       List<MultipartFile> finalFiles, List<Long> removeAttachmentIds) {}

    record CourseView(long id, long revision, int academicYear, int grade, int semester, int position,
                      String name, String professor, String memo,
                      List<FileLink> midtermAttachments, List<FileLink> finalAttachments) {}

    record FileLink(long id, String filename) {}
}
