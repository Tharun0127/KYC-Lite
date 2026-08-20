package com.kyclite.screening.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.kyclite.common.dto.ScreeningRequest;
import com.kyclite.common.dto.ScreeningResponse;
import com.kyclite.common.dto.ScreeningSubjectDto;
import com.kyclite.common.enums.SubjectType;
import com.kyclite.screening.repository.WatchlistEntryRepository;
import com.kyclite.screening.service.WatchlistService;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ScreeningApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private WatchlistService watchlistService;

    @Autowired
    private WatchlistEntryRepository repository;

    @MockBean
    private com.kyclite.screening.loader.SanctionsFeedClient feedClient;

    @BeforeEach
    void seedList() {
        repository.deleteAll();
        watchlistService.loadSampleIfEmpty();
    }

    @Test
    @DisplayName("POST /screen returns 201 with the run and its hits")
    void screensAnApplication() throws Exception {
        ScreeningRequest request = new ScreeningRequest(UUID.randomUUID(), List.of(
                new ScreeningSubjectDto("Orion Maritime Logistics Ltd", SubjectType.ENTITY),
                new ScreeningSubjectDto("Dmitry Volkov", SubjectType.INDIVIDUAL)));

        mockMvc.perform(post("/api/v1/screening/screen")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.overallDecision").value("CONFIRMED_MATCH"))
                .andExpect(jsonPath("$.hits.length()").value(greaterThanOrEqualTo(2)))
                .andExpect(jsonPath("$.hits[0].matchScore").value(100))
                .andExpect(jsonPath("$.hits[0].programs").isArray());
    }

    @Test
    @DisplayName("a screened run can be fetched back by id and by application")
    void storesAndReplaysTheRun() throws Exception {
        UUID applicationId = UUID.randomUUID();
        ScreeningRequest request = new ScreeningRequest(applicationId,
                List.of(new ScreeningSubjectDto("Orion Maritime Logistics Ltd", SubjectType.ENTITY)));

        String body = mockMvc.perform(post("/api/v1/screening/screen")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        ScreeningResponse created = objectMapper.readValue(body, ScreeningResponse.class);

        mockMvc.perform(get("/api/v1/screening/results/{id}", created.resultId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.applicationId").value(applicationId.toString()))
                .andExpect(jsonPath("$.hits.length()").value(1));

        mockMvc.perform(get("/api/v1/screening/results").param("applicationId", applicationId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].overallDecision").value("CONFIRMED_MATCH"));
    }

    @Test
    @DisplayName("an unknown result id is a 404 problem body carrying a machine-readable code")
    void reportsAnUnknownResultAsAProblemDetail() throws Exception {
        mockMvc.perform(get("/api/v1/screening/results/{id}", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value("SCREENING_RESULT_NOT_FOUND"))
                .andExpect(jsonPath("$.title").value("Not Found"))
                .andExpect(jsonPath("$.path").isNotEmpty());
    }

    @Test
    @DisplayName("an empty subject list fails validation with a 400 problem body")
    void rejectsARequestWithNoSubjects() throws Exception {
        String body = """
                {"applicationId":"%s","subjects":[]}""".formatted(UUID.randomUUID());

        mockMvc.perform(post("/api/v1/screening/screen")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.violations[0].field").value("subjects"));
    }

    @Test
    void rejectsAnUnparseableBody() throws Exception {
        mockMvc.perform(post("/api/v1/screening/screen")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
    }

    @Test
    void browsesTheWatchlistWithPagination() throws Exception {
        mockMvc.perform(get("/api/v1/watchlist/entries").param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(5))
                .andExpect(jsonPath("$.totalElements").value(500))
                .andExpect(jsonPath("$.first").value(true));

        mockMvc.perform(get("/api/v1/watchlist/entries").param("q", "Zagros Precision"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].sourceList").value("UN_CONSOLIDATED"))
                .andExpect(jsonPath("$.content[0].aliases[0]").value("Zagros Precision Tools"));
    }

    @Test
    @DisplayName("a refresh against an unreachable feed still answers 200, flagged degraded")
    void reportsADegradedRefreshWithoutFailingTheCall() throws Exception {
        org.mockito.Mockito.when(feedClient.fetchOfacSdnCsv())
                .thenThrow(new java.io.IOException("no route to host"));

        mockMvc.perform(post("/api/v1/watchlist/refresh"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.degraded").value(true))
                .andExpect(jsonPath("$.entriesLoaded").value(500));

        assertThat(repository.count()).isEqualTo(500);
    }

    @Test
    void publishesItsOpenApiDocument() throws Exception {
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("KYC-Lite Screening Service"))
                .andExpect(jsonPath("$.paths['/api/v1/screening/screen']").exists());
    }
}
