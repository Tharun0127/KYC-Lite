package com.kyclite.screening.dto;

import java.time.Instant;

/**
 * Outcome of a list refresh.
 *
 * @param source where the rows came from: the live OFAC feed or the bundled sample
 * @param degraded true when the live download failed and the bundled list was kept
 */
public record WatchlistRefreshResult(
        String source,
        int entriesLoaded,
        int indexedBlockKeys,
        boolean degraded,
        String message,
        Instant refreshedAt) {
}
