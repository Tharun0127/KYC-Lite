package com.kyclite.screening;

import com.kyclite.screening.config.ScreeningProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

// The shared RFC 7807 advice lives in the common module, so its package is scanned too.

@SpringBootApplication(scanBasePackages = {"com.kyclite.screening", "com.kyclite.common"})
@EnableConfigurationProperties(ScreeningProperties.class)
public class ScreeningServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(ScreeningServiceApplication.class, args);
    }
}
