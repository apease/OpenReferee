package org.openreferee.common;

import io.swagger.v3.oas.models.media.Schema;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Map;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Marks every property of a response schema as required, so the generated TypeScript types are
 * not all optional. A property that may be absent declares {@code "null"} among its types instead.
 */
@Configuration
public class OpenApiConfig {

    @Bean
    @SuppressWarnings("rawtypes")
    OpenApiCustomizer responsePropertiesRequired() {
        return openApi -> openApi.getComponents().getSchemas().forEach((name, schema) -> {
            Map<String, Schema> properties = schema.getProperties();
            if (isResponse(name) && properties != null) {
                schema.setRequired(new ArrayList<>(properties.keySet()));
                properties.values().forEach(OpenApiConfig::markNullable);
            }
        });
    }

    private static boolean isResponse(String name) {
        return name.endsWith("Dto") || name.startsWith("PageResponse");
    }

    private static void markNullable(Schema<?> property) {
        if (Boolean.TRUE.equals(property.getNullable()) && property.getTypes() != null) {
            var types = new LinkedHashSet<>(property.getTypes());
            types.add("null");
            property.setTypes(types);
        }
    }

}
