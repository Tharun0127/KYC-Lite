package com.kyclite.onboarding.risk;

import com.kyclite.onboarding.domain.ClientApplication;
import jakarta.persistence.EntityManager;
import jakarta.persistence.ParameterMode;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.StoredProcedureQuery;
import java.nio.ByteBuffer;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The Customer Risk Assessment as evaluated by Oracle.
 *
 * <p>Calls {@code PKG_RISK_ASSESSMENT.CALC_RISK_SCORE}, which reads the reference tables
 * and the beneficial-owner rows next to the data instead of dragging six result sets
 * back over the wire per application.
 *
 * <p>Registering parameter 1 as OUT is what tells Hibernate this is a function rather
 * than a procedure, so it emits <code>{ ?= call PKG_RISK_ASSESSMENT.CALC_RISK_SCORE(?) }</code>.
 */
@Service
public class PlSqlRiskScoringService implements RiskScoringService {

    private static final String FUNCTION = "PKG_RISK_ASSESSMENT.CALC_RISK_SCORE";

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    @Transactional(readOnly = true)
    public int calculateScore(ClientApplication application) {
        StoredProcedureQuery call = entityManager.createStoredProcedureQuery(FUNCTION);
        call.registerStoredProcedureParameter(1, Integer.class, ParameterMode.OUT);
        call.registerStoredProcedureParameter(2, byte[].class, ParameterMode.IN);
        call.setParameter(2, toRaw16(application.getId()));
        call.execute();

        Object result = call.getOutputParameterValue(1);
        if (result == null) {
            throw new IllegalStateException(FUNCTION + " returned no score for " + application.getId());
        }
        return ((Number) result).intValue();
    }

    @Override
    public String engineName() {
        return "plsql";
    }

    /**
     * Renders a UUID the way Hibernate stores it in RAW(16): most significant bits
     * first, big-endian, so the bind value matches the primary key on disk.
     */
    static byte[] toRaw16(UUID id) {
        return ByteBuffer.allocate(16)
                .putLong(id.getMostSignificantBits())
                .putLong(id.getLeastSignificantBits())
                .array();
    }
}
