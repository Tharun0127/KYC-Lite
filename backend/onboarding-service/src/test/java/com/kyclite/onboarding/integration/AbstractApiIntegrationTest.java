package com.kyclite.onboarding.integration;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.kyclite.common.enums.ListSource;
import com.kyclite.common.enums.OverallDecision;
import com.kyclite.common.enums.Role;
import com.kyclite.common.enums.SubjectType;
import com.kyclite.onboarding.client.ScreeningClient;
import com.kyclite.onboarding.repository.AuditEventRepository;
import com.kyclite.onboarding.repository.ClientApplicationRepository;
import com.kyclite.onboarding.repository.ScreeningResultRepository;
import com.kyclite.onboarding.security.AuthRequests;
import com.kyclite.onboarding.security.JwtService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Shared harness for the onboarding API tests.
 *
 * <p>The screening service is a WireMock stub rather than a mocked bean, so the
 * RestClient, the JSON contract and the Resilience4j wrapping are all exercised. A
 * mocked {@code ScreeningClient} would pass even if the two services disagreed about the
 * shape of a screening response, which is the failure most worth catching at a service
 * boundary.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
abstract class AbstractApiIntegrationTest {

    protected static final String MAKER = "alice.maker";
    protected static final String OTHER_MAKER = "carol.maker";
    protected static final String CHECKER = "bob.checker";

    /**
     * One stub server for the whole JVM.
     *
     * <p>Every test class here shares a cached Spring context, so the screening base URL
     * is resolved once, when that context is first built. A per-class server would leave
     * later classes pointing at a port that has already been closed, and their cases would
     * park in SCREENING for reasons that have nothing to do with what they are testing.
     */
    protected static final WireMockServer screeningService =
            new WireMockServer(WireMockConfiguration.options().dynamicPort());

    static {
        screeningService.start();
        Runtime.getRuntime().addShutdownHook(new Thread(screeningService::stop));
    }

    @Autowired
    protected MockMvc mockMvc;

    @Autowired
    protected ObjectMapper objectMapper;

    @Autowired
    protected JwtService jwtService;

    @Autowired
    protected ClientApplicationRepository applications;

    @Autowired
    protected AuditEventRepository auditEvents;

    @Autowired
    protected ScreeningResultRepository screeningResults;

    @Autowired
    protected io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry circuitBreakers;

    @DynamicPropertySource
    static void screeningServiceUrl(DynamicPropertyRegistry registry) {
        registry.add("kyc.screening-client.base-url", () -> "http://localhost:" + screeningService.port());
    }

    @BeforeEach
    void resetState() {
        screeningService.resetAll();
        // The breaker is a context-scoped singleton; a previous class that exercised an
        // outage would otherwise leave it open for the next one.
        circuitBreakers.circuitBreaker(ScreeningClient.CIRCUIT_BREAKER).reset();
        screeningResults.deleteAll();
        applications.deleteAll();
        auditEvents.deleteAll();
    }

    /** Stubs the screening service to report the case clean. */
    protected void stubScreeningClear() {
        screeningService.stubFor(post(urlPathEqualTo("/api/v1/screening/screen"))
                .willReturn(aResponse()
                        .withStatus(201)
                        .withHeader("Content-Type", "application/json")
                        .withBody(screeningResponseJson(OverallDecision.CLEAR, List.of()))));
    }

    /** Stubs the screening service to return one potential match on the entity name. */
    protected void stubScreeningWithHit(String subjectName, int score) {
        screeningService.stubFor(post(urlPathEqualTo("/api/v1/screening/screen"))
                .willReturn(aResponse()
                        .withStatus(201)
                        .withHeader("Content-Type", "application/json")
                        .withBody(screeningResponseJson(
                                score >= 95 ? OverallDecision.CONFIRMED_MATCH : OverallDecision.POTENTIAL_MATCH,
                                List.of(hitJson(subjectName, score))))));
    }

    /** Stubs the screening service as unavailable, so the circuit breaker fallback runs. */
    protected void stubScreeningUnavailable() {
        screeningService.stubFor(post(urlPathEqualTo("/api/v1/screening/screen"))
                .willReturn(aResponse().withStatus(503)));
    }

    protected String screeningResponseJson(OverallDecision decision, List<String> hits) {
        return """
                {"resultId":"%s","applicationId":"%s","subjectName":"Screened Entity",\
                "overallDecision":"%s","screenedAt":"%s","hits":[%s]}"""
                .formatted(UUID.randomUUID(), UUID.randomUUID(), decision, Instant.now(),
                        String.join(",", hits));
    }

    protected String hitJson(String subjectName, int score) {
        return """
                {"watchlistEntryId":"%s","subjectName":"%s","subjectType":"%s","matchedName":"%s",\
                "matchScore":%d,"listSource":"%s","programs":["RUSSIA-EO14024"],"sourceUid":"900001"}"""
                .formatted(UUID.randomUUID(), subjectName, SubjectType.ENTITY,
                        "Orion Maritime Logistics Limited", score, ListSource.OFAC_SDN);
    }

    protected String tokenFor(String username, Role role) {
        AuthRequests.Token token = jwtService.issue(username, role);
        return token.token();
    }

    protected MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request,
                                               String username,
                                               Role role) {
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenFor(username, role));
    }

    protected MockHttpServletRequestBuilder asMaker(MockHttpServletRequestBuilder request) {
        return as(request, MAKER, Role.MAKER);
    }

    protected MockHttpServletRequestBuilder asChecker(MockHttpServletRequestBuilder request) {
        return as(request, CHECKER, Role.CHECKER);
    }

    protected String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }
}
