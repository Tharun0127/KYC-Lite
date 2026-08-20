package com.kyclite.common.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * Inter-service screening contract.
 *
 * <p>The onboarding service sends the entity legal name plus every UBO name in a single
 * call, so one screening run produces one auditable result for the whole case file.
 */
public record ScreeningRequest(
        @NotNull UUID applicationId,
        @NotEmpty @Size(max = 200) @Valid List<ScreeningSubjectDto> subjects) {
}
