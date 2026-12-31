package org.openreferee.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.openreferee.TestcontainersConfig;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/**
 * The application served under a path prefix, as behind a web server that hosts other sites at its
 * root. Runs over real HTTP, because MockMvc does not apply the servlet context path.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "OPENREFEREE_BASE_PATH=/openreferee")
@ActiveProfiles("test")
@Import(TestcontainersConfig.class)
class BasePathIntegrationTest {

    @LocalServerPort
    int port;

    private final CookieManager cookies = new CookieManager();
    private final HttpClient http = HttpClient.newBuilder().cookieHandler(cookies).build();

    private URI uri(String path) {
        return URI.create("http://localhost:" + port + path);
    }

    private HttpResponse<String> get(String path) throws Exception {
        return http.send(HttpRequest.newBuilder(uri(path)).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpCookie cookie(String name) {
        return cookies.getCookieStore().getCookies().stream()
                .filter(c -> c.getName().equals(name))
                .findFirst()
                .orElseThrow();
    }

    @Test
    void signsInAndServesTheApiUnderThePrefix() throws Exception {
        assertThat(get("/openreferee/api/auth/csrf").statusCode()).isLessThan(300);
        HttpCookie csrf = cookie("XSRF-TOKEN");
        assertThat(csrf.getPath()).isEqualTo("/openreferee");

        HttpResponse<String> login = http.send(
                HttpRequest.newBuilder(uri("/openreferee/api/auth/login"))
                        .header("Content-Type", "application/json")
                        .header("X-XSRF-TOKEN", csrf.getValue())
                        .POST(HttpRequest.BodyPublishers.ofString(
                                "{\"email\":\"admin@example.org\",\"password\":\"admin-password-123\"}"))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        assertThat(login.statusCode()).isEqualTo(200);

        HttpResponse<String> me = get("/openreferee/api/auth/me");
        assertThat(me.statusCode()).isEqualTo(200);
        assertThat(me.body()).contains("admin@example.org");
    }

    @Test
    void answersDeepLinksAndHealthUnderThePrefixOnly() throws Exception {
        HttpResponse<String> deepLink = get("/openreferee/submissions/4");
        assertThat(deepLink.statusCode()).isEqualTo(200);
        assertThat(deepLink.body()).contains("SPA-SHELL");

        assertThat(get("/openreferee/actuator/health").statusCode()).isEqualTo(200);
        assertThat(get("/api/auth/csrf").statusCode()).isEqualTo(404);
        assertThat(get("/actuator/health").statusCode()).isEqualTo(404);
    }
}
