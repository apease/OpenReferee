package org.openreferee;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * Writes the OpenAPI spec to {@code api/openapi.json}, from which the frontend generates its API
 * client. Commit the file whenever it changes.
 */
class OpenApiSpecTest extends IntegrationTest {

    @Test
    void writeSpec() throws Exception {
        String spec = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String pretty = json.writerWithDefaultPrettyPrinter().writeValueAsString(json.readTree(spec)) + "\n";
        Path out = Path.of("..", "api", "openapi.json");
        Files.createDirectories(out.getParent());
        Files.writeString(out, pretty);
    }
}
