package com.kyclite.onboarding.service;

import com.kyclite.onboarding.domain.AuditEvent;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.kyclite.onboarding.repository.AuditEventRepository;

/** Read-only access to the regulatory journal, oldest first so it reads as a narrative. */
@Service
public class AuditQueryService {

    private final AuditEventRepository auditEvents;

    public AuditQueryService(AuditEventRepository auditEvents) {
        this.auditEvents = auditEvents;
    }

    @Transactional(readOnly = true)
    public Page<AuditEvent> findForApplication(UUID applicationId, Pageable pageable) {
        return auditEvents.findByApplicationIdOrderByOccurredAtAsc(applicationId, pageable);
    }
}
