package com.kyclite.onboarding.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kyclite.onboarding.ApplicationFixtures;
import jakarta.persistence.EntityManagerFactory;
import java.util.UUID;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

/**
 * The read-only GraphQL surface, over the same HTTP stack and the same security as REST.
 *
 * <p>{@link #batchLoadsNestedCollections()} is the point of the whole exercise: it counts
 * the SQL statements Hibernate issues and asserts the count does not grow with the number
 * of applications in the page. Without the {@code @BatchMapping} resolvers the same query
 * costs three statements per row, which is the N+1 problem GraphQL is notorious for
 * reintroducing.
 */
class GraphQlApiIntegrationTest extends AbstractApiIntegrationTest {

    private static final String GRAPHQL = "/graphql";

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Test
    @DisplayName("application(id) returns the case with its nested collections")
    void queriesOneApplicationWithItsNestedData() throws Exception {
        stubScreeningClear();
        UUID id = createDraft();

        String query = """
                {"query":"query($id: ID!) { application(id: $id) { \
                id legalName entityType status riskScore riskRating makerId \
                annualTurnoverUsd expectedMonthlyVolumeUsd createdAt \
                beneficialOwners { fullName ownershipPercentage controllingStake pep } \
                taxResidencies { country tin crsReportable } \
                auditEvents { eventType actorId actorRole toStatus } } }",
                 "variables":{"id":"%s"}}""".formatted(id);

        mockMvc.perform(asChecker(post(GRAPHQL)).contentType(MediaType.APPLICATION_JSON).content(query))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$.data.application.legalName").value("Kestrel Software Studio Limited"))
                .andExpect(jsonPath("$.data.application.status").value("DRAFT"))
                .andExpect(jsonPath("$.data.application.riskRating").value("LOW"))
                // Exact decimals are rendered as strings rather than coerced through a float.
                .andExpect(jsonPath("$.data.application.annualTurnoverUsd").value("450000.00"))
                .andExpect(jsonPath("$.data.application.beneficialOwners[0].fullName")
                        .value("Jane Marie Fletcher"))
                .andExpect(jsonPath("$.data.application.beneficialOwners[0].controllingStake").value(true))
                .andExpect(jsonPath("$.data.application.taxResidencies[0].country").value("GB"))
                .andExpect(jsonPath("$.data.application.auditEvents[0].eventType")
                        .value("APPLICATION_CREATED"));
    }

    @Test
    @DisplayName("applications(...) filters and paginates like the REST queue")
    void queriesTheApplicationsQueue() throws Exception {
        stubScreeningClear();
        createDraft();
        createDraft();

        String query = """
                {"query":"{ applications(status: DRAFT, riskRating: LOW, page: 0, size: 10) { \
                totalElements totalPages page size content { legalName status } } }"}""";

        mockMvc.perform(asChecker(post(GRAPHQL)).contentType(MediaType.APPLICATION_JSON).content(query))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$.data.applications.totalElements").value(2))
                .andExpect(jsonPath("$.data.applications.content.length()").value(2))
                .andExpect(jsonPath("$.data.applications.content[0].status").value("DRAFT"));
    }

    @Test
    @DisplayName("nested collections are batch loaded: the SQL count does not grow with the page")
    void batchLoadsNestedCollections() throws Exception {
        stubScreeningClear();
        for (int i = 0; i < 6; i++) {
            createDraft();
        }

        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();

        String query = """
                {"query":"{ applications(page: 0, size: 10) { content { \
                legalName beneficialOwners { fullName } taxResidencies { country } \
                auditEvents { eventType } } } }"}""";

        mockMvc.perform(asChecker(post(GRAPHQL)).contentType(MediaType.APPLICATION_JSON).content(query))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$.data.applications.content.length()").value(6))
                .andExpect(jsonPath("$.data.applications.content[0].beneficialOwners.length()").value(1));

        // One count, one page query, and one batch query per nested collection. A per-item
        // resolver would issue eighteen more than this for six applications.
        assertThat(statistics.getPrepareStatementCount())
                .describedAs("SQL statements issued for a six-row page with three nested collections")
                .isLessThanOrEqualTo(6);
    }

    @Test
    @DisplayName("an application with no beneficial owners resolves to an empty list, not null")
    void resolvesEmptyCollections() throws Exception {
        String create = """
                {"legalName":"Solo Trader Enterprises","entityType":"SOLE_PROPRIETOR",
                 "countryOfIncorporation":"GB","countryOfOperation":"GB","industryCode":"RETAIL",
                 "annualTurnoverUsd":80000.00,"expectedMonthlyVolumeUsd":6000.00,"pep":false,
                 "ownershipLayers":1,"beneficialOwners":[],"taxResidencies":[]}""";

        String body = mockMvc.perform(asMaker(post("/api/v1/applications"))
                        .contentType(MediaType.APPLICATION_JSON).content(create))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        UUID id = UUID.fromString(objectMapper.readTree(body).get("id").asText());

        String query = """
                {"query":"query($id: ID!) { application(id: $id) { legalName \
                beneficialOwners { fullName } taxResidencies { country } } }",
                 "variables":{"id":"%s"}}""".formatted(id);

        mockMvc.perform(asChecker(post(GRAPHQL)).contentType(MediaType.APPLICATION_JSON).content(query))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.errors").doesNotExist())
                .andExpect(jsonPath("$.data.application.beneficialOwners").isArray())
                .andExpect(jsonPath("$.data.application.beneficialOwners.length()").value(0))
                .andExpect(jsonPath("$.data.application.taxResidencies.length()").value(0));
    }

    @Test
    @DisplayName("an unknown id resolves to a GraphQL error, not a 500")
    void reportsAnUnknownApplicationAsAGraphQlError() throws Exception {
        String query = """
                {"query":"query($id: ID!) { application(id: $id) { legalName } }",
                 "variables":{"id":"%s"}}""".formatted(UUID.randomUUID());

        mockMvc.perform(asChecker(post(GRAPHQL)).contentType(MediaType.APPLICATION_JSON).content(query))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.errors").isArray())
                .andExpect(jsonPath("$.data.application").doesNotExist());
    }

    @Test
    @DisplayName("GraphQL is behind the same authentication as REST")
    void requiresAuthentication() throws Exception {
        mockMvc.perform(post(GRAPHQL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"query":"{ applications { totalElements } }"}"""))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("the server caps the page size a client can ask for")
    void capsTheRequestedPageSize() throws Exception {
        stubScreeningClear();
        createDraft();

        String query = """
                {"query":"{ applications(page: 0, size: 100000) { size } }"}""";

        mockMvc.perform(asChecker(post(GRAPHQL)).contentType(MediaType.APPLICATION_JSON).content(query))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.applications.size").value(100));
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
