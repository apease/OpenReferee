package org.openreferee.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openreferee.IntegrationTest;
import org.springframework.http.MediaType;

class AuthIntegrationTest extends IntegrationTest {


    @Test
    void registerLoginAndReadMe() throws Exception {
        String email = uniqueEmail();
        register(email.toUpperCase());
        var session = login(email, PASSWORD);
        mvc.perform(get("/api/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.systemAdmin").value(false))
                .andExpect(jsonPath("$.roles").isEmpty());
    }

    @Test
    void unauthenticatedApiRequestsGet401() throws Exception {
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/venues")).andExpect(status().isUnauthorized());
    }

    @Test
    void wrongPasswordIsRejectedAndAudited() throws Exception {
        String email = uniqueEmail();
        register(email);
        mvc.perform(jsonPost("/api/auth/login", Map.of("email", email, "password", "wrong-password-xyz")))
                .andExpect(status().isUnauthorized());
        Integer failures = jdbc.queryForObject(
                "select count(*) from audit_event where action = 'LOGIN_FAILED' and actor_email = ?",
                Integer.class, email);
        assertThat(failures).isEqualTo(1);
    }

    @Test
    void stateChangingRequestsNeedCsrfToken() throws Exception {
        mvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(
                                Map.of("email", uniqueEmail(), "displayName", "X", "password", PASSWORD))))
                .andExpect(status().isForbidden());
    }

    @Test
    void csrfEndpointIssuesToken() throws Exception {
        mvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.headerName").isNotEmpty())
                .andExpect(jsonPath("$.token").isNotEmpty());
    }

    @Test
    void shortPasswordIsRejectedAndADuplicateEmailTellsTheOwner() throws Exception {
        String email = uniqueEmail();
        mvc.perform(jsonPost("/api/auth/register", Map.of("email", email, "displayName", "X", "password", "short")))
                .andExpect(status().isBadRequest());
        register(email);
        mvc.perform(jsonPost("/api/auth/register", Map.of("email", email, "displayName", "X", "password", PASSWORD)))
                .andExpect(status().isAccepted());
        Integer told = jdbc.queryForObject(
                "select count(*) from notification where to_email = ? and kind = 'REGISTRATION_EXISTS'",
                Integer.class, email);
        assertThat(told).isEqualTo(1);
    }

    @Test
    void logoutEndsTheSession() throws Exception {
        String email = uniqueEmail();
        register(email);
        var session = login(email, PASSWORD);
        mvc.perform(post("/api/auth/logout").with(csrf()).session(session)).andExpect(status().isNoContent());
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isUnauthorized());
    }

    @Test
    void disablingAUserEndsTheirExistingSession() throws Exception {
        String email = uniqueEmail();
        long id = register(email);
        var session = login(email, PASSWORD);
        mvc.perform(patch("/api/admin/users/" + id)
                        .with(csrf())
                        .session(loginAdmin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/auth/me").session(session)).andExpect(status().isUnauthorized());
        mvc.perform(jsonPost("/api/auth/login", Map.of("email", email, "password", PASSWORD)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void changePasswordRequiresCurrentPassword() throws Exception {
        String email = uniqueEmail();
        register(email);
        var session = login(email, PASSWORD);
        String newPassword = "another-long-password";
        mvc.perform(jsonPost("/api/auth/password", Map.of("currentPassword", "nope-nope-nope", "newPassword",
                        newPassword)).session(session))
                .andExpect(status().isBadRequest());
        mvc.perform(jsonPost("/api/auth/password", Map.of("currentPassword", PASSWORD, "newPassword", newPassword))
                        .session(session))
                .andExpect(status().isNoContent());
        login(email, newPassword);
    }

    @Test
    void bootstrapAdministratorCanSignIn() throws Exception {
        mvc.perform(get("/api/auth/me").session(loginAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.systemAdmin").value(true));
    }

    @Test
    void administratorsCannotDemoteThemselves() throws Exception {
        var admin = loginAdmin();
        long adminId = body(mvc.perform(get("/api/auth/me").session(admin))).get("id").asLong();
        mvc.perform(patch("/api/admin/users/" + adminId)
                        .with(csrf())
                        .session(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"systemAdmin\":false}"))
                .andExpect(status().isBadRequest());
    }
}
