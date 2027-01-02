package org.openreferee.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openreferee.IntegrationTest;
import org.openreferee.notification.NotificationMailer;
import org.openreferee.user.AccountService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

class AccountSecurityIntegrationTest extends IntegrationTest {

    @Autowired
    AccountService accounts;

    @Autowired
    NotificationMailer mailer;

    private ResultActions registerRequest(String email, String password) throws Exception {
        return mvc.perform(jsonPost("/api/auth/register",
                Map.of("email", email, "displayName", "Someone", "password", password)));
    }

    /** Failed attempts come from an address of their own, so they stay clear of the per-address limit. */
    private final String address = "10.77." + (int) (Math.random() * 250) + "." + (int) (Math.random() * 250);

    private ResultActions attempt(String email, String password) throws Exception {
        return mvc.perform(jsonPost("/api/auth/login", Map.of("email", email, "password", password))
                .with(request -> {
                    request.setRemoteAddr(address);
                    return request;
                }));
    }

    private String lockedAt(String email) {
        return jdbc.queryForObject("select locked_at::text from app_user where email = ?", String.class, email);
    }

    private int notifications(String email, String kind) {
        return jdbc.queryForObject("select count(*) from notification where to_email = ? and kind = ?",
                Integer.class, email, kind);
    }

    @Test
    void noAccountExistsUntilTheEmailedLinkIsUsedWithTheSamePassword() throws Exception {
        String email = uniqueEmail();
        registerRequest(email, PASSWORD).andExpect(status().isAccepted());
        attempt(email, PASSWORD).andExpect(status().isUnauthorized());
        String token = emailedToken(email, "REGISTRATION_LINK");
        assertThat(token).isNotBlank();

        mvc.perform(jsonPost("/api/auth/register/confirm", Map.of("token", token, "password", "someone-elses-pass")))
                .andExpect(status().isBadRequest());
        mvc.perform(jsonPost("/api/auth/register/confirm", Map.of("token", token, "password", PASSWORD)))
                .andExpect(status().isCreated());
        login(email, PASSWORD);
        mvc.perform(jsonPost("/api/auth/register/confirm", Map.of("token", token, "password", PASSWORD)))
                .andExpect(status().isBadRequest());
        mvc.perform(jsonPost("/api/auth/register/confirm", Map.of("token", "made-up", "password", PASSWORD)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void registeringSomeoneElsesAddressGivesNothingAway() throws Exception {
        String existing = uniqueEmail();
        register(existing);
        String fresh = uniqueEmail();
        String a = registerRequest(existing, PASSWORD).andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        String b = registerRequest(fresh, PASSWORD).andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        assertThat(a).isEqualTo(b);
        assertThat(notifications(existing, "REGISTRATION_EXISTS")).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from notification where to_email = ? and user_id is not null"
                + " and kind in ('REGISTRATION_LINK', 'REGISTRATION_EXISTS')", Integer.class, existing)).isZero();
    }

    @Test
    void threeWrongPasswordsLockTheAccountUntilAResetIsApproved() throws Exception {
        String email = uniqueEmail();
        long id = register(email);
        for (int i = 0; i < 3; i++) {
            attempt(email, "wrong-password-" + i).andExpect(status().isUnauthorized());
        }
        assertThat(lockedAt(email)).isNotNull();
        attempt(email, PASSWORD)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value(AuthController.INVALID_LOGIN));
        assertThat(notifications(email, "ACCOUNT_LOCKED")).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from notification n join app_user u on u.id = n.user_id"
                + " where u.system_admin and n.kind = 'ACCOUNT_LOCKED' and n.subject = ?", Integer.class,
                "Account locked: " + email)).isPositive();

        var admin = loginAdmin();
        mvc.perform(post("/api/admin/users/" + id + "/unlock").with(csrf()).session(admin))
                .andExpect(status().isConflict());

        mvc.perform(jsonPost("/api/auth/password-reset", Map.of("email", email))).andExpect(status().isAccepted());
        String token = emailedToken(email, "PASSWORD_RESET_LINK");
        String newPassword = "a-brand-new-password";
        mvc.perform(jsonPost("/api/auth/password-reset/confirm", Map.of("token", token, "newPassword", newPassword)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalRequired").value(true));
        attempt(email, newPassword).andExpect(status().isUnauthorized());

        mvc.perform(get("/api/admin/users").param("q", email).session(admin))
                .andExpect(jsonPath("$.items[0].lockedAt").isNotEmpty())
                .andExpect(jsonPath("$.items[0].unlockRequestedAt").isNotEmpty());
        mvc.perform(post("/api/admin/users/" + id + "/unlock").with(csrf()).session(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lockedAt").isEmpty());
        login(email, newPassword);
        assertThat(jdbc.queryForObject("select count(*) from audit_event where action = 'ACCOUNT_UNLOCKED'"
                + " and target_id = ?", Integer.class, id)).isEqualTo(1);
    }

    @Test
    void aSuccessfulSignInResetsTheCount() throws Exception {
        String email = uniqueEmail();
        register(email);
        attempt(email, "wrong-password-1").andExpect(status().isUnauthorized());
        attempt(email, "wrong-password-2").andExpect(status().isUnauthorized());
        login(email, PASSWORD);
        attempt(email, "wrong-password-3").andExpect(status().isUnauthorized());
        attempt(email, "wrong-password-4").andExpect(status().isUnauthorized());
        assertThat(lockedAt(email)).isNull();
        login(email, PASSWORD);
    }

    @Test
    void unknownAndLockedAccountsAnswerLikeAWrongPassword() throws Exception {
        String unknown = uniqueEmail();
        String locked = uniqueEmail();
        register(locked);
        for (int i = 0; i < 3; i++) {
            attempt(locked, "wrong-password-" + i);
        }
        String forUnknown = attempt(unknown, PASSWORD).andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();
        String forLocked = attempt(locked, PASSWORD).andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();
        assertThat(forLocked).isEqualTo(forUnknown);
    }

    @Test
    void passwordResetsAnswerTheSameForUnknownAddressesAndAreLimitedPerAddress() throws Exception {
        String unknown = uniqueEmail();
        String known = uniqueEmail();
        register(known);
        String a = mvc.perform(jsonPost("/api/auth/password-reset", Map.of("email", unknown)))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        String b = mvc.perform(jsonPost("/api/auth/password-reset", Map.of("email", known)))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        assertThat(a).isEqualTo(b);
        assertThat(notifications(unknown, "PASSWORD_RESET_LINK")).isZero();
        for (int i = 0; i < 5; i++) {
            mvc.perform(jsonPost("/api/auth/password-reset", Map.of("email", known))).andExpect(status().isAccepted());
        }
        assertThat(notifications(known, "PASSWORD_RESET_LINK")).isEqualTo(3);
    }

    @Test
    void resetLinksWorkOnceAndOnlyForResets() throws Exception {
        String email = uniqueEmail();
        register(email);
        mvc.perform(jsonPost("/api/auth/password-reset", Map.of("email", email))).andExpect(status().isAccepted());
        String token = emailedToken(email, "PASSWORD_RESET_LINK");
        mvc.perform(jsonPost("/api/auth/register/confirm", Map.of("token", token, "password", PASSWORD)))
                .andExpect(status().isBadRequest());
        mvc.perform(jsonPost("/api/auth/password-reset/confirm", Map.of("token", token, "newPassword", "short")))
                .andExpect(status().isBadRequest());
        mvc.perform(jsonPost("/api/auth/password-reset/confirm",
                        Map.of("token", token, "newPassword", "another-good-password")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.approvalRequired").value(false));
        mvc.perform(jsonPost("/api/auth/password-reset/confirm",
                        Map.of("token", token, "newPassword", "yet-another-password")))
                .andExpect(status().isBadRequest());
        login(email, "another-good-password");
    }

    @Test
    void secretLinksAreDroppedFromTheQueueOnceSent() throws Exception {
        String email = uniqueEmail();
        registerRequest(email, PASSWORD).andExpect(status().isAccepted());
        while (mailer.sendDue(java.time.Instant.now()) > 0) {
            // drain the queue
        }
        List<String> links = jdbc.queryForList(
                "select link from notification where to_email = ? and kind = 'REGISTRATION_LINK'", String.class, email);
        assertThat(links).containsOnlyNulls();
    }

    @Test
    void theConfiguredAdministratorIsUnlockedWhenNoAdministratorCouldApprove() {
        List<Long> lockedHere = jdbc.queryForList("update app_user set locked_at = now() where system_admin"
                + " and locked_at is null returning id", Long.class);
        try {
            accounts.unlockConfiguredAdmin(ADMIN_EMAIL);
            assertThat(lockedAt(ADMIN_EMAIL)).isNull();
        } finally {
            jdbc.update("update app_user set locked_at = null, failed_logins = 0 where id = any(?)",
                    (Object) lockedHere.toArray(new Long[0]));
        }
    }
}
