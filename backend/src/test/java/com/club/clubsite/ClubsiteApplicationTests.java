package com.club.clubsite;

import java.nio.file.Files;
import java.nio.file.Path;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:clubsite;MODE=MySQL",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "club.admin.email=publisher@example.com",
        "club.admin.password=integration-test-2026",
        "club.mail.from=sender@example.com"
})
@AutoConfigureMockMvc
class ClubsiteApplicationTests {
    private static final String ACTIVITY = """
            {"title":"Club meeting","activityDate":"2026-11-28",
             "imageUrls":["https://example.com/group.jpg","https://example.com/dinner.jpg"]}
            """;

    @TempDir static Path archiveDirectory;

    @DynamicPropertySource
    static void configureArchive(DynamicPropertyRegistry registry) {
        registry.add("club.archive.directory", () -> archiveDirectory.toString());
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @MockitoBean JavaMailSender mail;

    @BeforeEach
    void registerAccounts() {
        db.update("delete from archive_attachment");
        db.update("delete from archive_course");
        db.update("delete from activity_image");
        db.update("delete from activity_photo");
        db.update("delete from activity");
        db.update("delete from club_account where email = ?", "member@example.com");
        db.update("insert into club_account (email, code_attempts) values (?, 0)", "member@example.com");
    }

    @Test
    void onlyDesignatedMemberCanPublishAndPublicCanFilterByYear() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String token = csrf(session);
        mvc.perform(post("/api/activities").session(session).header("X-CSRF-TOKEN", token)
                        .contentType(MediaType.APPLICATION_JSON).content(ACTIVITY))
                .andExpect(status().isUnauthorized());

        loginAdmin(session, token);

        mvc.perform(post("/api/activities").session(session).header("X-CSRF-TOKEN", csrf(session))
                        .contentType(MediaType.APPLICATION_JSON).content(ACTIVITY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.imageUrls[0]").value("https://example.com/group.jpg"))
                .andExpect(jsonPath("$.imageUrls[1]").value("https://example.com/dinner.jpg"));

        mvc.perform(get("/api/activities/years")).andExpect(status().isOk())
                .andExpect(content().json("[2026]"));
        mvc.perform(get("/api/activities").param("year", "2026")).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].title").value("Club meeting"))
                .andExpect(jsonPath("$[0].imageUrl").value("https://example.com/group.jpg"))
                .andExpect(jsonPath("$[0].imageUrls[0]").value("https://example.com/group.jpg"))
                .andExpect(jsonPath("$[0].imageUrls[1]").value("https://example.com/dinner.jpg"));
        mvc.perform(get("/api/activities").param("year", "2025")).andExpect(status().isOk())
                .andExpect(content().json("[]"));

        String singlePhoto = """
                {"title":"Legacy JSON client","activityDate":"2025-12-01","imageUrl":"https://example.com/one.jpg"}
                """;
        mvc.perform(post("/api/activities").session(session).header("X-CSRF-TOKEN", csrf(session))
                        .contentType(MediaType.APPLICATION_JSON).content(singlePhoto))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.imageUrl").value("https://example.com/one.jpg"))
                .andExpect(jsonPath("$.imageUrls[0]").value("https://example.com/one.jpg"));
    }

    @Test
    void emailCodeOpensArchiveDownloadsAndGrantsMemberAccessOnly() throws Exception {
        String filename = "자료 100%.txt";
        Files.writeString(archiveDirectory.resolve(filename), "member-only archive data");
        Files.writeString(archiveDirectory.resolve(".hidden.txt"), "private config");
        Files.createDirectory(archiveDirectory.resolve("folder"));
        MockHttpSession session = new MockHttpSession();
        mvc.perform(get("/api/archive")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/archive/download").param("filename", filename))
                .andExpect(status().isUnauthorized());

        String token = csrf(session);
        String verification = requestVerification(session, "member@example.com", token);
        mvc.perform(post("/api/auth/email/verify").session(session).header("X-CSRF-TOKEN", token)
                        .contentType(MediaType.APPLICATION_JSON).content(verification))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/archive").session(session)).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.files.length()").value(1))
                .andExpect(jsonPath("$.files[0]").value(filename))
                .andExpect(jsonPath("$.firstSemester").isEmpty())
                .andExpect(jsonPath("$.secondSemester").isEmpty());

        Files.writeString(archiveDirectory.resolve(".catalog.json"), """
                {
                  "firstSemester": [{
                    "name": "1학기 테스트 과목",
                    "professor": "테스트 교수",
                    "midterm": ["자료 100%.txt"],
                    "memo": "참고 사항"
                  }],
                  "secondSemester": [{
                    "name": "2학기 테스트 과목",
                    "finalExam": ["자료 100%.txt"]
                  }]
                }
                """);
        mvc.perform(get("/api/archive")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/archive").session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.files.length()").value(1))
                .andExpect(jsonPath("$.firstSemester[0].name").value("1학기 테스트 과목"))
                .andExpect(jsonPath("$.firstSemester[0].professor").value("테스트 교수"))
                .andExpect(jsonPath("$.firstSemester[0].midterm[0]").value(filename))
                .andExpect(jsonPath("$.firstSemester[0].memo").value("참고 사항"))
                .andExpect(jsonPath("$.secondSemester[0].name").value("2학기 테스트 과목"))
                .andExpect(jsonPath("$.secondSemester[0].finalExam[0]").value(filename));
        mvc.perform(get("/api/archive/download").param("filename", filename).session(session))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_OCTET_STREAM))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().string("member-only archive data"));
        for (String invisible : List.of("missing.txt", ".hidden.txt", ".catalog.json", "folder", "../" + filename)) {
            mvc.perform(get("/api/archive/download").param("filename", invisible).session(session))
                    .andExpect(status().isNotFound());
        }

        String nextToken = csrf(session);
        mvc.perform(post("/api/activities").session(session).header("X-CSRF-TOKEN", nextToken)
                        .contentType(MediaType.APPLICATION_JSON).content(ACTIVITY))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/activities/1").session(session).header("X-CSRF-TOKEN", nextToken))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/email/verify").session(session).header("X-CSRF-TOKEN", nextToken)
                        .contentType(MediaType.APPLICATION_JSON).content(verification))
                .andExpect(status().isUnauthorized());

        mvc.perform(post("/api/auth/logout").session(session).header("X-CSRF-TOKEN", nextToken))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/archive/download").param("filename", filename))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void existingPhotoRemainsVisibleAndCanBeBackfilledOnce() throws Exception {
        String url = "https://example.com/legacy.jpg";
        db.update("insert into activity (title, activity_date, image_url) values (?, ?, ?)",
                "Legacy activity", java.time.LocalDate.of(2024, 1, 1), url);

        mvc.perform(get("/api/activities").param("year", "2024"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].imageUrls[0]").value(url));

        String backfill = Files.readString(Path.of("scripts/backfill-activity-images.sql"));
        assertEquals(1, db.update(backfill));
        assertEquals(0, db.update(backfill));
        assertEquals(url, db.queryForObject("""
                select i.image_url from activity_image i join activity a on a.id = i.activity_id
                where a.title = 'Legacy activity' and i.sort_order = 1
                """, String.class));
    }

    @Test
    void adminManagesCourseOrderAndMemberExamFiles() throws Exception {
        String coursesPath = "/api/admin/archive/courses";
        byte[] pdf = "%PDF-1.4\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        var midterm = new MockMultipartFile("midtermFiles", "중간고사.pdf", "application/pdf", pdf);
        var finalExam = new MockMultipartFile("finalFiles", "기말고사.html", "text/html", "exam".getBytes());
        var member = new MockHttpSession();
        String memberToken = csrf(member);
        String code = requestVerification(member, "member@example.com", memberToken);
        mvc.perform(post("/api/auth/email/verify").session(member).header("X-CSRF-TOKEN", memberToken)
                        .contentType(MediaType.APPLICATION_JSON).content(code))
                .andExpect(status().isNoContent());
        mvc.perform(get(coursesPath).session(member)).andExpect(status().isForbidden());
        mvc.perform(get("/api/archive").session(member)).andExpect(jsonPath("$.courses").isEmpty());

        var admin = new MockHttpSession();
        loginAdmin(admin, csrf(admin));
        String token = csrf(admin);
        mvc.perform(multipart(coursesPath).file(midterm).file(finalExam).param("semester", "1").param("position", "1")
                        .param("academicYear", "2026").param("grade", "1")
                        .param("name", "자료구조").param("professor", "교수 이름").param("memo", "실습 포함")
                        .session(admin).header("X-CSRF-TOKEN", token))
                .andExpect(status().isCreated());
        mvc.perform(multipart(coursesPath).param("semester", "1").param("position", "1").param("name", "프로그래밍")
                        .param("academicYear", "2026").param("grade", "1")
                        .session(admin).header("X-CSRF-TOKEN", token))
                .andExpect(status().isCreated());
        mvc.perform(multipart(coursesPath).param("semester", "2").param("position", "1").param("name", "운영체제")
                        .param("academicYear", "2025").param("grade", "3")
                        .session(admin).header("X-CSRF-TOKEN", token))
                .andExpect(status().isCreated());

        var result = mvc.perform(get(coursesPath).session(admin))
                .andExpect(jsonPath("$[0].name").value("프로그래밍"))
                .andExpect(jsonPath("$[1].name").value("자료구조"))
                .andExpect(jsonPath("$[1].position").value(2))
                .andExpect(jsonPath("$[2].position").value(1))
                .andExpect(jsonPath("$[2].academicYear").value(2025))
                .andExpect(jsonPath("$[2].grade").value(3))
                .andReturn();
        var course = json.readTree(result.getResponse().getContentAsString()).get(1);
        long courseId = course.get("id").asLong();
        long midtermId = course.get("midtermAttachments").get(0).get("id").asLong();
        long finalId = course.get("finalAttachments").get(0).get("id").asLong();
        String revision = "\"" + course.get("revision").asLong() + "\"";
        String midtermPath = "/api/archive/files/" + midtermId;
        String finalPath = "/api/archive/files/" + finalId;
        mvc.perform(get(midtermPath)).andExpect(status().isUnauthorized());
        mvc.perform(get(midtermPath).session(member)).andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.startsWith("inline")))
                .andExpect(content().contentType(MediaType.APPLICATION_PDF)).andExpect(content().bytes(pdf));
        mvc.perform(get(finalPath).session(member)).andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.startsWith("attachment")))
                .andExpect(content().contentType(MediaType.APPLICATION_OCTET_STREAM));

        mvc.perform(multipart(HttpMethod.PUT, coursesPath + "/{id}", courseId)
                        .param("semester", "2").param("position", "1").param("name", "자료구조 수정")
                        .param("academicYear", "2025").param("grade", "3")
                        .param("removeAttachmentIds", String.valueOf(finalId))
                        .session(admin).header("X-CSRF-TOKEN", token).header("If-Match", revision))
                .andExpect(status().isNoContent());
        mvc.perform(get(finalPath).session(member)).andExpect(status().isNotFound());
        var edited = mvc.perform(get("/api/archive").session(member))
                .andExpect(jsonPath("$.courses[0].position").value(1))
                .andExpect(jsonPath("$.courses[1].academicYear").value(2025))
                .andExpect(jsonPath("$.courses[1].grade").value(3))
                .andExpect(jsonPath("$.courses[1].semester").value(2))
                .andExpect(jsonPath("$.courses[1].position").value(1))
                .andExpect(jsonPath("$.courses[1].name").value("자료구조 수정"))
                .andExpect(jsonPath("$.courses[1].midtermAttachments[0].id").value(midtermId))
                .andExpect(jsonPath("$.courses[1].finalAttachments").isEmpty())
                .andExpect(jsonPath("$.courses[2].position").value(2)).andReturn();
        long updated = json.readTree(edited.getResponse().getContentAsString()).get("courses").get(1).get("revision").asLong();
        mvc.perform(delete(coursesPath + "/{id}", courseId).session(admin)
                        .header("X-CSRF-TOKEN", token).header("If-Match", "\"" + updated + "\""))
                .andExpect(status().isNoContent());
        mvc.perform(get(midtermPath).session(member)).andExpect(status().isNotFound());
        mvc.perform(get("/api/archive").session(member))
                .andExpect(jsonPath("$.courses.length()").value(2))
                .andExpect(jsonPath("$.courses[1].name").value("운영체제"))
                .andExpect(jsonPath("$.courses[1].position").value(1));
    }

    @Test
    void archiveUsesDefaultPeriodForPreviouslyStoredCourses() throws Exception {
        db.update("insert into archive_course (semester, sort_order, revision, name, professor, memo) values (?, ?, ?, ?, ?, ?)",
                1, 1, 0, "기존 과목", "", "");
        var admin = new MockHttpSession();
        loginAdmin(admin, csrf(admin));
        mvc.perform(get("/api/archive").session(admin))
                .andExpect(jsonPath("$.legacyAcademicYear").value(2026))
                .andExpect(jsonPath("$.legacyGrade").value(1))
                .andExpect(jsonPath("$.courses[0].academicYear").value(2026))
                .andExpect(jsonPath("$.courses[0].grade").value(1));
    }

    @Test
    void publisherCanUploadMultiplePhotosEditAndDelete() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String token = csrf(session);
        loginAdmin(session, token);
        mvc.perform(get("/api/auth/session").session(session))
                .andExpect(jsonPath("$.publisher").value(true));

        var buffer = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), "png", buffer);
        byte[] png = buffer.toByteArray();
        var metadata = new MockMultipartFile("activity", "", MediaType.APPLICATION_JSON_VALUE,
                json.writeValueAsBytes(java.util.Map.of("title", "Uploaded activity", "activityDate", "2023-11-29")));
        var result = mvc.perform(multipart("/api/activities")
                        .file(metadata)
                        .file(new MockMultipartFile("photos", "a.png", "image/png", png))
                        .file(new MockMultipartFile("photos", "b.png", "image/png", png))
                        .session(session).header("X-CSRF-TOKEN", csrf(session)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.imageUrls.length()").value(2))
                .andReturn();
        var post = json.readTree(result.getResponse().getContentAsString());
        long id = post.get("id").asLong();
        String keptPhoto = post.get("imageUrls").get(0).asString();
        String removedPhoto = post.get("imageUrls").get(1).asString();
        mvc.perform(get(keptPhoto)).andExpect(status().isOk()).andExpect(content().bytes(png));
        mvc.perform(get("/api" + keptPhoto)).andExpect(status().isOk()).andExpect(content().bytes(png));

        var updated = new MockMultipartFile("activity", "", MediaType.APPLICATION_JSON_VALUE,
                json.writeValueAsBytes(java.util.Map.of("title", "Updated activity", "activityDate", "2023-11-29",
                        "imageUrls", java.util.List.of(keptPhoto))));
        mvc.perform(multipart(HttpMethod.PUT, "/api/activities/{id}", id).file(updated)
                        .session(session).header("X-CSRF-TOKEN", csrf(session)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.title").value("Updated activity"))
                .andExpect(jsonPath("$.imageUrls[0]").value(keptPhoto));
        mvc.perform(get(removedPhoto)).andExpect(status().isNotFound());
        mvc.perform(get("/api/activities").param("year", "2023"))
                .andExpect(jsonPath("$[0].title").value("Updated activity"))
                .andExpect(jsonPath("$[0].imageUrls.length()").value(1));
        mvc.perform(delete("/api/activities/{id}", id).session(session).header("X-CSRF-TOKEN", csrf(session)))
                .andExpect(status().isNoContent());
        mvc.perform(get(keptPhoto)).andExpect(status().isNotFound());
        mvc.perform(get("/api/activities").param("year", "2023")).andExpect(content().json("[]"));
    }

    @Test
    void updatedFrontendCanImportThenEditAndRejectStaleChanges() throws Exception {
        MockHttpSession session = new MockHttpSession();
        mvc.perform(get("/api/admin/session").session(session))
                .andExpect(jsonPath("$.loggedIn").value(false));
        loginAdmin(session, csrf(session));
        String token = csrf(session);

        var buffer = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), "png", buffer);
        var photo = new MockMultipartFile("images", "photo.png", "image/png", buffer.toByteArray());
        var imported = multipart("/api/admin/activities/import").file(photo)
                .param("importId", "375b33ef-8790-4d67-8597-d00d704df22f")
                .param("title", "이전한 활동")
                .param("activityDate", "2022-11-30")
                .session(session).header("X-CSRF-TOKEN", token);
        var first = mvc.perform(imported).andExpect(status().isOk())
                .andExpect(jsonPath("$.imageUrls.length()").value(1)).andReturn();
        var repeat = mvc.perform(imported).andExpect(status().isOk()).andReturn();
        assertEquals(first.getResponse().getContentAsString(), repeat.getResponse().getContentAsString());

        var post = json.readTree(first.getResponse().getContentAsString());
        long id = post.get("id").asLong();
        String originalRevision = "\"" + post.get("revision").asString() + "\"";
        String image = post.get("imageUrls").get(0).asString();
        mvc.perform(multipart(HttpMethod.PUT, "/api/admin/activities/{id}", id)
                        .param("title", "이전 후 편집").param("retainedImageUrls", image)
                        .session(session).header("X-CSRF-TOKEN", token).header("If-Match", originalRevision))
                .andExpect(status().isOk()).andExpect(jsonPath("$.activityDate").value("2022-11-30"))
                .andExpect(jsonPath("$.imageUrls[0]").value(image));
        mvc.perform(delete("/api/admin/activities/{id}", id)
                        .session(session).header("X-CSRF-TOKEN", token).header("If-Match", originalRevision))
                .andExpect(status().isConflict());
        mvc.perform(get("/api/activities").param("year", "2022"))
                .andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].title").value("이전 후 편집"));
        mvc.perform(delete("/api/admin/session").session(session).header("X-CSRF-TOKEN", token))
                .andExpect(jsonPath("$.loggedIn").value(false));
    }

    @Test
    void adminCanSetActivityDateMoveToAnotherYearAndDelete() throws Exception {
        MockHttpSession session = new MockHttpSession();
        loginAdmin(session, csrf(session));
        String token = csrf(session);

        var created = mvc.perform(multipart("/api/admin/activities")
                        .param("title", "Year-end activity").param("activityDate", "2025-12-31")
                        .session(session).header("X-CSRF-TOKEN", token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.activityDate").value("2025-12-31")).andReturn();
        var post = json.readTree(created.getResponse().getContentAsString());
        long id = post.get("id").asLong();
        String revision = "\"" + post.get("revision").asLong() + "\"";
        mvc.perform(get("/api/activities/years")).andExpect(content().json("[2025]"));
        mvc.perform(get("/api/activities").param("year", "2025")).andExpect(jsonPath("$[0].id").value(id));

        var updated = mvc.perform(multipart(HttpMethod.PUT, "/api/admin/activities/{id}", id)
                        .param("title", "New-year activity").param("activityDate", "2026-01-01")
                        .session(session).header("X-CSRF-TOKEN", token).header("If-Match", revision))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.activityDate").value("2026-01-01")).andReturn();
        mvc.perform(get("/api/activities/years")).andExpect(content().json("[2026]"));
        mvc.perform(get("/api/activities").param("year", "2025")).andExpect(content().json("[]"));
        mvc.perform(get("/api/activities").param("year", "2026"))
                .andExpect(jsonPath("$[0].title").value("New-year activity"));

        long updatedRevision = json.readTree(updated.getResponse().getContentAsString()).get("revision").asLong();
        mvc.perform(delete("/api/admin/activities/{id}", id)
                        .session(session).header("X-CSRF-TOKEN", token).header("If-Match", "\"" + updatedRevision + "\""))
                .andExpect(status().isOk()).andExpect(jsonPath("$.deleted").value(true));
        mvc.perform(get("/api/activities").param("year", "2026")).andExpect(content().json("[]"));
        mvc.perform(get("/api/activities/years")).andExpect(content().json("[]"));
    }

    @Test
    void publicListsUseRealYearsAndDeterministicOrder() throws Exception {
        mvc.perform(get("/api/activities/years")).andExpect(content().json("[]"));
        mvc.perform(get("/api/activities").param("year", "2026")).andExpect(content().json("[]"));
        mvc.perform(get("/api/activities").param("year", "02026"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").isString());
        for (String title : List.of("old year", "same date first", "older date", "same date second")) {
            LocalDate date = switch (title) {
                case "old year" -> LocalDate.of(2025, 12, 31);
                case "older date" -> LocalDate.of(2026, 3, 1);
                default -> LocalDate.of(2026, 6, 1);
            };
            db.update("insert into activity (title, activity_date) values (?, ?)", title, date);
        }
        mvc.perform(get("/api/activities/years"))
                .andExpect(jsonPath("$[0]").value(2026)).andExpect(jsonPath("$[1]").value(2025));
        mvc.perform(get("/api/activities").param("year", "2026"))
                .andExpect(jsonPath("$[0].title").value("same date second"))
                .andExpect(jsonPath("$[1].title").value("same date first"))
                .andExpect(jsonPath("$[2].title").value("older date"))
                .andExpect(jsonPath("$[0].revision").isNumber())
                .andExpect(jsonPath("$[0].imageUrls").isEmpty());
    }

    @Test
    void adminSessionRequiresCsrfAndRotatesSessionId() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String token = csrf(session);
        mvc.perform(get("/api/auth/csrf").session(session))
                .andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(post("/api/admin/session").session(session)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").isString());
        mvc.perform(post("/api/admin/session").session(session).header("X-CSRF-TOKEN", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"publisher@example.com","password":"incorrect-password"}
                                """))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message").isString());
        String previousSessionId = session.getId();
        loginAdmin(session, token);
        org.junit.jupiter.api.Assertions.assertNotEquals(previousSessionId, session.getId());
        mvc.perform(delete("/api/admin/session").session(session).header("X-CSRF-TOKEN", token))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/admin/session").session(session).header("X-CSRF-TOKEN", csrf(session)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.loggedIn").value(false));
        mvc.perform(get("/api/admin/session")).andExpect(jsonPath("$.loggedIn").value(false));
    }

    @Test
    void adminCanCreateAndEditWithVerifiedJpegMimeAliases() throws Exception {
        var session = new MockHttpSession();
        loginAdmin(session, csrf(session));
        String token = csrf(session);
        var buffer = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(4, 4, BufferedImage.TYPE_INT_RGB), "jpeg", buffer);
        byte[] jpeg = buffer.toByteArray();

        var created = mvc.perform(multipart("/api/admin/activities")
                        .file(new MockMultipartFile("images", "photo.jpeg", "image/jpg", jpeg))
                        .param("title", "JPEG activity").param("activityDate", "2026-12-03")
                        .session(session).header("X-CSRF-TOKEN", token))
                .andExpect(status().isCreated()).andReturn();
        var original = json.readTree(created.getResponse().getContentAsString());
        long id = original.get("id").asLong();
        String revision = "\"" + original.get("revision").asLong() + "\"";
        String previousPhoto = original.get("imageUrls").get(0).asString();
        mvc.perform(get(previousPhoto)).andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_JPEG)).andExpect(content().bytes(jpeg));

        var edited = mvc.perform(multipart(HttpMethod.PUT, "/api/admin/activities/{id}", id)
                        .file(new MockMultipartFile("images", "progressive.jpeg", "image/pjpeg", jpeg))
                        .param("title", "Updated JPEG activity").param("retainedImageUrls", previousPhoto)
                        .session(session).header("X-CSRF-TOKEN", token).header("If-Match", revision))
                .andExpect(status().isOk()).andExpect(jsonPath("$.imageUrls.length()").value(2)).andReturn();
        String addedPhoto = json.readTree(edited.getResponse().getContentAsString()).get("imageUrls").get(1).asString();
        mvc.perform(get(addedPhoto)).andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_JPEG)).andExpect(content().bytes(jpeg));
    }

    @Test
    void adminValidatesPhotoLimitsOwnershipAndRollback() throws Exception {
        MockHttpSession session = new MockHttpSession();
        loginAdmin(session, csrf(session));
        String token = csrf(session);
        var buffer = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), "png", buffer);
        byte[] png = buffer.toByteArray();
        var good = new MockMultipartFile("images", "a.png", "image/png", png);
        var bad = new MockMultipartFile("images", "b.png", "image/png", new byte[] {1, 2, 3});
        mvc.perform(multipart("/api/admin/activities").file(good).file(bad).param("title", "invalid")
                        .session(session).header("X-CSRF-TOKEN", token))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").isString());
        assertEquals(0, db.queryForObject("select count(*) from activity_photo", Integer.class));
        assertEquals(0, db.queryForObject("select count(*) from activity", Integer.class));

        var oversize = new MockMultipartFile("images", "large.png", "image/png", png) {
            @Override public long getSize() { return 8L * 1024 * 1024 + 1; }
        };
        mvc.perform(multipart("/api/admin/activities").file(oversize).param("title", "oversize")
                        .session(session).header("X-CSRF-TOKEN", token))
                .andExpect(status().isPayloadTooLarge());
        var atLimit = new MockMultipartFile("images", "large.png", "image/png", png) {
            @Override public long getSize() { return 8L * 1024 * 1024; }
        };
        mvc.perform(multipart("/api/admin/activities").file(atLimit).file(atLimit).file(atLimit)
                        .file(atLimit).file(good).param("title", "oversize request")
                        .session(session).header("X-CSRF-TOKEN", token))
                .andExpect(status().isPayloadTooLarge());

        mvc.perform(multipart("/api/admin/activities").param("title", "Invalid date")
                        .param("activityDate", "2026-02-29").session(session).header("X-CSRF-TOKEN", token))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").isString());

        var result = mvc.perform(multipart("/api/admin/activities").file(good).file(good).param("title", "  Two photos  ")
                        .session(session).header("X-CSRF-TOKEN", token))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.title").value("Two photos"))
                .andExpect(jsonPath("$.activityDate").value(LocalDate.now(ZoneId.of("Asia/Seoul")).toString()))
                .andReturn();
        var post = json.readTree(result.getResponse().getContentAsString());
        long id = post.get("id").asLong();
        String revision = "\"" + post.get("revision").asLong() + "\"";
        mvc.perform(multipart(HttpMethod.PUT, "/api/admin/activities/{id}", id)
                        .param("title", "wrong owner").param("retainedImageUrls", "https://example.com/other.png")
                        .session(session).header("X-CSRF-TOKEN", token).header("If-Match", revision))
                .andExpect(status().isBadRequest());
        mvc.perform(multipart(HttpMethod.PUT, "/api/admin/activities/{id}", id).param("title", "No photos")
                        .session(session).header("X-CSRF-TOKEN", token).header("If-Match", revision))
                .andExpect(status().isOk()).andExpect(jsonPath("$.imageUrls").isEmpty());
        assertEquals(0, db.queryForObject("select count(*) from activity_photo", Integer.class));
    }

    @Test
    void concurrentUpdatesWithSameRevisionOnlyCommitOnce() throws Exception {
        MockHttpSession first = new MockHttpSession();
        MockHttpSession second = new MockHttpSession();
        loginAdmin(first, csrf(first));
        loginAdmin(second, csrf(second));
        String firstToken = csrf(first);
        String secondToken = csrf(second);
        var result = mvc.perform(multipart("/api/admin/activities").param("title", "Same data")
                        .session(first).header("X-CSRF-TOKEN", firstToken))
                .andExpect(status().isCreated()).andReturn();
        var post = json.readTree(result.getResponse().getContentAsString());
        long id = post.get("id").asLong();
        String revision = "\"" + post.get("revision").asLong() + "\"";
        CountDownLatch start = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var left = executor.submit(() -> updateWhenReady(start, first, firstToken, id, revision));
            var right = executor.submit(() -> updateWhenReady(start, second, secondToken, id, revision));
            start.countDown();
            assertEquals(List.of(200, 409),
                    List.of(left.get(10, TimeUnit.SECONDS), right.get(10, TimeUnit.SECONDS)).stream().sorted().toList());
        }
        assertEquals(post.get("revision").asLong() + 1,
                db.queryForObject("select revision from activity where id = ?", Long.class, id));
    }

    private int updateWhenReady(CountDownLatch start, MockHttpSession session, String token,
                                long id, String revision) throws Exception {
        start.await();
        return mvc.perform(multipart(HttpMethod.PUT, "/api/admin/activities/{id}", id)
                        .param("title", "Same data").session(session)
                        .header("X-CSRF-TOKEN", token).header("If-Match", revision))
                .andReturn().getResponse().getStatus();
    }

    private void loginAdmin(MockHttpSession session, String token) throws Exception {
        mvc.perform(post("/api/admin/session").session(session).header("X-CSRF-TOKEN", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"  PUBLISHER@example.com  ","password":"integration-test-2026"}
                                """))
                .andExpect(status().isOk()).andExpect(jsonPath("$.loggedIn").value(true));
    }

    private String requestVerification(MockHttpSession session, String email, String token) throws Exception {
        mvc.perform(post("/api/auth/email/request").session(session).header("X-CSRF-TOKEN", token)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(java.util.Map.of("email", email))))
                .andExpect(status().isAccepted());

        var message = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail).send(message.capture());
        String code = message.getValue().getText().replaceFirst(".*?([0-9]{6}).*", "$1");
        return json.writeValueAsString(java.util.Map.of("email", email, "code", code));
    }

    private String csrf(MockHttpSession session) throws Exception {
        var response = mvc.perform(get("/api/auth/csrf").session(session))
                .andExpect(status().isOk()).andReturn().getResponse();
        return json.readTree(response.getContentAsString()).get("token").asString();
    }
}
