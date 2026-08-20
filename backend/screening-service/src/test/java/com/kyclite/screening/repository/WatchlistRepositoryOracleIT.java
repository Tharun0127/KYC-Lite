package com.kyclite.screening.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.kyclite.common.enums.ListSource;
import com.kyclite.screening.WatchlistFixtures;
import com.kyclite.screening.domain.WatchlistEntry;
import com.kyclite.screening.index.WatchlistIndex;
import com.kyclite.screening.service.WatchlistService;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.OracleContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * Runs the real Flyway migrations against a real Oracle instance.
 *
 * <p>This is where the Oracle-specific parts of the schema are proven: the migrations
 * themselves, and {@code ddl-auto=validate}, which fails the build if an entity and its
 * table have drifted apart. The class disables itself when Docker is unavailable so the
 * fast suite still runs on a developer machine without it.
 */
@SpringBootTest
@ActiveProfiles("oracle-it")
@Testcontainers(disabledWithoutDocker = true)
class WatchlistRepositoryOracleIT {

    @Container
    @SuppressWarnings("resource")
    static final OracleContainer ORACLE = new OracleContainer(
            DockerImageName.parse("gvenzl/oracle-xe:21-slim"))
            .withDatabaseName("XEPDB1")
            .withUsername("kyc_screening")
            .withPassword("kyc_screening")
            .withReuse(true);

    @DynamicPropertySource
    static void oracleProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", ORACLE::getJdbcUrl);
        registry.add("spring.datasource.username", ORACLE::getUsername);
        registry.add("spring.datasource.password", ORACLE::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "oracle.jdbc.OracleDriver");
    }

    @Autowired
    private WatchlistEntryRepository repository;

    @Autowired
    private WatchlistService watchlistService;

    @Autowired
    private WatchlistIndex index;

    @Test
    @DisplayName("the Flyway schema accepts the entity model and round-trips every column")
    void persistsAnEntryWithItsCollections() {
        repository.deleteAll();

        WatchlistEntry saved = repository.saveAndFlush(
                WatchlistFixtures.entry(ListSource.UN_CONSOLIDATED, com.kyclite.common.enums.SubjectType.ENTITY,
                        "UN-IT-1", "Zagros Precision Tools Company", "ZPT Co", "Zagros Tools"));

        WatchlistEntry reloaded = repository.findById(saved.getId()).orElseThrow();

        assertThat(reloaded.getPrimaryName()).isEqualTo("Zagros Precision Tools Company");
        assertThat(reloaded.getAliases()).containsExactlyInAnyOrder("ZPT Co", "Zagros Tools");
        assertThat(reloaded.getCountries()).containsExactly("RU");
        assertThat(reloaded.getPrograms()).containsExactly("RUSSIA-EO14024");
        assertThat(reloaded.getSourceList()).isEqualTo(ListSource.UN_CONSOLIDATED);
    }

    @Test
    @DisplayName("the bundled list loads into Oracle and builds the index")
    void loadsTheBundledSampleIntoOracle() {
        repository.deleteAll();
        watchlistService.loadSampleIfEmpty();

        assertThat(repository.count()).isEqualTo(500);
        assertThat(index.size()).isEqualTo(500);

        List<WatchlistEntry> withAliases = repository.findAllWithAliases();
        assertThat(withAliases).hasSize(500);
        assertThat(withAliases.stream().anyMatch(entry -> !entry.getAliases().isEmpty())).isTrue();
    }

    @Test
    @DisplayName("the case-insensitive name search works against Oracle's collation")
    void searchesByNameFragmentOnOracle() {
        repository.deleteAll();
        watchlistService.loadSampleIfEmpty();

        assertThat(watchlistService.search("ORION MARITIME", PageRequest.of(0, 10)).getContent())
                .isNotEmpty()
                .allSatisfy(entry -> assertThat(entry.primaryName()).containsIgnoringCase("orion maritime"));
    }
}
