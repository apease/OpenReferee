package org.openreferee.file;

import org.openreferee.common.OpenRefereeProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

@Configuration
public class VirusScanConfig {

    private static final Logger log = LoggerFactory.getLogger(VirusScanConfig.class);

    @Bean
    VirusScanner virusScanner(OpenRefereeProperties properties, Environment environment) {
        var config = properties.virusScan();
        if (config.enabled()) {
            return new ClamdVirusScanner(config.host(), config.port(), config.timeout());
        }
        if (environment.acceptsProfiles(Profiles.of("prod"))) {
            throw new IllegalStateException("Virus scanning cannot be disabled in the prod profile");
        }
        log.warn("Virus scanning is DISABLED. Uploads are stored unscanned; do not run like this in production.");
        return content -> VirusScanner.Result.CLEAN;
    }
}
