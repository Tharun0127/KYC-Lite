package com.kyclite.screening.match;

import org.springframework.stereotype.Component;

/**
 * Character-level similarity between two already-normalised names.
 *
 * <p>The two metrics fail in opposite directions, which is why the engine blends them
 * rather than picking one. Jaro-Winkler rewards a shared prefix and is forgiving about
 * transposition, so it handles transliteration variants ("MOHAMMED" / "MOHAMED") well
 * but is over-generous on short strings. Normalised Levenshtein counts real edits and
 * so penalises insertions and deletions the way an analyst would, but it has no notion
 * of where in the string the difference falls.
 *
 * <p>Both are implemented here rather than pulled from a text library: the scoring rule
 * is the regulated part of the system, so it is version-controlled and unit-tested
 * against published reference values instead of tracking a third-party release.
 */
@Component
public class NameSimilarity {

    private static final double JARO_WINKLER_WEIGHT = 0.6;
    private static final double LEVENSHTEIN_WEIGHT = 0.4;

    /** Standard Winkler prefix scale factor. */
    private static final double PREFIX_SCALE = 0.1;

    /** Winkler only boosts the first four characters of the common prefix. */
    private static final int MAX_PREFIX = 4;

    /**
     * Blended similarity on the 0-100 scale used throughout the API.
     *
     * @return 100 for identical inputs, 0 when either input is empty
     */
    public int score(String left, String right) {
        if (left == null || right == null || left.isEmpty() || right.isEmpty()) {
            return 0;
        }
        if (left.equals(right)) {
            return 100;
        }
        double blended = JARO_WINKLER_WEIGHT * jaroWinkler(left, right)
                + LEVENSHTEIN_WEIGHT * levenshteinRatio(left, right);
        return (int) Math.round(blended * 100.0);
    }

    /** Jaro-Winkler similarity in [0, 1]. */
    public double jaroWinkler(String left, String right) {
        double jaro = jaro(left, right);
        if (jaro <= 0.0) {
            return 0.0;
        }
        int prefix = commonPrefixLength(left, right);
        return jaro + prefix * PREFIX_SCALE * (1.0 - jaro);
    }

    /** Edit distance expressed as a similarity ratio in [0, 1]. */
    public double levenshteinRatio(String left, String right) {
        int longest = Math.max(left.length(), right.length());
        if (longest == 0) {
            return 1.0;
        }
        return 1.0 - ((double) levenshteinDistance(left, right) / longest);
    }

    /** Classic Jaro similarity in [0, 1]. */
    public double jaro(String left, String right) {
        int leftLength = left.length();
        int rightLength = right.length();
        if (leftLength == 0 || rightLength == 0) {
            return 0.0;
        }

        // Characters further apart than this window are not considered a match at all.
        int window = Math.max(leftLength, rightLength) / 2 - 1;
        if (window < 0) {
            window = 0;
        }

        boolean[] leftMatched = new boolean[leftLength];
        boolean[] rightMatched = new boolean[rightLength];
        int matches = 0;

        for (int i = 0; i < leftLength; i++) {
            int from = Math.max(0, i - window);
            int to = Math.min(i + window + 1, rightLength);
            for (int j = from; j < to; j++) {
                if (rightMatched[j] || left.charAt(i) != right.charAt(j)) {
                    continue;
                }
                leftMatched[i] = true;
                rightMatched[j] = true;
                matches++;
                break;
            }
        }

        if (matches == 0) {
            return 0.0;
        }

        // A transposition is a matched pair that appears in a different relative order.
        int halfTranspositions = 0;
        int rightIndex = 0;
        for (int i = 0; i < leftLength; i++) {
            if (!leftMatched[i]) {
                continue;
            }
            while (!rightMatched[rightIndex]) {
                rightIndex++;
            }
            if (left.charAt(i) != right.charAt(rightIndex)) {
                halfTranspositions++;
            }
            rightIndex++;
        }

        double m = matches;
        return (m / leftLength + m / rightLength + (m - halfTranspositions / 2.0) / m) / 3.0;
    }

    /** Levenshtein edit distance using a rolling two-row matrix. */
    public int levenshteinDistance(String left, String right) {
        int leftLength = left.length();
        int rightLength = right.length();
        if (leftLength == 0) {
            return rightLength;
        }
        if (rightLength == 0) {
            return leftLength;
        }

        int[] previous = new int[rightLength + 1];
        int[] current = new int[rightLength + 1];
        for (int j = 0; j <= rightLength; j++) {
            previous[j] = j;
        }

        for (int i = 1; i <= leftLength; i++) {
            current[0] = i;
            char leftChar = left.charAt(i - 1);
            for (int j = 1; j <= rightLength; j++) {
                int substitutionCost = leftChar == right.charAt(j - 1) ? 0 : 1;
                current[j] = Math.min(
                        Math.min(current[j - 1] + 1, previous[j] + 1),
                        previous[j - 1] + substitutionCost);
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return previous[rightLength];
    }

    private int commonPrefixLength(String left, String right) {
        int limit = Math.min(MAX_PREFIX, Math.min(left.length(), right.length()));
        int prefix = 0;
        while (prefix < limit && left.charAt(prefix) == right.charAt(prefix)) {
            prefix++;
        }
        return prefix;
    }
}
