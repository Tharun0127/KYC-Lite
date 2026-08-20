-- ---------------------------------------------------------------------------
-- PKG_RISK_ASSESSMENT :: Customer Risk Assessment scoring engine
--
-- The CRA is expressed in PL/SQL because the reference data it reads
-- (COUNTRY_RISK, INDUSTRY_RISK) and the case data it scores live in the same
-- database: running the model next to the data avoids six round trips per
-- application and keeps the regulator-facing calculation in one auditable,
-- version-controlled object.
--
-- The identical model is implemented in Java (JavaRiskScoringService).
-- PlSqlJavaRiskParityTest asserts the two agree across twenty fixtures, which
-- is how we demonstrate that the database logic was validated rather than
-- trusted.
--
-- Weighting (sums to 100):
--   Country risk         30   max(incorporation, operation) / 5 * 30
--   Entity structure     15   structure score / 5 * 15
--   Industry risk        20   sector score / 5 * 20
--   Ownership opacity    15   min(layers, 5) / 5 * 10, plus 5 if no UBO >= 25%
--   PEP exposure         10   10 if applicant or any UBO is a PEP
--   Transaction profile  10   banded on expected monthly volume
--
-- Every factor divides evenly, so the total is always a whole number and the
-- Java and PL/SQL implementations cannot drift on rounding.
-- ---------------------------------------------------------------------------

CREATE OR REPLACE PACKAGE PKG_RISK_ASSESSMENT AS

    /**
     * Scores one client application on the 0-100 Customer Risk Assessment scale.
     * Raises ORA-20020 when the application does not exist.
     */
    FUNCTION CALC_RISK_SCORE(p_application_id IN RAW) RETURN NUMBER;

    /** Maps a CRA score onto its rating band: 0-33 LOW, 34-66 MEDIUM, 67-100 HIGH. */
    FUNCTION RATING_FOR_SCORE(p_score IN NUMBER) RETURN VARCHAR2;

END PKG_RISK_ASSESSMENT;
/

CREATE OR REPLACE PACKAGE BODY PKG_RISK_ASSESSMENT AS

    C_WEIGHT_COUNTRY    CONSTANT NUMBER := 30;
    C_WEIGHT_ENTITY     CONSTANT NUMBER := 15;
    C_WEIGHT_INDUSTRY   CONSTANT NUMBER := 20;
    C_WEIGHT_LAYERS     CONSTANT NUMBER := 10;
    C_OPAQUE_OWNER_FLAT CONSTANT NUMBER := 5;
    C_WEIGHT_PEP        CONSTANT NUMBER := 10;

    C_MAX_FACTOR_SCORE  CONSTANT NUMBER := 5;
    C_MAX_LAYERS        CONSTANT NUMBER := 5;
    C_CONTROLLING_STAKE CONSTANT NUMBER := 25;

    -- An unmapped country or sector is treated as mid-risk rather than as
    -- zero-risk: unknown must never be cheaper than known.
    C_DEFAULT_REF_SCORE CONSTANT NUMBER := 3;

    ------------------------------------------------------------------------
    -- Private helpers
    ------------------------------------------------------------------------

    FUNCTION country_score(p_code IN VARCHAR2) RETURN NUMBER IS
        l_score COUNTRY_RISK.RISK_SCORE%TYPE;
    BEGIN
        SELECT RISK_SCORE INTO l_score FROM COUNTRY_RISK WHERE CODE = p_code;
        RETURN l_score;
    EXCEPTION
        WHEN NO_DATA_FOUND THEN
            RETURN C_DEFAULT_REF_SCORE;
    END country_score;

    FUNCTION industry_score(p_code IN VARCHAR2) RETURN NUMBER IS
        l_score INDUSTRY_RISK.RISK_SCORE%TYPE;
    BEGIN
        SELECT RISK_SCORE INTO l_score FROM INDUSTRY_RISK WHERE CODE = p_code;
        RETURN l_score;
    EXCEPTION
        WHEN NO_DATA_FOUND THEN
            RETURN C_DEFAULT_REF_SCORE;
    END industry_score;

    FUNCTION entity_structure_score(p_entity_type IN VARCHAR2) RETURN NUMBER IS
    BEGIN
        -- Listed companies and sole traders are transparent by construction;
        -- trusts sit at the opposite end because the controlling mind is not
        -- visible from the register.
        RETURN CASE p_entity_type
                   WHEN 'PUBLIC_LISTED'   THEN 1
                   WHEN 'SOLE_PROPRIETOR' THEN 1
                   WHEN 'PRIVATE_LIMITED' THEN 2
                   WHEN 'PARTNERSHIP'     THEN 2
                   WHEN 'NGO'             THEN 4
                   WHEN 'TRUST'           THEN 5
                   ELSE C_DEFAULT_REF_SCORE
               END;
    END entity_structure_score;

    FUNCTION transaction_profile_points(p_monthly_volume IN NUMBER) RETURN NUMBER IS
    BEGIN
        IF p_monthly_volume < 100000 THEN
            RETURN 2;
        ELSIF p_monthly_volume < 1000000 THEN
            RETURN 6;
        ELSIF p_monthly_volume < 10000000 THEN
            RETURN 8;
        ELSE
            RETURN 10;
        END IF;
    END transaction_profile_points;

    ------------------------------------------------------------------------
    -- Public API
    ------------------------------------------------------------------------

    FUNCTION CALC_RISK_SCORE(p_application_id IN RAW) RETURN NUMBER IS

        CURSOR c_ubo(p_id IN RAW) IS
            SELECT OWNERSHIP_PERCENTAGE, IS_PEP
              FROM ULTIMATE_BENEFICIAL_OWNER
             WHERE APPLICATION_ID = p_id;

        l_app             CLIENT_APPLICATION%ROWTYPE;
        l_ubo             c_ubo%ROWTYPE;

        l_country_score   NUMBER;
        l_layers          NUMBER;
        l_total           NUMBER := 0;
        l_has_controller  BOOLEAN := FALSE;
        l_ubo_is_pep      BOOLEAN := FALSE;
    BEGIN
        SELECT * INTO l_app FROM CLIENT_APPLICATION WHERE ID = p_application_id;

        -- Factor 1: jurisdiction. The worse of the two countries drives the score,
        -- because exposure to a listed jurisdiction is not diluted by a clean one.
        l_country_score := GREATEST(country_score(l_app.COUNTRY_OF_INCORPORATION),
                                    country_score(l_app.COUNTRY_OF_OPERATION));
        l_total := l_total + (l_country_score / C_MAX_FACTOR_SCORE) * C_WEIGHT_COUNTRY;

        -- Factor 2: legal structure.
        l_total := l_total
                   + (entity_structure_score(l_app.ENTITY_TYPE) / C_MAX_FACTOR_SCORE) * C_WEIGHT_ENTITY;

        -- Factor 3: sector.
        l_total := l_total
                   + (industry_score(l_app.INDUSTRY_CODE) / C_MAX_FACTOR_SCORE) * C_WEIGHT_INDUSTRY;

        -- Factor 4: ownership opacity. Walk the beneficial owners once and collect
        -- both the controlling-stake flag and the PEP flag in a single pass.
        OPEN c_ubo(p_application_id);
        LOOP
            FETCH c_ubo INTO l_ubo;
            EXIT WHEN c_ubo%NOTFOUND;

            IF l_ubo.OWNERSHIP_PERCENTAGE >= C_CONTROLLING_STAKE THEN
                l_has_controller := TRUE;
            END IF;
            IF l_ubo.IS_PEP = 1 THEN
                l_ubo_is_pep := TRUE;
            END IF;
        END LOOP;
        CLOSE c_ubo;

        l_layers := LEAST(l_app.OWNERSHIP_LAYERS, C_MAX_LAYERS);
        l_total := l_total + (l_layers / C_MAX_LAYERS) * C_WEIGHT_LAYERS;

        -- No identifiable 25% owner means the true controller is hidden behind the
        -- structure, which is a standalone red flag rather than a matter of degree.
        IF NOT l_has_controller THEN
            l_total := l_total + C_OPAQUE_OWNER_FLAT;
        END IF;

        -- Factor 5: PEP exposure, at the applicant or at any beneficial owner.
        IF l_app.IS_PEP = 1 OR l_ubo_is_pep THEN
            l_total := l_total + C_WEIGHT_PEP;
        END IF;

        -- Factor 6: expected transaction profile.
        l_total := l_total + transaction_profile_points(l_app.EXPECTED_MONTHLY_VOLUME_USD);

        RETURN LEAST(GREATEST(ROUND(l_total), 0), 100);

    EXCEPTION
        WHEN NO_DATA_FOUND THEN
            -- Only the CLIENT_APPLICATION lookup can reach here; the reference-data
            -- helpers absorb their own misses.
            RAISE_APPLICATION_ERROR(-20020,
                'PKG_RISK_ASSESSMENT: no client application with id ' || RAWTOHEX(p_application_id));
        WHEN OTHERS THEN
            IF c_ubo%ISOPEN THEN
                CLOSE c_ubo;
            END IF;
            RAISE;
    END CALC_RISK_SCORE;

    FUNCTION RATING_FOR_SCORE(p_score IN NUMBER) RETURN VARCHAR2 IS
    BEGIN
        IF p_score IS NULL THEN
            RETURN NULL;
        ELSIF p_score <= 33 THEN
            RETURN 'LOW';
        ELSIF p_score <= 66 THEN
            RETURN 'MEDIUM';
        ELSE
            RETURN 'HIGH';
        END IF;
    END RATING_FOR_SCORE;

END PKG_RISK_ASSESSMENT;
/
