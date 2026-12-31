package io.github.linusx1402.garrison.rules;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.land.SettlementLevel;
import java.util.OptionalDouble;

/**
 * What each settlement level allows: the chunk limit, the guard limit and the reputation needed to upgrade to it. The
 * values are config options ({@code levels} section); the pure forms take a {@link LevelTable} instead (unit tests).
 */
public final class SettlementLevels {
    private SettlementLevels() {}

    /**
     * The limits of one level. {@code reputation} is the global reputation needed to upgrade to the level; an Outpost
     * is not an upgrade target (it comes with founding), so it holds 0.
     */
    public record LevelSpec(int maxChunks, int maxGuards, double reputation) {}

    /** One {@link LevelSpec} per level, in {@link SettlementLevel} order. */
    public record LevelTable(LevelSpec outpost, LevelSpec hamlet, LevelSpec village, LevelSpec town, LevelSpec castle) {
        public LevelSpec spec(SettlementLevel level) {
            return switch (level) {
                case OUTPOST -> outpost;
                case HAMLET -> hamlet;
                case VILLAGE -> village;
                case TOWN -> town;
                case CASTLE -> castle;
            };
        }
    }

    /** The table of the current config values. */
    public static LevelTable table() {
        return new LevelTable(
                new LevelSpec(GarrisonConfig.OUTPOST_MAX_CHUNKS.get(), GarrisonConfig.OUTPOST_MAX_GUARDS.get(), 0.0),
                new LevelSpec(GarrisonConfig.HAMLET_MAX_CHUNKS.get(), GarrisonConfig.HAMLET_MAX_GUARDS.get(), GarrisonConfig.HAMLET_REPUTATION.get()),
                new LevelSpec(GarrisonConfig.VILLAGE_MAX_CHUNKS.get(), GarrisonConfig.VILLAGE_MAX_GUARDS.get(), GarrisonConfig.VILLAGE_REPUTATION.get()),
                new LevelSpec(GarrisonConfig.TOWN_MAX_CHUNKS.get(), GarrisonConfig.TOWN_MAX_GUARDS.get(), GarrisonConfig.TOWN_REPUTATION.get()),
                new LevelSpec(GarrisonConfig.CASTLE_MAX_CHUNKS.get(), GarrisonConfig.CASTLE_MAX_GUARDS.get(), GarrisonConfig.CASTLE_REPUTATION.get()));
    }

    /** The limits of {@code level} from the config. */
    public static LevelSpec spec(SettlementLevel level) {
        return spec(level, table());
    }

    /** Pure form of {@link #spec(SettlementLevel)}. */
    public static LevelSpec spec(SettlementLevel level, LevelTable table) {
        return table.spec(level);
    }

    /**
     * The lowest level whose chunk limit holds {@code chunkCount} and whose guard limit holds {@code members}, in level
     * order; {@link SettlementLevel#CASTLE} when none does. {@code members} 0 looks at the chunks only (newly
     * generated villages).
     */
    public static SettlementLevel fitting(int chunkCount, int members) {
        return fitting(chunkCount, members, table());
    }

    /** Pure form of {@link #fitting(int, int)}. */
    public static SettlementLevel fitting(int chunkCount, int members, LevelTable table) {
        for (SettlementLevel level : SettlementLevel.values()) {
            LevelSpec spec = table.spec(level);
            if (spec.maxChunks() >= chunkCount && spec.maxGuards() >= members) return level;
        }
        return SettlementLevel.CASTLE;
    }

    /** The reputation needed to upgrade from {@code level} to the next one; empty at Castle. */
    public static OptionalDouble nextReputation(SettlementLevel level) {
        return level.next().map(next -> OptionalDouble.of(spec(next).reputation())).orElseGet(OptionalDouble::empty);
    }
}
