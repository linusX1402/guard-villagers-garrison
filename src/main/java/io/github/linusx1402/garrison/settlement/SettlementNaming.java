package io.github.linusx1402.garrison.settlement;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Settlement;
import java.util.Optional;
import net.minecraft.server.MinecraftServer;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/**
 * The waystone takes the name of the settlement it stands in (the rules are in {@link WaystoneNaming}). A waystone
 * generated with the world, for example in a village, gets its first name when a player first activates it
 * ({@link #listenForWaystoneNames}); a waystone a player places has no name until the player types one, and keeps it.
 * {@link #refresh} renames waystones that still carry a name we gave or one Waystones generated, at registration,
 * when a board opens and after a settlement rename. A name a player typed on a waystone is never overwritten.
 */
public final class SettlementNaming {
    private static final Logger LOG = LogUtils.getLogger();

    private SettlementNaming() {}

    public static void refresh(MinecraftServer server, Settlement settlement) {
        refresh(GarrisonData.get(server), WaystonesCompat.get(), server, settlement, GarrisonConfig.SETTLEMENT_RADIUS.get());
    }

    /** The testable core: config and compat passed in. */
    public static void refresh(GarrisonData data, WaystonesCompat compat, @Nullable MinecraftServer server, Settlement settlement, int radius) {
        if (!compat.active()) return;
        compat.nameWaystones(server, data, settlement, radius, data.name(settlement.id()));
    }

    /** Called once at startup: names new waystones after the settlement they stand in. Does nothing without Waystones. */
    public static void listenForWaystoneNames() {
        WaystonesCompat compat = WaystonesCompat.get();
        compat.listenForFirstNames((server, waystone) -> {
            GarrisonData data = GarrisonData.get(server);
            int radius = GarrisonConfig.SETTLEMENT_RADIUS.get();
            Optional<Settlement> in = data.settlementAt(waystone.dimension(), waystone.pos(), radius);
            if (in.isEmpty()) return Optional.empty();
            Settlement settlement = in.get();
            Optional<String> name = compat.firstName(server, data, settlement, data.name(settlement.id()), waystone, radius);
            name.ifPresent(n -> {
                String given = WaystonesCompat.clean(n);
                data.setGivenWaystoneName(waystone.id(), given);
                LOG.debug("Waystone at {} named after its settlement: {}", waystone.pos(), given);
            });
            return name;
        });
    }
}
