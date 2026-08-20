package com.kyclite.onboarding.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.kyclite.common.enums.Role;
import com.kyclite.onboarding.ApplicationFixtures;
import com.kyclite.onboarding.domain.EntityType;
import com.kyclite.onboarding.dto.ApplicationRequests;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/** Case creation, editing, validation, listing and authentication. */
class ApplicationApiIntegrationTest extends AbstractApiIntegrationTest {

    @Test
    @DisplayName("a maker creates a draft and becomes its owner")
    void createsADraft() throws Exception {
        mockMvc.perform(asMaker(post("/api/v1/applications"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(ApplicationFixtures.createRequest())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.makerId").value(MAKER))
                .andExpect(jsonPath("$.riskRating").value("LOW"))
                .andExpect(jsonPath("$.riskScore").value(24))
                .andExpect(jsonPath("$.riskAssessment.factors.length()").value(6))
                .andExpect(jsonPath("$.riskAssessment.sanctionsOverride").value(false))
                .andExpect(jsonPath("$.beneficialOwners[0].controllingStake").value(true))
                .andExpect(jsonPath("$.taxResidencies[0].crsReportable").value(true))
                // The version is whatever the write left behind; a client always echoes back
                // what it read rather than assuming a starting value.
                .andExpect(jsonPath("$.version").isNumber());
    }

    @Test
    @DisplayName("a request with no token is 401 with a problem body")
    void rejectsAnUnauthenticatedRequest() throws Exception {
        mockMvc.perform(get("/api/v1/applications"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHENTICATED"));
    }

    @Test
    @DisplayName("a garbled token is 401, not 500")
    void rejectsAMalformedToken() throws Exception {
        mockMvc.perform(get("/api/v1/applications").header("Authorization", "Bearer not.a.jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value("UNAUTHENTICATED"));
    }

    @Test
    @DisplayName("a checker may not create a case")
    void refusesCaseCreationByAChecker() throws Exception {
        mockMvc.perform(asChecker(post("/api/v1/applications"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(ApplicationFixtures.createRequest())))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN_ROLE"));
    }

    @Test
    @DisplayName("beneficial ownership over 100 per cent is 422, not a silently high score")
    void rejectsOwnershipOverOneHundredPercent() throws Exception {
        ApplicationRequests.CreateApplication request = new ApplicationRequests.CreateApplication(
                "Overcommitted Holdings Limited", EntityType.PRIVATE_LIMITED, "GB", "GB", "SOFTWARE",
                new BigDecimal("1000000.00"), new BigDecimal("50000.00"), false, 1,
                List.of(new ApplicationRequests.UboPayload("A Owner", LocalDate.of(1980, 1, 1), "GB",
                                new BigDecimal("70.00"), false),
                        new ApplicationRequests.UboPayload("B Owner", LocalDate.of(1980, 1, 1), "GB",
                                new BigDecimal("45.00"), false)),
                List.of());

        mockMvc.perform(asMaker(post("/api/v1/applications"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(request)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("OWNERSHIP_EXCEEDS_100"))
                .andExpect(jsonPath("$.totalOwnershipPercentage").value(115.00));
    }

    @Test
    @DisplayName("field-level validation failures list the offending fields")
    void reportsFieldValidationFailures() throws Exception {
        String body = """
                {"legalName":"","entityType":"PRIVATE_LIMITED","countryOfIncorporation":"gbr",
                 "countryOfOperation":"GB","industryCode":"SOFTWARE","annualTurnoverUsd":100,
                 "expectedMonthlyVolumeUsd":100,"pep":false,"ownershipLayers":0}""";

        mockMvc.perform(asMaker(post("/api/v1/applications"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.violations[*].field").isArray());
    }

    @Test
    @DisplayName("an unknown country is named in the error rather than surfacing as a constraint violation")
    void rejectsUnknownReferenceData() throws Exception {
        ApplicationRequests.CreateApplication request = new ApplicationRequests.CreateApplication(
                "Atlantis Trading Limited", EntityType.PRIVATE_LIMITED, "XX", "GB", "SOFTWARE",
                new BigDecimal("1000000.00"), new BigDecimal("50000.00"), false, 1, List.of(), List.of());

        mockMvc.perform(asMaker(post("/api/v1/applications"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.countryOfIncorporation").value("XX"));
    }

    @Test
    @DisplayName("only the owning maker may edit a draft")
    void refusesEditsByAnotherMaker() throws Exception {
        UUID id = createDraft();

        mockMvc.perform(as(put("/api/v1/applications/{id}", id), OTHER_MAKER, Role.MAKER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(ApplicationFixtures.updateRequestFrom(
                                ApplicationFixtures.createRequest(), 0L))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("NOT_OWNING_MAKER"));
    }

    @Test
    @DisplayName("editing against a stale version is 409 OPTIMISTIC_LOCK_CONFLICT")
    void rejectsAStaleWrite() throws Exception {
        UUID id = createDraft();
        long version = versionOf(id);

        // First edit succeeds and moves the version on.
        mockMvc.perform(asMaker(put("/api/v1/applications/{id}", id))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(ApplicationFixtures.updateRequestFrom(
                                ApplicationFixtures.createRequest(), version))))
                .andExpect(status().isOk());

        // A second client still holding the old version must not overwrite it.
        mockMvc.perform(asMaker(put("/api/v1/applications/{id}", id))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(ApplicationFixtures.updateRequestFrom(
                                ApplicationFixtures.createRequest(), version))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("OPTIMISTIC_LOCK_CONFLICT"))
                .andExpect(jsonPath("$.submittedVersion").value((int) version));
    }

    @Test
    @DisplayName("a submitted case is no longer editable")
    void refusesEditsAfterSubmission() throws Exception {
        stubScreeningClear();
        UUID id = createDraft();
        mockMvc.perform(asMaker(post("/api/v1/applications/{id}/submit", id)))
                .andExpect(status().isOk());

        mockMvc.perform(asMaker(put("/api/v1/applications/{id}", id))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(ApplicationFixtures.updateRequestFrom(
                                ApplicationFixtures.createRequest(), versionOf(id)))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("APPLICATION_NOT_EDITABLE"));
    }

    @Test
    @DisplayName("an unknown case id is 404 with a machine-readable code")
    void reportsAnUnknownCase() throws Exception {
        mockMvc.perform(asMaker(get("/api/v1/applications/{id}", UUID.randomUUID())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("APPLICATION_NOT_FOUND"));
    }

    @Test
    @DisplayName("the queue filters by status, rating and name fragment")
    void filtersTheQueue() throws Exception {
        stubScreeningClear();
        createDraft();
        UUID submitted = createDraft();
        mockMvc.perform(asMaker(post("/api/v1/applications/{id}/submit", submitted)))
                .andExpect(status().isOk());

        mockMvc.perform(asChecker(get("/api/v1/applications")).param("status", "DRAFT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].status").value("DRAFT"));

        mockMvc.perform(asChecker(get("/api/v1/applications")).param("riskRating", "LOW"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        mockMvc.perform(asChecker(get("/api/v1/applications")).param("q", "kestrel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        mockMvc.perform(asChecker(get("/api/v1/applications")).param("q", "no-such-client"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    @DisplayName("the queue paginates")
    void paginatesTheQueue() throws Exception {
        createDraft();
        createDraft();
        createDraft();

        mockMvc.perform(asChecker(get("/api/v1/applications")).param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.first").value(true))
                .andExpect(jsonPath("$.last").value(false));
    }

    @Test
    @DisplayName("the reference endpoints serve the seeded risk tables")
    void servesReferenceData() throws Exception {
        mockMvc.perform(asMaker(get("/api/v1/reference/countries")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(60)))
                .andExpect(jsonPath("$[?(@.code == 'IR')].fatfStatus").value(
                        org.hamcrest.Matchers.hasItem("BLACK_LIST")));

        mockMvc.perform(asMaker(get("/api/v1/reference/industries")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(25)))
                .andExpect(jsonPath("$[?(@.code == 'CRYPTO_VASP')].riskScore").value(
                        org.hamcrest.Matchers.hasItem(5)));
    }

    @Test
    @DisplayName("login issues a usable token for the requested role")
    void issuesTokens() throws Exception {
        String body = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"dana.checker","role":"CHECKER"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("dana.checker"))
                .andExpect(jsonPath("$.role").value("CHECKER"))
                .andReturn().getResponse().getContentAsString();

        String token = objectMapper.readTree(body).get("token").asText();

        mockMvc.perform(get("/api/v1/applications").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    /** The current optimistic-lock version, as a client would read it before editing. */
    protected long versionOf(UUID id) throws Exception {
        String body = mockMvc.perform(asMaker(get("/api/v1/applications/{id}", id)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("version").asLong();
    }

    /** Creates a draft as the default maker and returns its id. */
    protected UUID createDraft() throws Exception {
        String body = mockMvc.perform(asMaker(post("/api/v1/applications"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(ApplicationFixtures.createRequest())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        JsonNode node = objectMapper.readTree(body);
        return UUID.fromString(node.get("id").asText());
    }
}
