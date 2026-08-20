package com.kyclite.screening.match;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Reduces a raw name to the canonical form the matching engine compares on.
 *
 * <p>Sanctions lists and client static data disagree about accents, punctuation and
 * incorporation suffixes far more often than they disagree about the name itself.
 * Normalising both sides first is what turns "Banque Générale d'Investissement S.A."
 * and "BANQUE GENERALE D INVESTISSEMENT SA" into the same string, so the fuzzy scorer
 * only has to absorb genuine spelling variation.
 */
@Component
public class NameNormalizer {

    /** Combining marks left behind by NFD decomposition. */
    private static final Pattern DIACRITICS = Pattern.compile("\\p{InCombiningDiacriticalMarks}+");

    /**
     * Full stops and apostrophes are deleted rather than replaced with a space, because
     * they sit <em>inside</em> tokens: "S.A." has to collapse to "SA" so the suffix
     * stripper recognises it, and splitting it into "S A" would defeat that.
     */
    private static final Pattern INTRA_WORD_PUNCTUATION = Pattern.compile("[.'‘’ʼ]");

    /** Every other non-alphanumeric character separates tokens. */
    private static final Pattern PUNCTUATION = Pattern.compile("[^\\p{L}\\p{Nd} ]");

    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    /**
     * Corporate form indicators, compared after punctuation has been stripped, which
     * is why "S.A." appears here as "SA".
     */
    private static final Set<String> LEGAL_SUFFIXES = Set.of(
            "LTD", "LIMITED", "LLC", "INC", "PVT", "CO", "CORP", "CORPORATION",
            "GMBH", "SA", "NV", "BV", "PLC");

    /**
     * @return the normalised name, or an empty string when the input carries no
     *         letters or digits at all
     */
    public String normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD);
        String withoutMarks = DIACRITICS.matcher(decomposed).replaceAll("");
        String upper = withoutMarks.toUpperCase(java.util.Locale.ROOT);
        String joined = INTRA_WORD_PUNCTUATION.matcher(upper).replaceAll("");
        String depunctuated = PUNCTUATION.matcher(joined).replaceAll(" ");
        String collapsed = WHITESPACE.matcher(depunctuated).replaceAll(" ").trim();
        return stripLegalSuffixes(collapsed);
    }

    /** Splits a normalised name into its tokens; an empty name yields no tokens. */
    public List<String> tokenize(String normalized) {
        if (normalized.isEmpty()) {
            return List.of();
        }
        return Arrays.asList(normalized.split(" "));
    }

    /**
     * Removes trailing corporate-form tokens, repeatedly, so "PVT LTD" and
     * "CORPORATION LLC" both fall away.
     *
     * <p>The last remaining token is never removed: an entity legitimately named
     * "CO" must not normalise to nothing.
     */
    private String stripLegalSuffixes(String name) {
        String[] tokens = name.isEmpty() ? new String[0] : name.split(" ");
        int end = tokens.length;
        while (end > 1 && LEGAL_SUFFIXES.contains(tokens[end - 1])) {
            end--;
        }
        return String.join(" ", Arrays.copyOfRange(tokens, 0, end));
    }
}
