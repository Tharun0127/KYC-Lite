package com.kyclite.onboarding.integration;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.github.tomakehurst.wiremock.client.WireMock;
import com.kyclite.common.enums.OverallDecision;
import com.kyclite.onboarding.ApplicationFixtures;
import com.kyclite.onboarding.client.ScreeningClient;
import com.kyclite.onboarding.domain.ApplicationStatus;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/**
 * What happens to a case when the screening service is not there.
 *
 * <p>The requirement is narrow and absolute: an unscreened case must never reach a state
 * a checker can approve from. Everything else about the degradation -- how many retries,
 * when the breaker opens -- is tuning; that one property is the control.
 */
class ScreeningResilienceIntegrationTest extends AbstractApiIntegrationTest {

    @Test
    @DisplayName("an unavailable screening service parks the case in SCREENING, not PENDING_APPROVAL")
    void parksTheCaseWhenScreeningIsUnavailable() throws Exception {
        stubScreeningUnavailable();
        UUID id = createDraft();

        mockMvc.perform(asMaker(post("/api/v1/applications/{id}/submit", id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SCREENING"))
                .andExpect(jsonPath("$.screeningResults").isEmpty());

        assertThat(applications.findById(id).orElseThrow().getStatus())
                .isEqualTo(ApplicationStatus.SCREENING);
    }

    @Test
    @DisplayName("a parked case cannot be approved: it is not in an approvable state")
    void refusesApprovalOfAParkedCase() throws Exception {
        stubScreeningUnavailable();
        UUID id = createDraft();
        mockMvc.perform(asMaker(post("/api/v1/applications/{id}/submit", id))).andExpect(status().isOk());

        mockMvc.perform(asChecker(post("/api/v1/applications/{id}/approve", id))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("INVALID_STATE_TRANSITION"))
                .andExpect(jsonPath("$.currentStatus").value("SCREENING"));
    }

    @Test
    @DisplayName("the retry endpoint recovers a parked case once screening is back")
    void retriesAParkedCase() throws Exception {
        stubScreeningUnavailable();
        UUID id = createDraft();
        mockMvc.perform(asMaker(post("/api/v1/applications/{id}/submit", id))).andExpect(status().isOk());

        // Screening comes back, and the breaker is reset the way a wait-duration expiry
        // would reset it in production.
        screeningService.resetAll();
        circuitBreakers.circuitBreaker(ScreeningClient.CIRCUIT_BREAKER).reset();
        stubScreeningClear();

        mockMvc.perform(asMaker(post("/api/v1/applications/{id}/retry-screening", id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.screeningResults.length()").value(1));
    }

    @Test
    @DisplayName("retrying a case that is not parked is refused")
    void refusesRetryOfANonParkedCase() throws Exception {
        UUID id = createDraft();

        mockMvc.perform(asMaker(post("/api/v1/applications/{id}/retry-screening", id)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("INVALID_STATE_TRANSITION"))
                .andExpect(jsonPath("$.currentStatus").value("DRAFT"));
    }

    @Test
    @DisplayName("a transient failure is absorbed by the retry rather than parking the case")
    void retriesThroughATransientFailure() throws Exception {
        screeningService.stubFor(WireMock.post(urlPathEqualTo("/api/v1/screening/screen"))
                .inScenario("flaky")
                .whenScenarioStateIs(com.github.tomakehurst.wiremock.stubbing.Scenario.STARTED)
                .willReturn(aResponse().withStatus(503))
                .willSetStateTo("recovered"));
        screeningService.stubFor(WireMock.post(urlPathEqualTo("/api/v1/screening/screen"))
                .inScenario("flaky")
                .whenScenarioStateIs("recovered")
                .willReturn(aResponse().withStatus(201)
                        .withHeader("Content-Type", "application/json")
                        .withBody(screeningResponseJson(OverallDecision.CLEAR, List.of()))));

        UUID id = createDraft();

        mockMvc.perform(asMaker(post("/api/v1/applications/{id}/submit", id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"));

        // Two attempts: the failure and the retry that succeeded.
        screeningService.verify(2, postRequestedFor(urlPathEqualTo("/api/v1/screening/screen")));
    }

    @Test
    @DisplayName("a sustained outage opens the breaker and stops calling the dead service")
    void opensTheBreakerUnderSustainedFailure() throws Exception {
        stubScreeningUnavailable();

        // The test profile opens the breaker after two calls at a 50 per cent failure rate.
        for (int i = 0; i < 3; i++) {
            UUID id = createDraft();
            mockMvc.perform(asMaker(post("/api/v1/applications/{id}/submit", id)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("SCREENING"));
        }

        assertThat(circuitBreakers.circuitBreaker(ScreeningClient.CIRCUIT_BREAKER).getState())
                .isIn(io.github.resilience4j.circuitbreaker.CircuitBreaker.State.OPEN,
                        io.github.resilience4j.circuitbreaker.CircuitBreaker.State.HALF_OPEN);

        int callsSoFar = screeningService.countRequestsMatching(
                postRequestedFor(urlPathEqualTo("/api/v1/screening/screen")).build()).getCount();

        UUID afterOpen = createDraft();
        mockMvc.perform(asMaker(post("/api/v1/applications/{id}/submit", afterOpen)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SCREENING"));

        int callsAfter = screeningService.countRequestsMatching(
                postRequestedFor(urlPathEqualTo("/api/v1/screening/screen")).build()).getCount();

        assertThat(callsAfter - callsSoFar)
                .describedAs("an open breaker short-circuits rather than calling through")
                .isZero();
    }

    @Test
    @DisplayName("the screening request carries the entity and every beneficial owner")
    void sendsEverySubjectToBeScreened() throws Exception {
        stubScreeningClear();
        UUID id = createDraft();

        mockMvc.perform(asMaker(post("/api/v1/applications/{id}/submit", id))).andExpect(status().isOk());

        screeningService.verify(postRequestedFor(urlPathEqualTo("/api/v1/screening/screen"))
                .withRequestBody(WireMock.matchingJsonPath("$.applicationId", WireMock.equalTo(id.toString())))
                .withRequestBody(WireMock.matchingJsonPath(
                        "$.subjects[?(@.name == 'Kestrel Software Studio Limited' && @.subjectType == 'ENTITY')]"))
                .withRequestBody(WireMock.matchingJsonPath(
                        "$.subjects[?(@.name == 'Jane Marie Fletcher' && @.subjectType == 'INDIVIDUAL')]")));
    }

    private UUID createDraft() throws Exception {
        String body = mockMvc.perform(asMaker(post("/api/v1/applications"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(ApplicationFixtures.createRequest())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(objectMapper.readTree(body).get("id").asText());
    }
}
