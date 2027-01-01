package org.openreferee.security;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openreferee.IntegrationTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;

/** An administrator viewing the site as a holder of one venue role. */
class ViewAsIntegrationTest extends IntegrationTest {

    private void viewAs(MockHttpSession session, long venueId, String role) throws Exception {
        mvc.perform(jsonPost("/api/auth/view-as", Map.of("venueId", venueId, "role", role)).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.systemAdmin").value(false))
                .andExpect(jsonPath("$.viewingAs.venueId").value(venueId))
                .andExpect(jsonPath("$.viewingAs.role").value(role));
    }

    @Test
    void viewingAsEditorGivesThatVenueOnlyAndNoAdministration() throws Exception {
        long venueA = createVenue("JOURNAL", true);
        long venueB = createVenue("JOURNAL");
        var admin = loginAdmin();
        viewAs(admin, venueA, "EDITOR");

        mvc.perform(get("/api/auth/me").session(admin))
                .andExpect(jsonPath("$.systemAdmin").value(false))
                .andExpect(jsonPath("$.roles.length()").value(1))
                .andExpect(jsonPath("$.roles[0].venueId").value(venueA))
                .andExpect(jsonPath("$.roles[0].role").value("EDITOR"))
                .andExpect(jsonPath("$.viewingAs.venueName").isString());
        mvc.perform(get("/api/admin/users").session(admin)).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/audit").session(admin)).andExpect(status().isForbidden());
        mvc.perform(get("/api/venues/" + venueA + "/roles").session(admin)).andExpect(status().isOk());
        mvc.perform(get("/api/venues/" + venueB + "/roles").session(admin)).andExpect(status().isForbidden());
        mvc.perform(jsonPost("/api/venues", Map.of("slug", unique("v"), "name", "V", "kind", "JOURNAL"))
                        .session(admin))
                .andExpect(status().isForbidden());
    }

    @Test
    void viewingAsReviewerHidesEditorPagesWithoutAnOverride() throws Exception {
        long venueId = createVenue("JOURNAL", true);
        String author = uniqueEmail();
        register(author);
        submitPaper(login(author, PASSWORD), venueId, author);
        var admin = loginAdmin();
        viewAs(admin, venueId, "REVIEWER");

        mvc.perform(get("/api/venues/" + venueId + "/submissions").session(admin))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/venues/" + venueId + "/roles").session(admin)).andExpect(status().isForbidden());

        mvc.perform(delete("/api/auth/view-as").with(csrf()).session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.systemAdmin").value(true))
                .andExpect(jsonPath("$.viewingAs").isEmpty());
        mvc.perform(get("/api/admin/audit")
                        .param("venueId", String.valueOf(venueId))
                        .param("adminOverride", "true")
                        .session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));
        mvc.perform(get("/api/venues/" + venueId + "/submissions").session(admin)).andExpect(status().isOk());
    }

    @Test
    void startsAndEndsAreAuditedAndActionsInTheModeAreMarked() throws Exception {
        long venueId = createVenue("CONFERENCE");
        String reviewer = uniqueEmail();
        register(reviewer);
        var admin = loginAdmin();
        viewAs(admin, venueId, "EDITOR");
        grantRole(admin, venueId, reviewer, "REVIEWER");
        mvc.perform(delete("/api/auth/view-as").with(csrf()).session(admin)).andExpect(status().isOk());

        mvc.perform(get("/api/admin/audit").param("venueId", String.valueOf(venueId)).session(admin))
                .andExpect(jsonPath("$.items[0].action").value("VIEW_AS_ENDED"))
                .andExpect(jsonPath("$.items[1].action").value("ROLE_GRANTED"))
                .andExpect(jsonPath("$.items[1].details.viewingAs.role").value("EDITOR"))
                .andExpect(jsonPath("$.items[1].details.viewingAs.venueId").value(venueId))
                .andExpect(jsonPath("$.items[2].action").value("VIEW_AS_STARTED"))
                .andExpect(jsonPath("$.items[2].details.role").value("EDITOR"));
    }

    @Test
    void administratorsMaySwitchRolesWhileViewing() throws Exception {
        long venueA = createVenue("JOURNAL");
        long venueB = createVenue("JOURNAL");
        var admin = loginAdmin();
        viewAs(admin, venueA, "SUBMITTER");
        viewAs(admin, venueB, "EDITOR");
        mvc.perform(get("/api/venues/" + venueB + "/roles").session(admin)).andExpect(status().isOk());
    }

    @Test
    void onlyAdministratorsMayViewAsAndBadChoicesAreRejected() throws Exception {
        long venueId = createVenue("JOURNAL");
        String email = uniqueEmail();
        register(email);
        var user = login(email, PASSWORD);
        mvc.perform(jsonPost("/api/auth/view-as", Map.of("venueId", venueId, "role", "EDITOR")).session(user))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/auth/view-as").with(csrf()).session(user))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.systemAdmin").value(false));

        var admin = loginAdmin();
        mvc.perform(jsonPost("/api/auth/view-as", Map.of("venueId", 999_999_999L, "role", "EDITOR")).session(admin))
                .andExpect(status().isNotFound());
        mvc.perform(jsonPost("/api/auth/view-as", Map.of("venueId", venueId)).session(admin))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/auth/me").session(admin)).andExpect(jsonPath("$.systemAdmin").value(true));
    }

    @Test
    void aDemotedAdministratorLosesTheChoiceAndCannotGetPowersBack() throws Exception {
        long venueId = createVenue("JOURNAL");
        String email = uniqueEmail();
        var admin = loginAdmin();
        long id = body(mvc.perform(jsonPost("/api/admin/users",
                                Map.of("email", email, "displayName", "Second", "password", PASSWORD,
                                        "systemAdmin", true))
                        .session(admin)))
                .get("id").asLong();
        var second = login(email, PASSWORD);
        viewAs(second, venueId, "EDITOR");

        mvc.perform(patch("/api/admin/users/" + id)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("systemAdmin", false)))
                        .session(admin))
                .andExpect(status().isOk());

        mvc.perform(get("/api/auth/me").session(second))
                .andExpect(jsonPath("$.systemAdmin").value(false))
                .andExpect(jsonPath("$.viewingAs").isEmpty())
                .andExpect(jsonPath("$.roles.length()").value(0));
        mvc.perform(get("/api/venues/" + venueId + "/roles").session(second)).andExpect(status().isForbidden());
        mvc.perform(jsonPost("/api/auth/view-as", Map.of("venueId", venueId, "role", "EDITOR")).session(second))
                .andExpect(status().isForbidden());
    }
}
