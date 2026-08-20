package com.kyclite.onboarding.dto;

import com.kyclite.common.enums.HitDisposition;
import com.kyclite.common.enums.ListSource;
import com.kyclite.common.enums.OverallDecision;
import com.kyclite.common.enums.Role;
import com.kyclite.common.enums.SubjectType;
import com.kyclite.onboarding.domain.ApplicationStatus;
import com.kyclite.onboarding.domain.AuditEventType;
import com.kyclite.onboarding.domain.EntityType;
import com.kyclite.onboarding.domain.RiskRating;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Read models returned by the onboarding API. */
public final class ApplicationResponses {

    private ApplicationResponses() {
    }

    @Schema(description = "Row in the applications queue")
    public record ApplicationSummary(
            UUID id,
            String legalName,
            EntityType entityType,
            String countryOfIncorporation,
            String industryCode,
            ApplicationStatus status,
            Integer riskScore,
            RiskRating riskRating,
            String makerId,
            String checkerId,
            int pendingHits,
            Instant createdAt,
            Instant updatedAt,
            long version) {
    }

    @Schema(description = "The full case file")
    public record ApplicationDetail(
            UUID id,
            String legalName,
            EntityType entityType,
            String countryOfIncorporation,
            String countryOfOperation,
            String industryCode,
            BigDecimal annualTurnoverUsd,
            BigDecimal expectedMonthlyVolumeUsd,
            boolean pep,
            int ownershipLayers,
            ApplicationStatus status,
            Integer riskScore,
            RiskRating riskRating,
            String makerId,
            String checkerId,
            Instant createdAt,
            Instant updatedAt,
            long version,
            List<Ubo> beneficialOwners,
            List<TaxResidencyView> taxResidencies,
            RiskAssessmentView riskAssessment,
            List<ScreeningResultView> screeningResults) {
    }

    public record Ubo(
            UUID id,
            String fullName,
            LocalDate dateOfBirth,
            String nationality,
            BigDecimal ownershipPercentage,
            boolean pep,
            boolean controllingStake) {
    }

    public record TaxResidencyView(
            UUID id,
            String country,
            String tin,
            boolean crsReportable,
            boolean fatcaReportable) {
    }

    @Schema(description = "The CRA score with the factor breakdown behind it")
    public record RiskAssessmentView(
            Integer score,
            RiskRating rating,
            @Schema(description = "True when a confirmed sanctions match forced the rating to HIGH")
            boolean sanctionsOverride,
            List<RiskFactorView> factors) {
    }

    public record RiskFactorView(
            String code,
            String label,
            int weight,
            int points,
            String rationale) {
    }

    public record ScreeningResultView(
            UUID id,
            String subjectName,
            SubjectType subjectType,
            OverallDecision overallDecision,
            Instant screenedAt,
            List<ScreeningHitView> hits) {
    }

    public record ScreeningHitView(
            UUID id,
            UUID watchlistEntryId,
            String sourceUid,
            String subjectName,
            SubjectType subjectType,
            String matchedName,
            int matchScore,
            ListSource listSource,
            List<String> programs,
            HitDisposition disposition,
            String dispositionedBy,
            String dispositionComment,
            Instant dispositionedAt) {
    }

    public record AuditEventView(
            UUID id,
            AuditEventType eventType,
            ApplicationStatus fromStatus,
            ApplicationStatus toStatus,
            String actorId,
            Role actorRole,
            String payloadJson,
            Instant occurredAt) {
    }

    public record CountryReference(String code, String name, int riskScore, String fatfStatus) {
    }

    public record IndustryReference(String code, String description, int riskScore) {
    }
}
