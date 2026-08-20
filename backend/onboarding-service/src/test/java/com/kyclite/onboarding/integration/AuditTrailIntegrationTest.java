package com.kyclite.onboarding.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kyclite.common.enums.HitDisposition;
import com.kyclite.common.enums.Role;
import com.kyclite.onboarding.ApplicationFixtures;
import com.kyclite.onboarding.domain.AuditEvent;
import com.kyclite.onboarding.domain.AuditEventType;
import com.kyclite.onboarding.dto.ApplicationRequests;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/**
 * The audit journal, which is produced entirely by the AOP aspect.
 *
 * <p>These tests exist because the journalling is invisible in the service code: nothing
 * in WorkflowService mentions an AuditEvent, so only a test can show that removing the
 * aspect, or forgetting an {@code @Audited}, has broken the regulatory record.
 */
class AuditTrailIntegrationTest extends AbstractApiIntegrationTest {

    @Test
    @DisplayName("a full case life cycle produces one journal entry per action, in order")
    void journalsTheWholeLifecycle() throws Exception {
        stubScreeningWithHit("Kestrel Software Studio Limited", 88);
        UUID id = createDraft();

        mockMvc.perform(asMaker(put("/api/v1/applications/{id}", id))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(ApplicationFixtures.updateRequestFrom(
                                ApplicationFixtures.createRequest(), versionOf(id)))))
                .andExpect(status().isOk());

        mockMvc.perform(asMaker(post("/api/v1/applications/{id}/submit", id)))
                .andExpect(status().isOk());

        UUID hitId = firstHitId(id);
        mockMvc.perform(asChecker(post("/api/v1/applications/{id}/hits/{hitId}/disposition", id, hitId))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new ApplicationRequests.DispositionHit(
                                HitDisposition.FALSE_POSITIVE, "Different entity entirely"))))
                .andExpect(status().isOk());

        mockMvc.perform(asChecker(post("/api/v1/applications/{id}/approve", id))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"comment":"Cleared for onboarding"}"""))
                .andExpect(status().isOk());

        List<AuditEvent> journal = auditEvents.findByApplicationIdOrderByOccurredAtAsc(
                id, org.springframework.data.domain.Pageable.unpaged()).getContent();

        assertThat(journal).extracting(AuditEvent::getEventType).containsExactly(
                AuditEventType.APPLICATION_CREATED,
                AuditEventType.APPLICATION_UPDATED,
                AuditEventType.APPLICATION_SUBMITTED,
                AuditEventType.HIT_DISPOSITIONED,
                AuditEventType.APPLICATION_APPROVED);
    }

    @Test
    @DisplayName("each entry records who acted, in which role, and the status either side")
    void recordsTheActorAndTheStatusTransition() throws Exception {
        stubScreeningClear();
        UUID id = createDraft();
        mockMvc.perform(asMaker(post("/api/v1/applications/{id}/submit", id))).andExpect(status().isOk());
        mockMvc.perform(asChecker(post("/api/v1/applications/{id}/approve", id))
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());

        List<AuditEvent> journal = auditEvents.findByApplicationIdOrderByOccurredAtAsc(
                id, org.springframework.data.domain.Pageable.unpaged()).getContent();

        AuditEvent created = journal.getFirst();
        assertThat(created.getActorId()).isEqualTo(MAKER);
        assertThat(created.getActorRole()).isEqualTo(Role.MAKER);
        assertThat(created.getFromStatus()).isNull();
        assertThat(created.getToStatus()).isEqualTo(com.kyclite.onboarding.domain.ApplicationStatus.DRAFT);

        AuditEvent submitted = journal.get(1);
        assertThat(submitted.getFromStatus()).isEqualTo(com.kyclite.onboarding.domain.ApplicationStatus.DRAFT);
        assertThat(submitted.getToStatus())
                .isEqualTo(com.kyclite.onboarding.domain.ApplicationStatus.PENDING_APPROVAL);

        AuditEvent approved = journal.getLast();
        assertThat(approved.getActorId()).isEqualTo(CHECKER);
        assertThat(approved.getActorRole()).isEqualTo(Role.CHECKER);
        assertThat(approved.getFromStatus())
                .isEqualTo(com.kyclite.onboarding.domain.ApplicationStatus.PENDING_APPROVAL);
        assertThat(approved.getToStatus())
                .isEqualTo(com.kyclite.onboarding.domain.ApplicationStatus.APPROVED);
    }

    @Test
    @DisplayName("the payload snapshot captures what the actor supplied")
    void journalsThePayload() throws Exception {
        UUID id = createDraft();

        AuditEvent created = auditEvents.findByApplicationIdOrderByOccurredAtAsc(
                id, org.springframework.data.domain.Pageable.unpaged()).getContent().getFirst();

        assertThat(created.getPayloadJson())
                .contains("Kestrel Software Studio Limited")
                .contains("SOFTWARE")
                .contains("Jane Marie Fletcher");
    }

    @Test
    @DisplayName("a refused transition writes no journal entry: nothing happened to record")
    void writesNothingForARefusedTransition() throws Exception {
        stubScreeningClear();
        UUID id = createDraft();
        mockMvc.perform(asMaker(post("/api/v1/applications/{id}/submit", id))).andExpect(status().isOk());

        long before = auditEvents.countByApplicationId(id);

        mockMvc.perform(as(post("/api/v1/applications/{id}/approve", id), MAKER, Role.CHECKER)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());

        assertThat(auditEvents.countByApplicationId(id)).isEqualTo(before);
    }

    @Test
    @DisplayName("the audit endpoint serves the journal oldest first, paginated")
    void servesTheJournalOverHttp() throws Exception {
        stubScreeningClear();
        UUID id = createDraft();
        mockMvc.perform(asMaker(post("/api/v1/applications/{id}/submit", id))).andExpect(status().isOk());

        mockMvc.perform(asChecker(get("/api/v1/applications/{id}/audit", id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].eventType").value("APPLICATION_CREATED"))
                .andExpect(jsonPath("$.content[0].actorRole").value("MAKER"))
                .andExpect(jsonPath("$.content[1].eventType").value("APPLICATION_SUBMITTED"))
                .andExpect(jsonPath("$.content[1].toStatus").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.content[0].occurredAt").isNotEmpty());
    }

    @Test
    @DisplayName("a screening outage is journalled as a submission that reached SCREENING")
    void journalsADeferredScreening() throws Exception {
        stubScreeningUnavailable();
        UUID id = createDraft();

        mockMvc.perform(asMaker(post("/api/v1/applications/{id}/submit", id)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SCREENING"));

        List<AuditEvent> journal = auditEvents.findByApplicationIdOrderByOccurredAtAsc(
                id, org.springframework.data.domain.Pageable.unpaged()).getContent();

        assertThat(journal.getLast().getEventType()).isEqualTo(AuditEventType.APPLICATION_SUBMITTED);
        assertThat(journal.getLast().getToStatus())
                .isEqualTo(com.kyclite.onboarding.domain.ApplicationStatus.SCREENING);
    }

    private UUID createDraft() throws Exception {
        String body = mockMvc.perform(asMaker(post("/api/v1/applications"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(ApplicationFixtures.createRequest())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(objectMapper.readTree(body).get("id").asText());
    }

    private long versionOf(UUID id) throws Exception {
        String body = mockMvc.perform(asMaker(get("/api/v1/applications/{id}", id)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("version").asLong();
    }

    private UUID firstHitId(UUID applicationId) throws Exception {
        String body = mockMvc.perform(asChecker(get("/api/v1/applications/{id}", applicationId)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(objectMapper.readTree(body)
                .get("screeningResults").get(0).get("hits").get(0).get("id").asText());
    }
}
