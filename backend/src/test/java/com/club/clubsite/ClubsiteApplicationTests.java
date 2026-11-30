package com.club.clubsite;

import java.nio.file.Files;
import java.nio.file.Path;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
        "club.activities.publisher-emails=publisher@example.com",
        "club.mail.from=sender@example.com",
        "club.archive.url=https://example.com/archive"
})
@AutoConfigureMockMvc
class ClubsiteApplicationTests {
    private static final String ACTIVITY = """
            {"title":"Club meeting","activityDate":"2026-11-28",
             "imageUrls":["https://example.com/group.jpg","https://example.com/dinner.jpg"]}
            """;

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate db;
    @MockitoBean JavaMailSender mail;

    @BeforeEach
    void registerAccounts() {
        db.update("delete from club_account");
        db.update("insert into club_account (email, code_attempts) values (?, 0), (?, 0)",
                "publisher@example.com", "member@example.com");
    }

    @Test
    void onlyDesignatedMemberCanPublishAndPublicCanFilterByYear() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String token = csrf(session);
        mvc.perform(post("/api/activities").session(session).header("X-CSRF-TOKEN", token)
                        .contentType(MediaType.APPLICATION_JSON).content(ACTIVITY))
                .andExpect(status().isUnauthorized());

        mvc.perform(post("/api/auth/email/verify").session(session).header("X-CSRF-TOKEN", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestVerification(session, "publisher@example.com", token)))
                .andExpect(status().isNoContent());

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
    }

    @Test
    void emailCodeOpensArchiveOnceAndGrantsMemberAccessOnly() throws Exception {
        MockHttpSession session = new MockHttpSession();
        mvc.perform(get("/api/archive")).andExpect(status().isUnauthorized());

        String token = csrf(session);
        String verification = requestVerification(session, "member@example.com", token);
        mvc.perform(post("/api/auth/email/verify").session(session).header("X-CSRF-TOKEN", token)
                        .contentType(MediaType.APPLICATION_JSON).content(verification))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/archive").session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value("https://example.com/archive"));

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
    void publisherCanUploadMultiplePhotosEditAndDelete() throws Exception {
        MockHttpSession session = new MockHttpSession();
        String token = csrf(session);
        mvc.perform(post("/api/auth/email/verify").session(session).header("X-CSRF-TOKEN", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestVerification(session, "publisher@example.com", token)))
                .andExpect(status().isNoContent());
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
