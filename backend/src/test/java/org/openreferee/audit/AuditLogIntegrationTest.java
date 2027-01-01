package org.openreferee.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.openreferee.IntegrationTest;
import org.openreferee.security.AccessService;
import org.openreferee.security.AppUserPrincipal;
import org.openreferee.venue.VenueRole;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

class AuditLogIntegrationTest extends IntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AccessService access;

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void auditRowsCannotBeChangedOrDeleted() {
        jdbc.update("insert into audit_event (action) values ('LOGIN')");
        assertThatThrownBy(() -> jdbc.update("update audit_event set action = 'LOGOUT'"))
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("delete from audit_event")).hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.execute("truncate audit_event")).hasMessageContaining("append-only");
    }

    @Test
    void administratorsCanFilterTheAuditLog() throws Exception {
        long venueId = createVenue("JOURNAL");
        mvc.perform(get("/api/admin/audit").param("venueId", String.valueOf(venueId)).session(loginAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].action").value("VENUE_CREATED"))
                .andExpect(jsonPath("$.items[0].actorEmail").value(ADMIN_EMAIL))
                .andExpect(jsonPath("$.items[0].details.kind").value("JOURNAL"));
    }

    @Test
    void administratorOverridesAreLogged() throws Exception {
        long venueId = createVenue("JOURNAL");
        signInAs(ADMIN_EMAIL, true);
        access.requireVenueRole(venueId, "test override", VenueRole.EDITOR);
        Integer overrides = jdbc.queryForObject(
                "select count(*) from audit_event where action = 'ADMIN_OVERRIDE' and venue_id = ?"
                        + " and admin_override and details->>'purpose' = 'test override'",
                Integer.class, venueId);
        assertThat(overrides).isEqualTo(1);
    }

    @Test
    void nonAdministratorsWithoutTheRoleAreDenied() throws Exception {
        long venueId = createVenue("JOURNAL");
        String email = uniqueEmail();
        register(email);
        signInAs(email, false);
        assertThatThrownBy(() -> access.requireVenueRole(venueId, "test", VenueRole.EDITOR))
                .isInstanceOf(AccessDeniedException.class);
    }

    private void signInAs(String email, boolean admin) {
        Long id = jdbc.queryForObject("select id from app_user where email = ?", Long.class, email);
        var principal = new AppUserPrincipal(id, email, email, admin, true, "", null);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
    }
}
