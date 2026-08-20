package com.kyclite.onboarding.repository;

import com.kyclite.onboarding.domain.ApplicationStatus;
import com.kyclite.onboarding.domain.ClientApplication;
import com.kyclite.onboarding.domain.RiskRating;
import java.util.Locale;
import org.springframework.data.jpa.domain.Specification;

/**
 * Composable predicates for the applications queue.
 *
 * <p>The three filters are independently optional, which is four query shapes as derived
 * methods and one as a specification chain.
 */
public final class ClientApplicationSpecifications {

    /**
     * SQL LIKE has no default escape character, so one is nominated explicitly. Backslash
     * is the conventional choice and is not otherwise meaningful to LIKE.
     */
    private static final char ESCAPE_CHARACTER = '\\';

    private static final String ESCAPE = String.valueOf(ESCAPE_CHARACTER);

    private ClientApplicationSpecifications() {
    }

    /** Neutralises LIKE metacharacters in a user-supplied fragment. */
    private static String escapeWildcards(String fragment) {
        return fragment
                .replace(ESCAPE, ESCAPE + ESCAPE)
                .replace("%", ESCAPE + "%")
                .replace("_", ESCAPE + "_");
    }

    public static Specification<ClientApplication> hasStatus(ApplicationStatus status) {
        return status == null
                ? null
                : (root, query, cb) -> cb.equal(root.get("status"), status);
    }

    public static Specification<ClientApplication> hasRiskRating(RiskRating rating) {
        return rating == null
                ? null
                : (root, query, cb) -> cb.equal(root.get("riskRating"), rating);
    }

    /**
     * Case-insensitive legal-name fragment; backed by IX_APP_LEGAL_NAME_UPPER on Oracle.
     *
     * <p>Wildcards in the caller's fragment are escaped rather than passed through. A
     * user typing "50%" is searching for a name containing "50%", not asking for every
     * row, and the escape character has to be declared explicitly for the ESCAPE clause
     * to be well formed.
     */
    public static Specification<ClientApplication> legalNameContains(String fragment) {
        if (fragment == null || fragment.isBlank()) {
            return null;
        }
        String pattern = "%" + escapeWildcards(fragment.trim().toUpperCase(Locale.ROOT)) + "%";
        return (root, query, cb) -> cb.like(cb.upper(root.get("legalName")), pattern, ESCAPE_CHARACTER);
    }

    public static Specification<ClientApplication> ownedBy(String makerId) {
        return makerId == null
                ? null
                : (root, query, cb) -> cb.equal(root.get("makerId"), makerId);
    }
}
