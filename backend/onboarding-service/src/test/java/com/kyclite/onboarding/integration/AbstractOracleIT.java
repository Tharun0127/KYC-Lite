package com.kyclite.onboarding.integration;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.OracleContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * Base for the tests that need a real Oracle.
 *
 * <p>Three things can only be proven here, and all three are load-bearing: the Flyway
 * migrations apply, {@code ddl-auto=validate} agrees that the entities match the DDL, and
 * the PL/SQL package and the audit trigger actually behave as claimed.
 *
 * <p>{@code disabledWithoutDocker} keeps the fast suite runnable on a machine with no
 * Docker daemon; CI always has one, so these never silently stop running there.
 *
 * <p>The image is pinned to {@code gvenzl/oracle-xe:21-slim}. If it will not start on a
 * given host, {@code gvenzl/oracle-free:23-slim} is a drop-in replacement -- see the
 * README.
 */
@SpringBootTest
@ActiveProfiles("oracle-it")
@Testcontainers(disabledWithoutDocker = true)
public abstract class AbstractOracleIT {

    @Container
    @SuppressWarnings("resource")
    protected static final OracleContainer ORACLE = new OracleContainer(
            DockerImageName.parse("gvenzl/oracle-xe:21-slim"))
            .withDatabaseName("XEPDB1")
            .withUsername("kyc_onboarding")
            .withPassword("kyc_onboarding")
            // Starting Oracle takes the better part of a minute; reuse keeps a local
            // re-run to seconds. CI starts cold either way.
            .withReuse(true);

    @DynamicPropertySource
    static void oracleProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", ORACLE::getJdbcUrl);
        registry.add("spring.datasource.username", ORACLE::getUsername);
        registry.add("spring.datasource.password", ORACLE::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "oracle.jdbc.OracleDriver");
    }
}
