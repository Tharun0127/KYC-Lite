package com.kyclite.common.dto;

import com.kyclite.common.enums.OverallDecision;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Outcome of one screening run across every subject on an application. */
public record ScreeningResponse(
        UUID resultId,
        UUID applicationId,
        String subjectName,
        OverallDecision overallDecision,
        Instant screenedAt,
        List<ScreeningHitDto> hits) {
}
