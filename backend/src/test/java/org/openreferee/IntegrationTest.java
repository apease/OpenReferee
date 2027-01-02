package org.openreferee;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.UUID;
import org.openreferee.user.AppUser;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Base for tests that run the whole application against a real PostgreSQL. The audit log is
 * append-only, so tests never clean up; each one uses fresh, unique emails and slugs instead.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
public abstract class IntegrationTest {

    protected static final String ADMIN_EMAIL = "admin@example.org";
    protected static final String ADMIN_PASSWORD = "admin-password-123";
    protected static final String PASSWORD = "correct-horse-battery";

    protected final JsonMapper json = JsonMapper.builder().build();

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JdbcTemplate jdbc;

    protected static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    protected String uniqueEmail() {
        return unique("user") + "@example.org";
    }

    protected MockHttpServletRequestBuilder jsonPost(String url, Object body) {
        return post(url).with(csrf()).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
    }

    protected JsonNode body(org.springframework.test.web.servlet.ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    /**
     * Registers a user with {@link #PASSWORD}, following the emailed confirmation link, and returns
     * their id.
     */
    protected long register(String email) throws Exception {
        mvc.perform(jsonPost(
                        "/api/auth/register", Map.of("email", email, "displayName", "Test " + email, "password", PASSWORD)))
                .andExpect(status().isAccepted());
        var result = mvc.perform(jsonPost("/api/auth/register/confirm",
                        Map.of("token", emailedToken(email, "REGISTRATION_LINK"), "password", PASSWORD)))
                .andExpect(status().isCreated());
        return body(result).get("id").asLong();
    }

    /** The token in the most recent emailed link of this kind to the address, or null if none was sent. */
    protected String emailedToken(String email, String kind) {
        var links = jdbc.queryForList(
                "select link from notification where to_email = ? and kind = ? order by id desc limit 1", String.class,
                AppUser.normalizeEmail(email), kind);
        if (links.isEmpty() || links.get(0) == null) {
            return null;
        }
        String link = links.get(0);
        return link.substring(link.indexOf("token=") + "token=".length());
    }

    protected MockHttpSession login(String email, String password) throws Exception {
        MockHttpSession session = new MockHttpSession();
        mvc.perform(jsonPost("/api/auth/login", Map.of("email", email, "password", password)).session(session))
                .andExpect(status().isOk());
        return session;
    }

    protected MockHttpSession loginAdmin() throws Exception {
        return login(ADMIN_EMAIL, ADMIN_PASSWORD);
    }

    /** Creates a venue, closed to submissions, as the administrator and returns its id. */
    protected long createVenue(String kind) throws Exception {
        return createVenue(kind, false);
    }

    protected long createVenue(String kind, boolean submissionsOpen) throws Exception {
        String slug = unique("venue");
        var result = mvc.perform(jsonPost("/api/venues", Map.of("slug", slug, "name", "Venue " + slug, "kind", kind,
                                "submissionsOpen", submissionsOpen))
                        .session(loginAdmin()))
                .andExpect(status().isCreated());
        return body(result).get("id").asLong();
    }

    protected static final byte[] PDF = TestPdfs.clean("A Paper");

    /** Creates, uploads and submits a paper by the given user, returning its id. */
    protected long submitPaper(MockHttpSession as, long venueId, String correspondingEmail) throws Exception {
        var body = Map.of("title", "A Paper", "abstractText", "An abstract.", "authors", java.util.List.of(
                Map.of("name", "Corresponding Author", "email", correspondingEmail, "affiliation", "Uni",
                        "corresponding", true)));
        long id = body(mvc.perform(jsonPost("/api/venues/" + venueId + "/submissions", body).session(as))
                        .andExpect(status().isCreated()))
                .get("id").asLong();
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .multipart("/api/submissions/" + id + "/file")
                        .file(new org.springframework.mock.web.MockMultipartFile("file", "p.pdf", "application/pdf", PDF))
                        .with(csrf())
                        .session(as))
                .andExpect(status().isOk());
        mvc.perform(post("/api/submissions/" + id + "/submit").with(csrf()).session(as)).andExpect(status().isOk());
        return id;
    }

    protected long grantRole(MockHttpSession as, long venueId, String email, String role) throws Exception {
        var result = mvc.perform(jsonPost("/api/venues/" + venueId + "/roles", Map.of("email", email, "role", role))
                        .session(as))
                .andExpect(status().isCreated());
        return body(result).get("id").asLong();
    }
}
