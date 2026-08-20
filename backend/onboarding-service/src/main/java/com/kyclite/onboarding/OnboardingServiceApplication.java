package com.kyclite.onboarding;

import com.kyclite.onboarding.config.JwtProperties;
import com.kyclite.onboarding.config.RiskProperties;
import com.kyclite.onboarding.config.ScreeningClientProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cache.annotation.EnableCaching;

/**
 * The onboarding service.
 *
 * <p>The component scan reaches into {@code com.kyclite.common} for the shared RFC 7807
 * advice, so both services return errors in exactly the same shape.
 */
@SpringBootApplication(scanBasePackages = {"com.kyclite.onboarding", "com.kyclite.common"})
@EnableConfigurationProperties({RiskProperties.class, ScreeningClientProperties.class, JwtProperties.class})
@EnableCaching
public class OnboardingServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(OnboardingServiceApplication.class, args);
    }
}
