package org.openreferee;

import java.nio.charset.StandardCharsets;
import org.openreferee.file.VirusScanner;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Real PostgreSQL and an S3-compatible store in containers, and a stand-in virus scanner. */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfig {

    /** Content containing this marker is treated as infected by the test scanner. */
    public static final String MALWARE_MARKER = "EICAR-STANDARD-ANTIVIRUS-TEST-FILE";

    /** While true, the test scanner fails as an unreachable clamd would. */
    public static volatile boolean scannerUnavailable;

    /** While true, the test scanner reports everything as infected, as after a signature update. */
    public static volatile boolean scannerFlagsEverything;

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer("postgres:18");
    }

    @Bean
    GenericContainer<?> s3() {
        // S3Mock answers HTTP several seconds after its port opens; wait for that, not for the port.
        return new GenericContainer<>("adobe/s3mock:latest")
                .withExposedPorts(9090)
                .waitingFor(Wait.forHttp("/").forPort(9090).forStatusCode(200));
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
        return content -> {
            if (scannerUnavailable) {
                throw new java.io.IOException("clamd unreachable");
            }
            String text = new String(content.readAllBytes(), StandardCharsets.ISO_8859_1);
            return scannerFlagsEverything || text.contains(MALWARE_MARKER)
                    ? VirusScanner.Result.infected("Eicar-Test-Signature")
                    : VirusScanner.Result.CLEAN;
        };
    }
}
