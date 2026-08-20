package com.kyclite.onboarding.risk;

import com.kyclite.onboarding.config.RiskProperties;
import com.kyclite.onboarding.domain.ClientApplication;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Produces the assessment the rest of the system uses, and keeps the two engines honest
 * about each other.
 *
 * <p>The Java engine always runs, because only it can explain the score. When the
 * configured engine is PL/SQL its total is authoritative -- the database is the system
 * of record -- but any disagreement with the Java engine is logged loudly, because
 * silent divergence between a documented model and its implementation is exactly the
 * finding a model-risk review exists to catch.
 *
 * <p>The engine is configurable because the H2-backed fast test suite has no PL/SQL to
 * call; the Oracle profile runs against the package.
 */
@Service
@Slf4j
public class RiskAssessmentService {

    private final JavaRiskScoringService javaEngine;
    private final PlSqlRiskScoringService plSqlEngine;
    private final RiskProperties properties;

    public RiskAssessmentService(JavaRiskScoringService javaEngine,
                                 PlSqlRiskScoringService plSqlEngine,
                                 RiskProperties properties) {
        this.javaEngine = javaEngine;
        this.plSqlEngine = plSqlEngine;
        this.properties = properties;
    }

    @Transactional(readOnly = true)
    public RiskAssessment assess(ClientApplication application) {
        RiskAssessment explained = javaEngine.explain(application);

        if (properties.engine() != RiskProperties.Engine.PLSQL) {
            return explained;
        }

        int databaseScore = plSqlEngine.calculateScore(application);
        if (databaseScore != explained.score()) {
            log.error("CRA engine divergence on application {}: {} scored {}, {} scored {}. "
                            + "Using the database score; investigate before the next model review.",
                    application.getId(), plSqlEngine.engineName(), databaseScore,
                    javaEngine.engineName(), explained.score());
        }
        return explained.withScore(databaseScore);
    }
}
