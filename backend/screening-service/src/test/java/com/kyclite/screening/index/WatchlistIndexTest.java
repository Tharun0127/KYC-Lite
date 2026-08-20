package com.kyclite.screening.index;

import static org.assertj.core.api.Assertions.assertThat;

import com.kyclite.screening.WatchlistFixtures;
import com.kyclite.screening.match.NameNormalizer;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class WatchlistIndexTest {

    private final NameNormalizer normalizer = new NameNormalizer();
    private WatchlistIndex index;

    @BeforeEach
    void setUp() {
        index = new WatchlistIndex(normalizer);
    }

    @Test
    void derivesOneBlockingKeyPerTokenPrefix() {
        assertThat(WatchlistIndex.blockKeysFor("ORION MARITIME LOGISTICS"))
                .containsExactlyInAnyOrder("ORI", "MAR", "LOG");
    }

    @Test
    @DisplayName("a token shorter than the key length is indexed whole")
    void indexesShortTokensWhole() {
        assertThat(WatchlistIndex.blockKeysFor("AL FARIS")).containsExactlyInAnyOrder("AL", "FAR");
    }

    @Test
    void producesNoKeysForAnEmptyName() {
        assertThat(WatchlistIndex.blockKeysFor("")).isEmpty();
        assertThat(WatchlistIndex.blockKeysFor(null)).isEqualTo(Set.of());
    }

    @Test
    void returnsNoCandidatesBeforeTheIndexIsBuilt() {
        assertThat(index.candidates("ORION MARITIME")).isEmpty();
        assertThat(index.size()).isZero();
    }

    @Test
    @DisplayName("aliases are indexed, so a candidate is reachable by any of its names")
    void indexesAliasesAlongsideThePrimaryName() {
        index.rebuild(List.of(WatchlistFixtures.entity("1", "Orion Maritime Logistics Limited", "OML Shipping")));

        assertThat(index.candidates(normalizer.normalize("OML Shipping"))).hasSize(1);
        assertThat(index.candidates(normalizer.normalize("Orion Freight"))).hasSize(1);
    }

    @Test
    @DisplayName("blocking excludes rows that share no token prefix with the query")
    void excludesRowsWithNoSharedTokenPrefix() {
        index.rebuild(List.of(
                WatchlistFixtures.entity("1", "Orion Maritime Logistics Limited"),
                WatchlistFixtures.entity("2", "Sunrise Organic Farms Limited")));

        List<IndexedEntry> candidates = index.candidates(normalizer.normalize("Orion Shipping"));

        assertThat(candidates).hasSize(1);
        assertThat(candidates.getFirst().displayNames().getFirst()).isEqualTo("Orion Maritime Logistics Limited");
    }

    @Test
    void reportsTheSameCandidateOnceEvenWhenSeveralTokensMatch() {
        index.rebuild(List.of(WatchlistFixtures.entity("1", "Orion Maritime Logistics Limited")));

        assertThat(index.candidates(normalizer.normalize("Orion Maritime Logistics"))).hasSize(1);
    }

    @Test
    @DisplayName("a rebuild replaces the whole index rather than merging into it")
    void rebuildReplacesPreviousContents() {
        index.rebuild(List.of(WatchlistFixtures.entity("1", "Orion Maritime Logistics Limited")));
        index.rebuild(List.of(WatchlistFixtures.entity("2", "Sunrise Organic Farms Limited")));

        assertThat(index.size()).isEqualTo(1);
        assertThat(index.candidates(normalizer.normalize("Orion Maritime"))).isEmpty();
        assertThat(index.candidates(normalizer.normalize("Sunrise Organic"))).hasSize(1);
    }

    @Test
    void reportsIndexStatistics() {
        index.rebuild(WatchlistFixtures.syntheticList(50));

        assertThat(index.size()).isEqualTo(50);
        assertThat(index.blockCount()).isPositive();
    }
}
