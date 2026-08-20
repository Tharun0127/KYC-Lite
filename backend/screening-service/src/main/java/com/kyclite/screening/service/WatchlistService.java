package com.kyclite.screening.service;

import com.kyclite.common.enums.ListSource;
import com.kyclite.screening.config.ScreeningProperties;
import com.kyclite.screening.domain.WatchlistEntry;
import com.kyclite.screening.dto.WatchlistEntryDto;
import com.kyclite.screening.dto.WatchlistRefreshResult;
import com.kyclite.screening.index.WatchlistIndex;
import com.kyclite.screening.loader.OfacSdnParser;
import com.kyclite.screening.loader.SampleWatchlistCsvParser;
import com.kyclite.screening.loader.SanctionsFeedClient;
import com.kyclite.screening.mapper.WatchlistMapper;
import com.kyclite.screening.repository.WatchlistEntryRepository;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ResourceLoader;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Owns the sanctions list: what is stored, and what the matching index sees.
 *
 * <p>The bundled sample is loaded on first start so the platform is fully functional
 * with no network. A refresh against the live OFAC feed is an explicit operator action;
 * if it fails the existing list is left in place and the caller is told the refresh was
 * degraded, because a screening engine that silently empties its own list is worse than
 * one running on yesterday's data.
 */
@Service
@Slf4j
public class WatchlistService {

    private final WatchlistEntryRepository repository;
    private final WatchlistIndex index;
    private final WatchlistMapper mapper;
    private final SampleWatchlistCsvParser sampleParser;
    private final OfacSdnParser ofacParser;
    private final SanctionsFeedClient feedClient;
    private final ResourceLoader resourceLoader;
    private final ScreeningProperties properties;

    public WatchlistService(WatchlistEntryRepository repository,
                            WatchlistIndex index,
                            WatchlistMapper mapper,
                            SampleWatchlistCsvParser sampleParser,
                            OfacSdnParser ofacParser,
                            SanctionsFeedClient feedClient,
                            ResourceLoader resourceLoader,
                            ScreeningProperties properties) {
        this.repository = repository;
        this.index = index;
        this.mapper = mapper;
        this.sampleParser = sampleParser;
        this.ofacParser = ofacParser;
        this.feedClient = feedClient;
        this.resourceLoader = resourceLoader;
        this.properties = properties;
    }

    /**
     * Seeds the list from the bundled sample when the table is empty, then builds the
     * index. Idempotent, so a restart against a populated schema only reindexes.
     */
    @Transactional
    public WatchlistRefreshResult loadSampleIfEmpty() {
        long existing = repository.count();
        if (existing == 0) {
            List<WatchlistEntry> parsed = readSample();
            repository.saveAll(deduplicate(parsed));
            log.info("Seeded watchlist from bundled sample: {} entries", parsed.size());
        }
        return reindex("bundled-sample", false, existing == 0 ? "Sample list loaded" : "Existing list reindexed");
    }

    /**
     * Pulls the live OFAC SDN list and swaps it in.
     *
     * @return a degraded result, with the previous list untouched, when the feed is
     *         unreachable or returns nothing usable
     */
    @Transactional
    public WatchlistRefreshResult refreshFromOfac() {
        List<WatchlistEntry> downloaded;
        try {
            downloaded = ofacParser.parse(new StringReader(feedClient.fetchOfacSdnCsv()));
        } catch (IOException e) {
            log.warn("OFAC SDN refresh failed, keeping the current list: {}", e.getMessage());
            return reindex("ofac-sdn-live", true,
                    "Live OFAC SDN feed unavailable (" + e.getMessage() + "); the previous list is still in force");
        }

        if (downloaded.isEmpty()) {
            log.warn("OFAC SDN refresh returned no usable rows, keeping the current list");
            return reindex("ofac-sdn-live", true,
                    "Live OFAC SDN feed returned no usable rows; the previous list is still in force");
        }

        repository.deleteAllInBatch(repository.findAll().stream()
                .filter(entry -> entry.getSourceList() == ListSource.OFAC_SDN)
                .toList());
        repository.saveAll(deduplicate(downloaded));
        log.info("Refreshed OFAC SDN list: {} entries", downloaded.size());

        return reindex("ofac-sdn-live", false, "Live OFAC SDN list loaded");
    }

    @Transactional(readOnly = true)
    public Page<WatchlistEntryDto> search(String query, Pageable pageable) {
        String fragment = (query == null || query.isBlank()) ? null : query.trim();
        Page<WatchlistEntry> page = fragment == null
                ? repository.findAll(pageable)
                : repository.findByPrimaryNameContainingIgnoreCase(fragment, pageable);
        return page.map(mapper::toDto);
    }

    /** Rebuilds the in-memory index from whatever is currently persisted. */
    @Transactional(readOnly = true)
    public WatchlistRefreshResult reindex(String source, boolean degraded, String message) {
        index.rebuild(repository.findAllWithAliases());
        return new WatchlistRefreshResult(source, index.size(), index.blockCount(), degraded, message, Instant.now());
    }

    private List<WatchlistEntry> readSample() {
        try (Reader reader = new InputStreamReader(
                resourceLoader.getResource(properties.sampleCsv()).getInputStream(), StandardCharsets.UTF_8)) {
            return sampleParser.parse(reader);
        } catch (IOException e) {
            throw new IllegalStateException("Bundled watchlist sample could not be read: " + properties.sampleCsv(), e);
        }
    }

    /**
     * The published lists occasionally repeat an identifier across corrections; the
     * unique constraint on (source_list, source_uid) would otherwise reject the batch.
     */
    private List<WatchlistEntry> deduplicate(List<WatchlistEntry> entries) {
        Set<String> seen = new HashSet<>();
        return entries.stream()
                .filter(entry -> seen.add(entry.getSourceList() + "|" + entry.getSourceUid()))
                .toList();
    }
}
