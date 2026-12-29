package io.github.linusx1402.garrison.rules;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.land.SettlementLand;
import io.github.linusx1402.garrison.land.SettlementLevel;
import io.github.linusx1402.garrison.model.Settlement;

/**
 * The guard caps (Phase 3 "Caps"). A settlement holds at most {@link #capFor(GarrisonData, Settlement)} members, by its level, owned or not; a player owns at
 * most {@link #personalCap} personal guards (owned, member of nothing). Guards already over a cap stay; nothing new
 * joins until the count is below it ({@link #hasRoom}).
 */
public final class SettlementCaps {
    private SettlementCaps() {}

    /** The member cap of a settlement of {@code level}: the level's guard limit from the config, never negative. */
    public static int capFor(SettlementLevel level) {
        return capFor(level, SettlementLevels.table());
    }

    /** Pure form of {@link #capFor(SettlementLevel)} with the level table passed in (unit tests). */
    public static int capFor(SettlementLevel level, SettlementLevels.LevelTable table) {
        return Math.max(0, SettlementLevels.spec(level, table).maxGuards());
    }

    /** The member cap of {@code settlement}: by the level of its land, Outpost when it has none. */
    public static int capFor(GarrisonData data, Settlement settlement) {
        return capFor(data.land(settlement.id()).map(SettlementLand::level).orElse(SettlementLevel.OUTPOST));
    }

    /** {@code personalGuardCap}: the most personal guards one player may own. */
    public static int personalCap() {
        return Math.max(0, GarrisonConfig.PERSONAL_GUARD_CAP.get());
    }

    /** True while one more guard may join: {@code count < cap}. */
    public static boolean hasRoom(int count, int cap) {
        return count < cap;
    }

    /** True when the count is over the cap (shown in red): {@code count > cap}. At the cap is full, not over. */
    public static boolean over(int count, int cap) {
        return count > cap;
    }
}
