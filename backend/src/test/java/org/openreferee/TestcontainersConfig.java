package org.openreferee;

import java.nio.charset.StandardCharsets;
import org.openreferee.file.VirusScanner;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Real PostgreSQL and an S3-compatible store in containers, and a stand-in virus scanner. */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfig {

    /** Content containing this marker is treated as infected by the test scanner. */
    public static final String MALWARE_MARKER = "EICAR-STANDARD-ANTIVIRUS-TEST-FILE";

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer("postgres:18");
    }

    @Bean
    GenericContainer<?> s3() {
        return new GenericContainer<>("adobe/s3mock:latest").withExposedPorts(9090);
    }

    @Bean
    DynamicPropertyRegistrar s3Properties(GenericContainer<?> s3) {
        return registry -> registry.add(
                "openreferee.storage.endpoint", () -> "http://" + s3.getHost() + ":" + s3.getMappedPort(9090));
    }

    @Bean
    @Primary
    CapturingMailSender capturingMailSender() {
        return new CapturingMailSender();
    }

    @Bean
    @Primary
    VirusScanner testVirusScanner() {
        return content -> new String(content.readAllBytes(), StandardCharsets.ISO_8859_1).contains(MALWARE_MARKER)
                ? VirusScanner.Result.infected("Eicar-Test-Signature")
                : VirusScanner.Result.CLEAN;
    }
}
