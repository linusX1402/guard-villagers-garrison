package io.github.linusx1402.garrison.settlement;

import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.rules.SettlementCaps;
import java.util.UUID;

/** Server side of {@link SettlementCaps}: counts come from the saved roster (loaded or not; pending guards do not count). */
public final class Caps {
    private Caps() {}

    /** Members of the settlement on the roster. */
    public static int members(GarrisonData data, Settlement settlement) {
        return data.members(settlement.id()).size();
    }

    /** Personal guards of the player on the roster (owned, member of nothing). */
    public static int personal(GarrisonData data, UUID player) {
        return data.personalGuards(player).size();
    }

    /** True while one more guard may join the settlement. */
    public static boolean settlementRoom(GarrisonData data, Settlement settlement) {
        return SettlementCaps.hasRoom(members(data, settlement), SettlementCaps.capFor(data, settlement));
    }

    /** True while the player may get one more personal guard. */
    public static boolean personalRoom(GarrisonData data, UUID player) {
        return SettlementCaps.hasRoom(personal(data, player), SettlementCaps.personalCap());
    }
}
