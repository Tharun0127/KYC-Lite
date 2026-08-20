package com.kyclite.onboarding.mapper;

import com.kyclite.onboarding.domain.AuditEvent;
import com.kyclite.onboarding.domain.ClientApplication;
import com.kyclite.onboarding.domain.CountryRisk;
import com.kyclite.onboarding.domain.IndustryRisk;
import com.kyclite.onboarding.domain.ScreeningHit;
import com.kyclite.onboarding.domain.ScreeningResult;
import com.kyclite.onboarding.domain.TaxResidency;
import com.kyclite.onboarding.domain.UltimateBeneficialOwner;
import com.kyclite.onboarding.dto.ApplicationRequests;
import com.kyclite.onboarding.dto.ApplicationResponses;
import com.kyclite.onboarding.risk.RiskFactor;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * Entity-to-DTO mapping.
 *
 * <p>MapStruct generates the field copies at compile time, so a renamed entity field
 * breaks the build rather than silently producing a null in an API response. Only the
 * genuinely non-mechanical conversions are written by hand below.
 */
@Mapper
public interface ApplicationMapper {

    /** The delimiter the screening service uses for its programme list. */
    String PROGRAM_DELIMITER = ";";

    @Mapping(target = "pendingHits", source = "pendingHits")
    ApplicationResponses.ApplicationSummary toSummary(ClientApplication application, int pendingHits);

    ApplicationResponses.Ubo toUbo(UltimateBeneficialOwner owner);

    List<ApplicationResponses.Ubo> toUbos(List<UltimateBeneficialOwner> owners);

    ApplicationResponses.TaxResidencyView toTaxResidency(TaxResidency residency);

    List<ApplicationResponses.TaxResidencyView> toTaxResidencies(List<TaxResidency> residencies);

    @Mapping(target = "programs", source = "programs", qualifiedByName = "splitPrograms")
    ApplicationResponses.ScreeningHitView toHitView(ScreeningHit hit);

    List<ApplicationResponses.ScreeningHitView> toHitViews(List<ScreeningHit> hits);

    ApplicationResponses.ScreeningResultView toResultView(ScreeningResult result);

    List<ApplicationResponses.ScreeningResultView> toResultViews(List<ScreeningResult> results);

    ApplicationResponses.AuditEventView toAuditView(AuditEvent event);

    ApplicationResponses.RiskFactorView toFactorView(RiskFactor factor);

    List<ApplicationResponses.RiskFactorView> toFactorViews(List<RiskFactor> factors);

    @Mapping(target = "name", source = "countryName")
    ApplicationResponses.CountryReference toCountryReference(CountryRisk country);

    List<ApplicationResponses.CountryReference> toCountryReferences(List<CountryRisk> countries);

    ApplicationResponses.IndustryReference toIndustryReference(IndustryRisk industry);

    List<ApplicationResponses.IndustryReference> toIndustryReferences(List<IndustryRisk> industries);

    @Mapping(target = "id", source = "id")
    UltimateBeneficialOwner toUboEntity(ApplicationRequests.UboPayload payload, UUID id);

    @Mapping(target = "id", source = "id")
    TaxResidency toTaxResidencyEntity(ApplicationRequests.TaxResidencyPayload payload, UUID id);

    /** Programmes arrive as one delimited column and are presented as a list. */
    @org.mapstruct.Named("splitPrograms")
    default List<String> splitPrograms(String programs) {
        if (programs == null || programs.isBlank()) {
            return List.of();
        }
        return Arrays.stream(programs.split(PROGRAM_DELIMITER))
                .map(String::trim)
                .filter(part -> !part.isEmpty())
                .toList();
    }
}
