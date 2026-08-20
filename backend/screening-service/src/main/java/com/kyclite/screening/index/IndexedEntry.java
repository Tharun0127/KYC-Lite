package com.kyclite.screening.index;

import com.kyclite.common.enums.ListSource;
import com.kyclite.common.enums.SubjectType;
import java.util.List;
import java.util.UUID;

/**
 * A watchlist row flattened for matching: every searchable name is pre-normalised
 * once at load time so the scorer never normalises inside its inner loop.
 *
 * @param names normalised name forms, primary first, then aliases
 * @param displayNames the original spellings, positionally aligned with {@code names}
 */
public record IndexedEntry(
        UUID id,
        String sourceUid,
        ListSource listSource,
        SubjectType subjectType,
        List<String> programs,
        List<String> names,
        List<String> displayNames) {
}
