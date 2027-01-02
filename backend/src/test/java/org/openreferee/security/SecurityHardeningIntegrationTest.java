package org.openreferee.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.openreferee.IntegrationTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

class SecurityHardeningIntegrationTest extends IntegrationTest {

    /** The only API endpoints that may be called without signing in. */
    private static final Set<String> PUBLIC = Set.of("/api/auth/login", "/api/auth/register",
            "/api/auth/register/confirm", "/api/auth/password-reset", "/api/auth/password-reset/confirm",
            "/api/auth/csrf");

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    RequestMappingHandlerMapping mappings;

    @Test
    void repeatedFailuresForOneEmailLockOnlyThatAccount() throws Exception {
        String email = uniqueEmail();
        register(email);
        String address = "10.8." + (int) (Math.random() * 200) + ".9";
        for (int i = 0; i < 3; i++) {
            mvc.perform(jsonPost("/api/auth/login", Map.of("email", email, "password", "wrong-password-" + i))
                            .with(r -> { r.setRemoteAddr(address); return r; }))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(jsonPost("/api/auth/login", Map.of("email", email, "password", PASSWORD)))
                .andExpect(status().isUnauthorized());
        String other = uniqueEmail();
        register(other);
        login(other, PASSWORD);
    }

    @Test
    void repeatedFailuresFromOneAddressAreThrottled() throws Exception {
        String address = "10.9." + (int) (Math.random() * 200) + ".7";
        for (int i = 0; i < 10; i++) {
            mvc.perform(jsonPost("/api/auth/login", Map.of("email", uniqueEmail(), "password", "guess-guess-guess"))
                            .with(r -> { r.setRemoteAddr(address); return r; }))
                    .andExpect(status().isUnauthorized());
        }
        String victim = uniqueEmail();
        register(victim);
        mvc.perform(jsonPost("/api/auth/login", Map.of("email", victim, "password", PASSWORD))
                        .with(r -> { r.setRemoteAddr(address); return r; }))
                .andExpect(status().isTooManyRequests());
        login(victim, PASSWORD);
    }

    @Test
    void responsesCarrySecurityHeaders() throws Exception {
        mvc.perform(get("/api/auth/csrf"))
                .andExpect(header().string("Content-Security-Policy", SecurityConfig.CONTENT_SECURITY_POLICY))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
                .andExpect(header().exists("Permissions-Policy"))
                .andExpect(header().string("Cross-Origin-Opener-Policy", "same-origin"))
                .andExpect(header().string("Cross-Origin-Resource-Policy", "same-origin"))
                .andExpect(header().string("Cross-Origin-Embedder-Policy", "require-corp"));
    }

    @Test
    void securityErrorsAreJsonProblemDetails() throws Exception {
        mvc.perform(get("/api/auth/me").accept("text/html"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("Content-Type", "application/problem+json"))
                .andExpect(jsonPath("$.detail").value("Sign-in required"));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/auth/logout")
                        .accept("text/html"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value("Missing or invalid CSRF token"));
    }

    @Test
    void onlyTheHealthEndpointIsExposed() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        for (String path : List.of("/actuator/env", "/actuator/beans", "/actuator/heapdump")) {
            int code = mvc.perform(get(path).session(loginAdmin())).andReturn().getResponse().getStatus();
            assertThat(code).as(path).isIn(403, 404);
        }
    }

    @Test
    void deepLinksServeTheAppButUnknownFilesAndApiPathsDoNot() throws Exception {
        mvc.perform(get("/submissions/42")).andExpect(status().isOk()).andExpect(content().string(
                org.hamcrest.Matchers.containsString("SPA-SHELL")));
        mvc.perform(get("/missing-file.js")).andExpect(status().isNotFound());
        mvc.perform(get("/api/no-such-endpoint")).andExpect(status().isUnauthorized());
    }

    @Test
    void everyApiEndpointRequiresSignInExceptTheAuthenticationOnes() throws Exception {
        List<String> checked = new ArrayList<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> e : mappings.getHandlerMethods().entrySet()) {
            for (String pattern : e.getKey().getPatternValues()) {
                if (!pattern.startsWith("/api/") || PUBLIC.contains(pattern)) continue;
                String url = pattern.replaceAll("\\{[^}]+}", "1");
                var methods = e.getKey().getMethodsCondition().getMethods();
                for (var m : methods.isEmpty() ? Set.of(org.springframework.web.bind.annotation.RequestMethod.GET) : methods) {
                    int code = mvc.perform(request(HttpMethod.valueOf(m.name()), url).with(csrf())
                                    .contentType("application/json").content("{}"))
                            .andReturn().getResponse().getStatus();
                    assertThat(code).as(m + " " + url).isEqualTo(401);
                    checked.add(m + " " + url);
                }
            }
        }
        assertThat(checked).hasSizeGreaterThan(40);
    }
}
