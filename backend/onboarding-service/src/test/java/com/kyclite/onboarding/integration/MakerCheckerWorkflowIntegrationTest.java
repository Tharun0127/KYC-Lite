package com.kyclite.onboarding.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.kyclite.common.enums.HitDisposition;
import com.kyclite.common.enums.Role;
import com.kyclite.onboarding.ApplicationFixtures;
import com.kyclite.onboarding.domain.ApplicationStatus;
import com.kyclite.onboarding.dto.ApplicationRequests;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/**
 * The four-eyes controls, end to end over HTTP.
 *
 * <p>Each of these corresponds to a control a compliance function would ask to see
 * evidenced, so each asserts the specific error code as well as the status: "it failed"
 * is not the same evidence as "it failed for the right reason".
 */
class MakerCheckerWorkflowIntegrationTest extends AbstractApiIntegrationTest {

    @Test
    @DisplayName("a clean case runs DRAFT to PENDING_APPROVAL to APPROVED")
    void completesTheHappyPath() throws Exception {
        stubScreeningClear();
        UUID id = createDraft();

        mockMvc.perform(asMaker(post("/api/v1/applications/{id}/submit", id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.screeningResults.length()").value(1))
                .andExpect(jsonPath("$.screeningResults[0].overallDecision").value("CLEAR"));

        mockMvc.perform(asChecker(post("/api/v1/applications/{id}/approve", id))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"comment":"Reviewed, no adverse findings"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.checkerId").value(CHECKER));
    }

    @Test
    @DisplayName("the maker cannot approve their own case: 403 SEGREGATION_OF_DUTIES_VIOLATION")
    void refusesSelfApproval() throws Exception {
        stubScreeningClear();
        UUID id = submitted();

        // The maker holds a CHECKER token here, so this is the segregation control being
        // tested rather than the role check in front of it.
        mockMvc.perform(as(post("/api/v1/applications/{id}/approve", id), MAKER, Role.CHECKER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("SEGREGATION_OF_DUTIES_VIOLATION"))
                .andExpect(jsonPath("$.makerId").value(MAKER));

        assertThat(applications.findById(id).orElseThrow().getStatus())
                .isEqualTo(ApplicationStatus.PENDING_APPROVAL);
    }

    @Test
    @DisplayName("the maker cannot reject their own submitted case either")
    void refusesSelfRejection() throws Exception {
        stubScreeningClear();
        UUID id = submitted();

        mockMvc.perform(as(post("/api/v1/applications/{id}/reject", id), MAKER, Role.CHECKER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("SEGREGATION_OF_DUTIES_VIOLATION"));
    }

    @Test
    @DisplayName("a maker cannot approve at all: the role check refuses before the case is read")
    void refusesApprovalByAMakerRole() throws Exception {
        stubScreeningClear();
        UUID id = submitted();

        mockMvc.perform(as(post("/api/v1/applications/{id}/approve", id), OTHER_MAKER, Role.MAKER)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN_ROLE"));
    }

    @Test
    @DisplayName("approval is blocked while any hit is pending: 422 UNDISPOSITIONED_HITS")
    void refusesApprovalWithPendingHits() throws Exception {
        stubScreeningWithHit("Orion Maritime Logistics Ltd", 88);
        UUID id = submitted();

        mockMvc.perform(asChecker(get("/api/v1/applications/{id}", id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.screeningResults[0].hits[0].disposition").value("PENDING"))
                .andExpect(jsonPath("$.screeningResults[0].hits[0].matchScore").value(88))
                .andExpect(jsonPath("$.screeningResults[0].hits[0].programs[0]").value("RUSSIA-EO14024"));

        mockMvc.perform(asChecker(post("/api/v1/applications/{id}/approve", id))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.errorCode").value("UNDISPOSITIONED_HITS"))
                .andExpect(jsonPath("$.pendingHits").value(1));
    }

    @Test
    @DisplayName("a confirmed sanctions match blocks approval permanently: 409 SANCTIONS_MATCH_BLOCK")
    void refusesApprovalOnAConfirmedMatch() throws Exception {
        stubScreeningWithHit("Orion Maritime Logistics Ltd", 97);
        UUID id = submitted();
        UUID hitId = firstHitId(id);

        mockMvc.perform(asChecker(post("/api/v1/applications/{id}/hits/{hitId}/disposition", id, hitId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new ApplicationRequests.DispositionHit(
                                HitDisposition.TRUE_MATCH, "Confirmed against the SDN entry"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.riskRating").value("HIGH"))
                .andExpect(jsonPath("$.riskAssessment.sanctionsOverride").value(true))
                .andExpect(jsonPath("$.screeningResults[0].hits[0].disposition").value("TRUE_MATCH"))
                .andExpect(jsonPath("$.screeningResults[0].hits[0].dispositionedBy").value(CHECKER));

        mockMvc.perform(asChecker(post("/api/v1/applications/{id}/approve", id))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("SANCTIONS_MATCH_BLOCK"))
                .andExpect(jsonPath("$.trueMatchHits").value(1));
    }

    @Test
    @DisplayName("a case with a confirmed match can still be rejected")
    void allowsRejectionAfterAConfirmedMatch() throws Exception {
        stubScreeningWithHit("Orion Maritime Logistics Ltd", 97);
        UUID id = submitted();
        disposition(id, firstHitId(id), HitDisposition.TRUE_MATCH, "Confirmed");

        mockMvc.perform(asChecker(post("/api/v1/applications/{id}/reject", id))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"comment":"Confirmed sanctions match; relationship declined"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
    }

    @Test
    @DisplayName("dispositioning every hit as a false positive clears the way to approval")
    void allowsApprovalOnceHitsAreClearedAsFalsePositives() throws Exception {
        stubScreeningWithHit("Kestrel Software Studio Limited", 86);
        UUID id = submitted();

        disposition(id, firstHitId(id), HitDisposition.FALSE_POSITIVE,
                "Different jurisdiction and date of birth; not our client");

        mockMvc.perform(asChecker(post("/api/v1/applications/{id}/approve", id))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.riskAssessment.sanctionsOverride").value(false));
    }

    @Test
    @DisplayName("PENDING is not a verdict a checker can record")
    void refusesPendingAsADisposition() throws Exception {
        stubScreeningWithHit("Kestrel Software Studio Limited", 86);
        UUID id = submitted();

        mockMvc.perform(asChecker(post("/api/v1/applications/{id}/hits/{hitId}/disposition", id, firstHitId(id)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new ApplicationRequests.DispositionHit(
                                HitDisposition.PENDING, "Not sure yet"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
    }

    @Test
    @DisplayName("a hit belonging to another case cannot be dispositioned through this one")
    void refusesCrossCaseDisposition() throws Exception {
        stubScreeningWithHit("Kestrel Software Studio Limited", 90);
        UUID withHit = submitted();
        UUID hitId = firstHitId(withHit);

        stubScreeningClear();
        UUID other = submitted();

        mockMvc.perform(asChecker(post("/api/v1/applications/{id}/hits/{hitId}/disposition", other, hitId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new ApplicationRequests.DispositionHit(
                                HitDisposition.FALSE_POSITIVE, "Wrong case"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("HIT_NOT_FOUND"));
    }

    @Test
    @DisplayName("a maker cannot disposition a hit; that is a checker's judgement")
    void refusesDispositionByAMaker() throws Exception {
        stubScreeningWithHit("Kestrel Software Studio Limited", 90);
        UUID id = submitted();

        mockMvc.perform(asMaker(post("/api/v1/applications/{id}/hits/{hitId}/disposition", id, firstHitId(id)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new ApplicationRequests.DispositionHit(
                                HitDisposition.FALSE_POSITIVE, "Looks fine to me"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("FORBIDDEN_ROLE"));
    }

    @Test
    @DisplayName("an approved case cannot be approved or rejected again")
    void refusesTransitionsOutOfATerminalState() throws Exception {
        stubScreeningClear();
        UUID id = submitted();
        mockMvc.perform(asChecker(post("/api/v1/applications/{id}/approve", id))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());

        mockMvc.perform(asChecker(post("/api/v1/applications/{id}/approve", id))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("INVALID_STATE_TRANSITION"));

        mockMvc.perform(asChecker(post("/api/v1/applications/{id}/reject", id))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("INVALID_STATE_TRANSITION"));
    }

    @Test
    @DisplayName("a draft cannot be approved: it has not been screened")
    void refusesApprovalOfADraft() throws Exception {
        UUID id = createDraft();

        mockMvc.perform(asChecker(post("/api/v1/applications/{id}/approve", id))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("INVALID_STATE_TRANSITION"))
                .andExpect(jsonPath("$.currentStatus").value("DRAFT"));
    }

    @Test
    @DisplayName("a maker withdraws their own draft")
    void allowsAMakerToWithdrawTheirDraft() throws Exception {
        UUID id = createDraft();

        mockMvc.perform(asMaker(post("/api/v1/applications/{id}/reject", id))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"comment":"Client withdrew the application"}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
    }

    @Test
    @DisplayName("another maker cannot withdraw someone else's draft")
    void refusesWithdrawalByAnotherMaker() throws Exception {
        UUID id = createDraft();

        mockMvc.perform(as(post("/api/v1/applications/{id}/reject", id), OTHER_MAKER, Role.MAKER)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value("NOT_OWNING_MAKER"));
    }

    @Test
    @DisplayName("a case submitted twice is refused the second time")
    void refusesDoubleSubmission() throws Exception {
        stubScreeningClear();
        UUID id = submitted();

        mockMvc.perform(asMaker(post("/api/v1/applications/{id}/submit", id)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("INVALID_STATE_TRANSITION"));
    }

    /** Creates a draft, submits it, and returns its id. */
    private UUID submitted() throws Exception {
        UUID id = createDraft();
        mockMvc.perform(asMaker(post("/api/v1/applications/{id}/submit", id)))
                .andExpect(status().isOk());
        return id;
    }

    private UUID createDraft() throws Exception {
        String body = mockMvc.perform(asMaker(post("/api/v1/applications"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(ApplicationFixtures.createRequest())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(objectMapper.readTree(body).get("id").asText());
    }

    private UUID firstHitId(UUID applicationId) throws Exception {
        String body = mockMvc.perform(asChecker(get("/api/v1/applications/{id}", applicationId)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode hit = objectMapper.readTree(body)
                .get("screeningResults").get(0).get("hits").get(0);
        return UUID.fromString(hit.get("id").asText());
    }

    private void disposition(UUID applicationId, UUID hitId, HitDisposition verdict, String comment)
            throws Exception {
        mockMvc.perform(asChecker(post("/api/v1/applications/{id}/hits/{hitId}/disposition",
                        applicationId, hitId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new ApplicationRequests.DispositionHit(verdict, comment))))
                .andExpect(status().isOk());
    }
}
