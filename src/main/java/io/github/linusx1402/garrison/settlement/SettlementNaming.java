package io.github.linusx1402.garrison.settlement;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Settlement;
import net.minecraft.server.MinecraftServer;
import org.jetbrains.annotations.Nullable;

/**
 * Keeps a settlement's waystone name up to date: at registration and whenever one of its boards opens. A custom name
 * still wins (it is only shadowed, never overwritten); a waystone that is gone clears the waystone name, so the stored
 * generated name shows again.
 */
public final class SettlementNaming {
    private SettlementNaming() {}

    public static void refresh(MinecraftServer server, Settlement settlement) {
        refresh(GarrisonData.get(server), WaystonesCompat.get(), server, settlement, GarrisonConfig.SETTLEMENT_RADIUS.get());
    }

    /** The testable core: config and compat passed in. */
    public static void refresh(GarrisonData data, WaystonesCompat compat, @Nullable MinecraftServer server, Settlement settlement, int radius) {
        if (!compat.active()) return;
        String found = compat.nameNear(server, settlement.dimension(), settlement.center(), radius).orElse("");
        // A failed lookup turns the compat off and answers nothing: keep what is stored rather than drop a good name.
        if (!compat.active()) return;
        data.setWaystoneName(settlement.id(), found);
    }
}
