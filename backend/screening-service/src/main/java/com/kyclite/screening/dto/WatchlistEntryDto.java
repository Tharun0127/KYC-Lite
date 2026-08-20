package com.kyclite.screening.dto;

import com.kyclite.common.enums.ListSource;
import com.kyclite.common.enums.SubjectType;
import java.util.List;
import java.util.UUID;

/** Read model for the watchlist browser in the operations UI. */
public record WatchlistEntryDto(
        UUID id,
        ListSource sourceList,
        String sourceUid,
        String primaryName,
        SubjectType subjectType,
        List<String> aliases,
        List<String> countries,
        List<String> programs,
        String remarks) {
}
