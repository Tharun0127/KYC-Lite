package com.kyclite.onboarding.domain;

import com.kyclite.common.enums.Role;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/**
 * One entry in the append-only regulatory journal.
 *
 * <p>{@code @Immutable} stops Hibernate from ever issuing an UPDATE for this entity, and
 * there is no setter to reach. That is defence in depth rather than the guarantee: the
 * guarantee is TRG_AUDIT_EVENT_IMMUTABLE, which rejects UPDATE and DELETE at the
 * database, whatever the client.
 */
@Entity
@Table(name = "AUDIT_EVENT")
@Immutable
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuditEvent {

    @Id
    @Column(name = "ID", nullable = false)
    private UUID id;

    @Column(name = "APPLICATION_ID", nullable = false)
    private UUID applicationId;

    @Enumerated(EnumType.STRING)
    @Column(name = "EVENT_TYPE", nullable = false, length = 40)
    private AuditEventType eventType;

    @Enumerated(EnumType.STRING)
    @Column(name = "FROM_STATUS", length = 20)
    private ApplicationStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "TO_STATUS", length = 20)
    private ApplicationStatus toStatus;

    @Column(name = "ACTOR_ID", nullable = false, length = 64)
    private String actorId;

    @Enumerated(EnumType.STRING)
    @Column(name = "ACTOR_ROLE", nullable = false, length = 20)
    private Role actorRole;

    /** JSON snapshot of what the actor supplied, for evidencing the decision later. */
    @Lob
    @Column(name = "PAYLOAD_JSON")
    private String payloadJson;

    @Column(name = "OCCURRED_AT", nullable = false)
    private Instant occurredAt;
}
