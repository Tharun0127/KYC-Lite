package com.kyclite.screening.index;

import com.kyclite.screening.domain.WatchlistEntry;
import com.kyclite.screening.match.NameNormalizer;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * In-memory inverted index over the sanctions list, keyed on the first three
 * characters of every name token.
 *
 * <p>Screening a name against a full list is O(list size) per subject, and a case with
 * a dozen beneficial owners multiplies that. Blocking on a token prefix reduces the
 * candidate set to the handful of rows that could plausibly score above the threshold,
 * which is what keeps a ten-thousand-row screen inside the two-second budget.
 *
 * <p>The trade-off is explicit: a candidate is only reachable if it shares a
 * three-character token prefix with the query, so a misspelling in the first three
 * characters of <em>every</em> token is invisible to the engine. That is the standard
 * blocking compromise, and it is the reason the discard threshold sits at 85 rather
 * than lower.
 *
 * <p>Reads are lock-free: {@link #rebuild} publishes a fresh immutable snapshot through
 * a volatile field, so a list refresh never blocks an in-flight screen.
 */
@Component
@Slf4j
public class WatchlistIndex {

    /** Token prefix length used for blocking. */
    static final int BLOCK_KEY_LENGTH = 3;

    private final NameNormalizer normalizer;

    private volatile Snapshot snapshot = Snapshot.empty();

    public WatchlistIndex(NameNormalizer normalizer) {
        this.normalizer = normalizer;
    }

    /** Replaces the whole index with one built from {@code entries}. */
    public void rebuild(Collection<WatchlistEntry> entries) {
        long startedAt = System.nanoTime();

        List<IndexedEntry> indexed = new ArrayList<>(entries.size());
        Map<String, List<Integer>> accumulator = new HashMap<>();

        for (WatchlistEntry entry : entries) {
            List<String> displayNames = entry.allNames();
            List<String> normalizedNames = new ArrayList<>(displayNames.size());
            Set<String> blockKeys = new HashSet<>();

            for (String displayName : displayNames) {
                String normalized = normalizer.normalize(displayName);
                normalizedNames.add(normalized);
                blockKeys.addAll(blockKeysFor(normalized));
            }

            int position = indexed.size();
            indexed.add(new IndexedEntry(
                    entry.getId(),
                    entry.getSourceUid(),
                    entry.getSourceList(),
                    entry.getSubjectType(),
                    List.copyOf(entry.getPrograms()),
                    List.copyOf(normalizedNames),
                    List.copyOf(displayNames)));

            for (String key : blockKeys) {
                accumulator.computeIfAbsent(key, unused -> new ArrayList<>()).add(position);
            }
        }

        Map<String, int[]> blocks = HashMap.newHashMap(accumulator.size());
        accumulator.forEach((key, positions) -> blocks.put(key, positions.stream().mapToInt(Integer::intValue).toArray()));

        this.snapshot = new Snapshot(List.copyOf(indexed), Map.copyOf(blocks));

        log.info("Watchlist index rebuilt: {} entries, {} blocking keys, {} ms",
                indexed.size(), blocks.size(), (System.nanoTime() - startedAt) / 1_000_000);
    }

    /**
     * Candidate entries that share at least one token prefix with the query.
     *
     * @param normalizedQuery a name already passed through {@link NameNormalizer}
     */
    public List<IndexedEntry> candidates(String normalizedQuery) {
        Snapshot current = snapshot;
        Set<String> keys = blockKeysFor(normalizedQuery);
        if (keys.isEmpty() || current.entries().isEmpty()) {
            return List.of();
        }

        BitSet selected = new BitSet(current.entries().size());
        for (String key : keys) {
            int[] positions = current.blocks().get(key);
            if (positions == null) {
                continue;
            }
            for (int position : positions) {
                selected.set(position);
            }
        }

        List<IndexedEntry> result = new ArrayList<>(selected.cardinality());
        for (int i = selected.nextSetBit(0); i >= 0; i = selected.nextSetBit(i + 1)) {
            result.add(current.entries().get(i));
        }
        return result;
    }

    public int size() {
        return snapshot.entries().size();
    }

    public int blockCount() {
        return snapshot.blocks().size();
    }

    /**
     * Blocking keys for a normalised name: the leading three characters of each token,
     * or the whole token when it is shorter.
     */
    static Set<String> blockKeysFor(String normalizedName) {
        if (normalizedName == null || normalizedName.isEmpty()) {
            return Set.of();
        }
        Set<String> keys = new HashSet<>();
        for (String token : normalizedName.split(" ")) {
            if (token.isEmpty()) {
                continue;
            }
            keys.add(token.length() <= BLOCK_KEY_LENGTH ? token : token.substring(0, BLOCK_KEY_LENGTH));
        }
        return keys;
    }

    /** Immutable pair of the flattened entries and the prefix-to-position map. */
    private record Snapshot(List<IndexedEntry> entries, Map<String, int[]> blocks) {
        static Snapshot empty() {
            return new Snapshot(List.of(), Map.of());
        }
    }
}
