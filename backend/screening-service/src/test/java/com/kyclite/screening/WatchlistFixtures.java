package com.kyclite.screening;

import com.kyclite.common.enums.ListSource;
import com.kyclite.common.enums.SubjectType;
import com.kyclite.screening.domain.WatchlistEntry;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Builders shared by the screening tests, so no test has to remember every column. */
public final class WatchlistFixtures {

    private WatchlistFixtures() {
    }

    public static WatchlistEntry entity(String sourceUid, String primaryName, String... aliases) {
        return entry(ListSource.OFAC_SDN, SubjectType.ENTITY, sourceUid, primaryName, aliases);
    }

    public static WatchlistEntry individual(String sourceUid, String primaryName, String... aliases) {
        return entry(ListSource.OFAC_SDN, SubjectType.INDIVIDUAL, sourceUid, primaryName, aliases);
    }

    public static WatchlistEntry entry(ListSource source,
                                       SubjectType subjectType,
                                       String sourceUid,
                                       String primaryName,
                                       String... aliases) {
        return WatchlistEntry.builder()
                .id(UUID.randomUUID())
                .sourceList(source)
                .sourceUid(sourceUid)
                .primaryName(primaryName)
                .subjectType(subjectType)
                .aliases(new ArrayList<>(List.of(aliases)))
                .countries(new ArrayList<>(List.of("RU")))
                .programs(new ArrayList<>(List.of("RUSSIA-EO14024")))
                .remarks("Synthetic fixture entry")
                .loadedAt(Instant.now())
                .build();
    }

    /**
     * A watchlist of {@code size} distinct names, none of which resembles another, so a
     * scan-everything implementation cannot pass the performance test by accident.
     */
    public static List<WatchlistEntry> syntheticList(int size) {
        String[] prefixes = {"Alpha", "Bravo", "Cedar", "Delta", "Ember", "Fjord", "Grove", "Helix",
                "Ivory", "Jasper", "Kraken", "Lumen", "Mistral", "Nimbus", "Onyx", "Pyxis",
                "Quartz", "Rhodium", "Selene", "Talos", "Umbra", "Vesper", "Wraith", "Xenon",
                "Yarrow", "Zephyr"};
        String[] middles = {"Maritime", "Petrochemical", "Trading", "Shipping", "Metals", "Aviation",
                "Holdings", "Industries", "Logistics", "Energy"};

        List<WatchlistEntry> entries = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            String name = "%s %s %04d Limited".formatted(
                    prefixes[i % prefixes.length], middles[(i / prefixes.length) % middles.length], i);
            entries.add(entity("SYN-" + i, name, name.replace(" Limited", " Ltd")));
        }
        return entries;
    }
}
