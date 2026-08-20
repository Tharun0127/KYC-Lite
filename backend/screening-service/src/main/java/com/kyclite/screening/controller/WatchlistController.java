package com.kyclite.screening.controller;

import com.kyclite.common.constants.ApiConstants;
import com.kyclite.common.dto.PageResponse;
import com.kyclite.screening.dto.WatchlistEntryDto;
import com.kyclite.screening.dto.WatchlistRefreshResult;
import com.kyclite.screening.service.WatchlistService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping(ApiConstants.API_V1 + "/watchlist")
@Tag(name = "Watchlist", description = "Sanctions list contents and refresh")
public class WatchlistController {

    private final WatchlistService watchlistService;

    public WatchlistController(WatchlistService watchlistService) {
        this.watchlistService = watchlistService;
    }

    @PostMapping("/refresh")
    @Operation(
            summary = "Reload the sanctions list from the live OFAC SDN feed",
            description = """
                    Downloads the published OFAC SDN list, replaces the stored OFAC rows and
                    rebuilds the matching index.

                    If the feed is unreachable the call still returns 200 with
                    `degraded: true` and the previous list left untouched: a screening engine
                    that empties its own list on a network blip is more dangerous than one
                    running on yesterday's data.""")
    @ApiResponses(@ApiResponse(responseCode = "200", description = "Refresh attempted; inspect `degraded`"))
    public WatchlistRefreshResult refresh() {
        return watchlistService.refreshFromOfac();
    }

    @GetMapping("/entries")
    @Operation(summary = "Browse the sanctions list, optionally filtered by name fragment")
    public PageResponse<WatchlistEntryDto> entries(
            @Parameter(description = "Case-insensitive fragment of the primary name")
            @RequestParam(required = false) String q,
            @PageableDefault(size = 20) Pageable pageable) {
        return PageResponse.from(watchlistService.search(q, pageable));
    }
}
