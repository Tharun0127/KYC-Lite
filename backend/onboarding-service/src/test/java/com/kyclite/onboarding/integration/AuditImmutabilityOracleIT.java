package com.kyclite.onboarding.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.kyclite.common.enums.Role;
import com.kyclite.onboarding.domain.ApplicationStatus;
import com.kyclite.onboarding.domain.AuditEvent;
import com.kyclite.onboarding.domain.AuditEventType;
import com.kyclite.onboarding.repository.AuditEventRepository;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Proves the audit journal really is append-only.
 *
 * <p>The Hibernate {@code @Immutable} annotation on {@link AuditEvent} is a convenience:
 * it stops the ORM issuing an UPDATE. It is not the control. The control is
 * TRG_AUDIT_EVENT_IMMUTABLE, which rejects UPDATE and DELETE whatever the client -- an
 * ORM, a migration script, or a DBA at a SQL prompt.
 *
 * <p>These tests therefore go around JPA entirely and issue raw SQL, because that is the
 * threat model: a control that only holds when you use the right ORM annotation is not a
 * control a regulator would accept.
 */
class AuditImmutabilityOracleIT extends AbstractOracleIT {

    private static final UUID APPLICATION_ID = UUID.fromString("aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee");

    @Autowired
    private AuditEventRepository auditEvents;

    @Autowired
    private DataSource dataSource;

    private UUID eventId;

    @BeforeEach
    void insertAnEvent() {
        eventId = UUID.randomUUID();
        auditEvents.saveAndFlush(AuditEvent.builder()
                .id(eventId)
                .applicationId(APPLICATION_ID)
                .eventType(AuditEventType.APPLICATION_APPROVED)
                .fromStatus(ApplicationStatus.PENDING_APPROVAL)
                .toStatus(ApplicationStatus.APPROVED)
                .actorId("bob.checker")
                .actorRole(Role.CHECKER)
                .payloadJson("{\"comment\":\"Cleared for onboarding\"}")
                .occurredAt(Instant.now())
                .build());
    }

    @Test
    @DisplayName("UPDATE on AUDIT_EVENT raises ORA-20010")
    void refusesUpdate() throws Exception {
        Throwable thrown = catchThrowable(() -> {
            try (Connection connection = dataSource.getConnection();
                 PreparedStatement statement = connection.prepareStatement(
                         "UPDATE AUDIT_EVENT SET ACTOR_ID = ? WHERE ID = ?")) {
                statement.setString(1, "mallory");
                statement.setBytes(2, toRaw16(eventId));
                statement.executeUpdate();
            }
        });

        assertThat(thrown)
                .describedAs("the trigger must reject the update")
                .isNotNull()
                .hasMessageContaining("ORA-20010")
                .hasMessageContaining("append-only");
    }

    @Test
    @DisplayName("DELETE on AUDIT_EVENT raises ORA-20011")
    void refusesDelete() throws Exception {
        Throwable thrown = catchThrowable(() -> {
            try (Connection connection = dataSource.getConnection();
                 PreparedStatement statement = connection.prepareStatement(
                         "DELETE FROM AUDIT_EVENT WHERE ID = ?")) {
                statement.setBytes(1, toRaw16(eventId));
                statement.executeUpdate();
            }
        });

        assertThat(thrown)
                .isNotNull()
                .hasMessageContaining("ORA-20011")
                .hasMessageContaining("append-only");
    }

    @Test
    @DisplayName("the refused statements leave the row exactly as it was")
    void leavesTheRowIntact() {
        catchThrowable(this::refusesUpdate);
        catchThrowable(this::refusesDelete);

        AuditEvent reloaded = auditEvents.findById(eventId).orElseThrow();

        assertThat(reloaded.getActorId()).isEqualTo("bob.checker");
        assertThat(reloaded.getActorRole()).isEqualTo(Role.CHECKER);
        assertThat(reloaded.getEventType()).isEqualTo(AuditEventType.APPLICATION_APPROVED);
        assertThat(reloaded.getPayloadJson()).contains("Cleared for onboarding");
    }

    @Test
    @DisplayName("appending remains possible: the journal is append-only, not read-only")
    void stillAllowsInserts() {
        UUID second = UUID.randomUUID();

        auditEvents.saveAndFlush(AuditEvent.builder()
                .id(second)
                .applicationId(APPLICATION_ID)
                .eventType(AuditEventType.HIT_DISPOSITIONED)
                .actorId("bob.checker")
                .actorRole(Role.CHECKER)
                .occurredAt(Instant.now())
                .build());

        assertThat(auditEvents.findById(second)).isPresent();
        assertThat(auditEvents.countByApplicationId(APPLICATION_ID)).isGreaterThanOrEqualTo(2);
    }

    /** RAW(16) bind value in Hibernate's byte order: most significant bits first. */
    private static byte[] toRaw16(UUID id) {
        return java.nio.ByteBuffer.allocate(16)
                .putLong(id.getMostSignificantBits())
                .putLong(id.getLeastSignificantBits())
                .array();
    }
}
