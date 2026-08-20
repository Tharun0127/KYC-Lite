package com.kyclite.screening.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.kyclite.common.enums.ListSource;
import com.kyclite.screening.dto.WatchlistEntryDto;
import com.kyclite.screening.dto.WatchlistRefreshResult;
import com.kyclite.screening.index.WatchlistIndex;
import com.kyclite.screening.loader.SanctionsFeedClient;
import com.kyclite.screening.repository.WatchlistEntryRepository;
import java.io.IOException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class WatchlistServiceIntegrationTest {

    @Autowired
    private WatchlistService watchlistService;

    @Autowired
    private WatchlistEntryRepository repository;

    @Autowired
    private WatchlistIndex index;

    /** The live feed is never contacted from a test; the port is stubbed instead. */
    @MockBean
    private SanctionsFeedClient feedClient;

    @BeforeEach
    void seedList() {
        repository.deleteAll();
        watchlistService.loadSampleIfEmpty();
    }

    @Test
    @DisplayName("the bundled sample seeds the table and the index on first start")
    void seedsFromTheBundledSample() {
        assertThat(repository.count()).isEqualTo(500);
        assertThat(index.size()).isEqualTo(500);
        assertThat(index.blockCount()).isPositive();
    }

    @Test
    @DisplayName("a second load reindexes without duplicating the list")
    void isIdempotentAcrossRestarts() {
        WatchlistRefreshResult second = watchlistService.loadSampleIfEmpty();

        assertThat(repository.count()).isEqualTo(500);
        assertThat(second.entriesLoaded()).isEqualTo(500);
        assertThat(second.degraded()).isFalse();
    }

    @Test
    void searchesByNameFragmentCaseInsensitively() {
        Page<WatchlistEntryDto> page = watchlistService.search("orion maritime", PageRequest.of(0, 20));

        assertThat(page.getContent()).isNotEmpty();
        assertThat(page.getContent().getFirst().primaryName()).contains("Orion Maritime");
        assertThat(page.getContent().getFirst().aliases()).contains("OML Shipping");
    }

    @Test
    void returnsTheWholeListWhenNoFragmentIsGiven() {
        assertThat(watchlistService.search(null, PageRequest.of(0, 10)).getTotalElements()).isEqualTo(500);
        assertThat(watchlistService.search("   ", PageRequest.of(0, 10)).getTotalElements()).isEqualTo(500);
    }

    @Test
    @DisplayName("an unreachable OFAC feed leaves the previous list in force and reports degraded")
    void keepsThePreviousListWhenTheFeedIsUnreachable() throws Exception {
        when(feedClient.fetchOfacSdnCsv()).thenThrow(new IOException("connection refused"));

        WatchlistRefreshResult result = watchlistService.refreshFromOfac();

        assertThat(result.degraded()).isTrue();
        assertThat(result.message()).contains("connection refused");
        assertThat(repository.count()).isEqualTo(500);
        assertThat(index.size()).isEqualTo(500);
    }

    @Test
    @DisplayName("an empty but successful download does not wipe the list")
    void refusesToInstallAnEmptyList() throws Exception {
        when(feedClient.fetchOfacSdnCsv()).thenReturn("\n");

        WatchlistRefreshResult result = watchlistService.refreshFromOfac();

        assertThat(result.degraded()).isTrue();
        assertThat(result.message()).contains("no usable rows");
        assertThat(repository.count()).isEqualTo(500);
    }

    @Test
    @DisplayName("a successful download replaces the OFAC rows and leaves UN rows alone")
    void installsADownloadedList() throws Exception {
        long unRowsBefore = repository.findAll().stream()
                .filter(entry -> entry.getSourceList() == ListSource.UN_CONSOLIDATED)
                .count();
        assertThat(unRowsBefore).isPositive();

        when(feedClient.fetchOfacSdnCsv()).thenReturn("""
                900001,"ORION MARITIME LOGISTICS LIMITED",-0-,"RUSSIA-EO14024",-0-,-0-,-0-,-0-,-0-,-0-,-0-,-0-
                900002,"VOLKOV PETROCHEMICAL TRADING LLC",-0-,"RUSSIA-EO14024",-0-,-0-,-0-,-0-,-0-,-0-,-0-,-0-
                """);

        WatchlistRefreshResult result = watchlistService.refreshFromOfac();

        assertThat(result.degraded()).isFalse();
        assertThat(result.source()).isEqualTo("ofac-sdn-live");
        assertThat(repository.count()).isEqualTo(2 + unRowsBefore);
        assertThat(index.size()).isEqualTo((int) (2 + unRowsBefore));
    }

    @Test
    @DisplayName("repeated identifiers in one download are collapsed instead of failing the batch")
    void deduplicatesRepeatedIdentifiers() throws Exception {
        when(feedClient.fetchOfacSdnCsv()).thenReturn("""
                900001,"ORION MARITIME LOGISTICS LIMITED",-0-,"RUSSIA-EO14024",-0-,-0-,-0-,-0-,-0-,-0-,-0-,-0-
                900001,"ORION MARITIME LOGISTICS LTD",-0-,"RUSSIA-EO14024",-0-,-0-,-0-,-0-,-0-,-0-,-0-,-0-
                """);

        WatchlistRefreshResult result = watchlistService.refreshFromOfac();

        assertThat(result.degraded()).isFalse();
        assertThat(repository.findAll().stream()
                .filter(entry -> entry.getSourceList() == ListSource.OFAC_SDN)
                .count()).isEqualTo(1);
    }
}
