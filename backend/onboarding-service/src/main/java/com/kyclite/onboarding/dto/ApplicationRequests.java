package com.kyclite.onboarding.dto;

import com.kyclite.common.enums.HitDisposition;
import com.kyclite.onboarding.domain.EntityType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Inbound payloads for the onboarding API, kept together because they share the same
 * validation vocabulary.
 *
 * <p>Field-level constraints cover shape. Rules that need the whole aggregate -- total
 * beneficial ownership over 100%, for instance -- are enforced in the service, because a
 * bean validator cannot express them without knowing the rest of the case.
 */
public final class ApplicationRequests {

    /** ISO-3166 alpha-2, upper case. */
    private static final String COUNTRY_PATTERN = "^[A-Z]{2}$";

    private ApplicationRequests() {
    }

    @Schema(description = "A new client onboarding case, created in DRAFT")
    public record CreateApplication(
            @NotBlank @Size(max = 300) String legalName,
            @NotNull EntityType entityType,
            @NotBlank @Pattern(regexp = COUNTRY_PATTERN, message = "must be an ISO-3166 alpha-2 code")
            String countryOfIncorporation,
            @NotBlank @Pattern(regexp = COUNTRY_PATTERN, message = "must be an ISO-3166 alpha-2 code")
            String countryOfOperation,
            @NotBlank @Size(max = 20) String industryCode,
            @NotNull @DecimalMin("0") @Digits(integer = 16, fraction = 2) BigDecimal annualTurnoverUsd,
            @NotNull @DecimalMin("0") @Digits(integer = 16, fraction = 2) BigDecimal expectedMonthlyVolumeUsd,
            boolean pep,
            @Min(1) @Max(20) int ownershipLayers,
            @Valid @Size(max = 50) List<UboPayload> beneficialOwners,
            @Valid @Size(max = 20) List<TaxResidencyPayload> taxResidencies) {
    }

    @Schema(description = "A full replacement of a DRAFT case; version guards against stale writes")
    public record UpdateApplication(
            @NotBlank @Size(max = 300) String legalName,
            @NotNull EntityType entityType,
            @NotBlank @Pattern(regexp = COUNTRY_PATTERN, message = "must be an ISO-3166 alpha-2 code")
            String countryOfIncorporation,
            @NotBlank @Pattern(regexp = COUNTRY_PATTERN, message = "must be an ISO-3166 alpha-2 code")
            String countryOfOperation,
            @NotBlank @Size(max = 20) String industryCode,
            @NotNull @DecimalMin("0") @Digits(integer = 16, fraction = 2) BigDecimal annualTurnoverUsd,
            @NotNull @DecimalMin("0") @Digits(integer = 16, fraction = 2) BigDecimal expectedMonthlyVolumeUsd,
            boolean pep,
            @Min(1) @Max(20) int ownershipLayers,
            @Valid @Size(max = 50) List<UboPayload> beneficialOwners,
            @Valid @Size(max = 20) List<TaxResidencyPayload> taxResidencies,

            @Schema(description = "Version the client last read; a mismatch is rejected with 409")
            @NotNull Long version) {
    }

    public record UboPayload(
            @NotBlank @Size(max = 200) String fullName,
            @NotNull @Past LocalDate dateOfBirth,
            @NotBlank @Pattern(regexp = COUNTRY_PATTERN, message = "must be an ISO-3166 alpha-2 code")
            String nationality,
            @NotNull @DecimalMin(value = "0.01") @Digits(integer = 3, fraction = 2)
            BigDecimal ownershipPercentage,
            boolean pep) {
    }

    public record TaxResidencyPayload(
            @NotBlank @Pattern(regexp = COUNTRY_PATTERN, message = "must be an ISO-3166 alpha-2 code")
            String country,
            @NotBlank @Size(max = 50) String tin,
            boolean crsReportable,
            boolean fatcaReportable) {
    }

    @Schema(description = "An analyst verdict on one screening hit")
    public record DispositionHit(
            @NotNull HitDisposition disposition,
            @NotBlank @Size(max = 1000) String comment) {
    }

    @Schema(description = "A checker's approve or reject decision")
    public record Decision(
            @Size(max = 1000) String comment) {
    }
}
