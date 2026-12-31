package org.openreferee.venue;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openreferee.IntegrationTest;

/** Checks that each role is blocked from what it should not reach. */
class RoleAccessIntegrationTest extends IntegrationTest {

    @Test
    void ordinaryUsersAreBlockedFromAdministration() throws Exception {
        String email = uniqueEmail();
        register(email);
        var session = login(email, PASSWORD);
        mvc.perform(get("/api/admin/users").session(session)).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/audit").session(session)).andExpect(status().isForbidden());
        mvc.perform(jsonPost("/api/venues", Map.of("slug", unique("v"), "name", "V", "kind", "JOURNAL"))
                        .session(session))
                .andExpect(status().isForbidden());
        mvc.perform(jsonPost("/api/admin/users",
                        Map.of("email", uniqueEmail(), "displayName", "X", "password", PASSWORD, "systemAdmin", true))
                        .session(session))
                .andExpect(status().isForbidden());
    }

    @Test
    void venueRolesAppearInMe() throws Exception {
        long venueId = createVenue("CONFERENCE");
        String email = uniqueEmail();
        register(email);
        grantRole(loginAdmin(), venueId, email, "EDITOR");
        mvc.perform(get("/api/auth/me").session(login(email, PASSWORD)))
                .andExpect(jsonPath("$.roles[0].venueId").value(venueId))
                .andExpect(jsonPath("$.roles[0].role").value("EDITOR"))
                .andExpect(jsonPath("$.roles[0].venueKind").value("CONFERENCE"));
    }

    @Test
    void adminUserListShowsVenueRolesByVenueName() throws Exception {
        var admin = loginAdmin();
        String tag = unique("t");
        long beta = body(mvc.perform(jsonPost("/api/venues",
                                Map.of("slug", unique("b"), "name", "Beta " + tag, "kind", "JOURNAL"))
                        .session(admin)))
                .get("id").asLong();
        long alpha = body(mvc.perform(jsonPost("/api/venues",
                                Map.of("slug", unique("a"), "name", "Alpha " + tag, "kind", "CONFERENCE"))
                        .session(admin)))
                .get("id").asLong();
        String email = uniqueEmail();
        String other = uniqueEmail();
        long userId = register(email);
        register(other);
        grantRole(admin, beta, email, "EDITOR");
        grantRole(admin, alpha, email, "REVIEWER");
        grantRole(admin, alpha, email, "EDITOR");

        mvc.perform(get("/api/admin/users").param("q", email).session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(userId))
                .andExpect(jsonPath("$.items[0].venueRoles.length()").value(3))
                .andExpect(jsonPath("$.items[0].venueRoles[0].venueName").value("Alpha " + tag))
                .andExpect(jsonPath("$.items[0].venueRoles[0].role").value("EDITOR"))
                .andExpect(jsonPath("$.items[0].venueRoles[1].venueId").value(alpha))
                .andExpect(jsonPath("$.items[0].venueRoles[1].role").value("REVIEWER"))
                .andExpect(jsonPath("$.items[0].venueRoles[2].venueId").value(beta));
        mvc.perform(get("/api/admin/users").param("q", other).session(admin))
                .andExpect(jsonPath("$.items[0].venueRoles.length()").value(0));
    }

    @Test
    void editorsManageReviewersOnlyInTheirOwnVenue() throws Exception {
        long venueA = createVenue("JOURNAL");
        long venueB = createVenue("JOURNAL");
        String editor = uniqueEmail();
        String reviewer = uniqueEmail();
        register(editor);
        register(reviewer);
        var admin = loginAdmin();
        grantRole(admin, venueA, editor, "EDITOR");
        var editorSession = login(editor, PASSWORD);

        mvc.perform(get("/api/venues/" + venueA + "/roles").session(editorSession)).andExpect(status().isOk());
        mvc.perform(get("/api/venues/" + venueB + "/roles").session(editorSession)).andExpect(status().isForbidden());

        long assignment = grantRole(editorSession, venueA, reviewer, "REVIEWER");
        mvc.perform(jsonPost("/api/venues/" + venueA + "/roles", Map.of("email", reviewer, "role", "EDITOR"))
                        .session(editorSession))
                .andExpect(status().isForbidden());
        mvc.perform(jsonPost("/api/venues/" + venueB + "/roles", Map.of("email", reviewer, "role", "REVIEWER"))
                        .session(editorSession))
                .andExpect(status().isForbidden());

        mvc.perform(delete("/api/venues/" + venueB + "/roles/" + assignment).with(csrf()).session(editorSession))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/venues/" + venueA + "/roles/" + assignment).with(csrf()).session(editorSession))
                .andExpect(status().isNoContent());
    }

    @Test
    void reviewersCannotSeeVenueRoles() throws Exception {
        long venueId = createVenue("JOURNAL");
        String reviewer = uniqueEmail();
        register(reviewer);
        grantRole(loginAdmin(), venueId, reviewer, "REVIEWER");
        mvc.perform(get("/api/venues/" + venueId + "/roles").session(login(reviewer, PASSWORD)))
                .andExpect(status().isForbidden());
    }

    @Test
    void duplicateGrantsAndUnknownUsersAreRejected() throws Exception {
        long venueId = createVenue("JOURNAL");
        String email = uniqueEmail();
        register(email);
        var admin = loginAdmin();
        grantRole(admin, venueId, email, "REVIEWER");
        mvc.perform(jsonPost("/api/venues/" + venueId + "/roles", Map.of("email", email, "role", "REVIEWER"))
                        .session(admin))
                .andExpect(status().isConflict());
        mvc.perform(jsonPost("/api/venues/" + venueId + "/roles",
                        Map.of("email", "nobody@example.org", "role", "REVIEWER"))
                        .session(admin))
                .andExpect(status().isNotFound());
    }

    @Test
    void venueSlugsAreValidatedAndUnique() throws Exception {
        var admin = loginAdmin();
        mvc.perform(jsonPost("/api/venues", Map.of("slug", "Bad Slug", "name", "V", "kind", "JOURNAL")).session(admin))
                .andExpect(status().isBadRequest());
        String slug = unique("v");
        mvc.perform(jsonPost("/api/venues", Map.of("slug", slug, "name", "V", "kind", "JOURNAL")).session(admin))
                .andExpect(status().isCreated());
        mvc.perform(jsonPost("/api/venues", Map.of("slug", slug, "name", "V", "kind", "JOURNAL")).session(admin))
                .andExpect(status().isConflict());
    }
}
