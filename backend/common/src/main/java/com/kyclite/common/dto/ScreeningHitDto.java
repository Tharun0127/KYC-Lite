package com.kyclite.common.dto;

import com.kyclite.common.enums.ListSource;
import com.kyclite.common.enums.SubjectType;
import java.util.List;
import java.util.UUID;

/** A single candidate match returned by the matching engine, before any analyst verdict. */
public record ScreeningHitDto(
        UUID watchlistEntryId,
        String subjectName,
        SubjectType subjectType,
        String matchedName,
        int matchScore,
        ListSource listSource,
        List<String> programs,
        String sourceUid) {
}
