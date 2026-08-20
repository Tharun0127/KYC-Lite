package com.kyclite.screening.loader;

import com.kyclite.screening.dto.WatchlistRefreshResult;
import com.kyclite.screening.service.WatchlistService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Brings the matching index up before the service starts taking traffic.
 *
 * <p>Screening against an empty index would return CLEAR for everything, which is the
 * one failure mode a sanctions system must never have, so this runs at startup rather
 * than lazily on first request.
 */
@Component
@Order(1)
@Slf4j
public class WatchlistBootstrapRunner implements CommandLineRunner {

    private final WatchlistService watchlistService;

    public WatchlistBootstrapRunner(WatchlistService watchlistService) {
        this.watchlistService = watchlistService;
    }

    @Override
    public void run(String... args) {
        WatchlistRefreshResult result = watchlistService.loadSampleIfEmpty();
        log.info("Watchlist ready: {} entries across {} blocking keys ({})",
                result.entriesLoaded(), result.indexedBlockKeys(), result.source());
    }
}
