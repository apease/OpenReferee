package org.openreferee.common;

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import org.springframework.http.CacheControl;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

/**
 * Serves the built frontend, when it is packaged into the application, and answers the browser's
 * deep links (such as {@code /submissions/4}) with {@code index.html} so the client router handles
 * them. API and actuator paths are never rewritten.
 */
@Configuration
public class SpaConfig implements WebMvcConfigurer {

    private static final String STATIC = "static/";

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // Built assets carry a content hash in their names, so browsers may keep them indefinitely.
        registry.addResourceHandler("/assets/**")
                .addResourceLocations("classpath:/" + STATIC + "assets/")
                .setCacheControl(CacheControl.maxAge(365, TimeUnit.DAYS).cachePublic().immutable());
        registry.addResourceHandler("/**")
                .addResourceLocations("classpath:/" + STATIC)
                .resourceChain(true)
                .addResolver(new PathResourceResolver() {
                    @Override
                    protected Resource getResource(String path, Resource location) throws IOException {
                        Resource found = location.createRelative(path);
                        if (found.exists() && found.isReadable()) {
                            return found;
                        }
                        if (path.startsWith("api/") || path.startsWith("actuator/") || path.contains(".")) {
                            return null;
                        }
                        Resource index = new ClassPathResource(STATIC + "index.html");
                        return index.exists() ? index : null;
                    }
                });
    }
}
