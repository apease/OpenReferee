package org.openreferee;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class OpenRefereeApplication {

    public static void main(String[] args) {
        SpringApplication.run(OpenRefereeApplication.class, args);
    }
}
