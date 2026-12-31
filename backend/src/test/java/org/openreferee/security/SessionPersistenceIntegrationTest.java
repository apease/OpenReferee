package org.openreferee.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.openreferee.IntegrationTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

/** With Spring Session on, as in production, a sign-in is stored in the database, not in memory. */
@TestPropertySource(properties = "spring.autoconfigure.exclude=")
class SessionPersistenceIntegrationTest extends IntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void signInsAreStoredInTheDatabase() throws Exception {
        String email = uniqueEmail();
        register(email);
        var result = mvc.perform(jsonPost("/api/auth/login", Map.of("email", email, "password", PASSWORD)))
                .andExpect(status().isOk())
                .andReturn();
        Cookie session = result.getResponse().getCookie("OPENREFEREE_SESSION");
        assertThat(session).isNotNull();
        String header = result.getResponse().getHeaders("Set-Cookie").stream()
                .filter(h -> h.startsWith("OPENREFEREE_SESSION=")).findFirst().orElseThrow();
        assertThat(header).contains("HttpOnly").contains("SameSite=Lax");
        mvc.perform(get("/api/auth/me").cookie(session)).andExpect(jsonPath("$.email").value(email));
        assertThat(jdbc.queryForObject("select count(*) from spring_session where principal_name = ?",
                Integer.class, email)).isEqualTo(1);
    }
}
