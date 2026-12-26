package io.github.linusx1402.garrison.data;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.model.Tombstone;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Forgets old tombstones, old dissolve outcomes and roster entries of guards long unseen when the world starts and once per in-game day. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class TombstoneEvents {
    private TombstoneEvents() {}

    @SubscribeEvent
    static void onStarted(ServerStartedEvent event) {
        prune(event.getServer());
    }

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        ServerLevel overworld = event.getServer().getLevel(Level.OVERWORLD);
        if (overworld != null && overworld.getGameTime() % Tombstone.DAY_TICKS == 0) prune(event.getServer());
    }

    private static void prune(MinecraftServer server) {
        ServerLevel overworld = server.getLevel(Level.OVERWORLD);
        if (overworld == null) return;
        GarrisonData data = GarrisonData.get(server);
        long now = overworld.getGameTime();
        int gone = data.pruneTombstones(now, GarrisonConfig.TOMBSTONE_DAYS.get());
        if (gone > 0) LogUtils.getLogger().debug("Forgot {} old territory tombstones", gone);
        int outcomes = data.pruneDissolveOutcomes(now, GarrisonConfig.TOMBSTONE_DAYS.get());
        if (outcomes > 0) LogUtils.getLogger().debug("Forgot {} old dissolve outcomes", outcomes);
        data.prunePendingUnassigns(now, GarrisonConfig.TOMBSTONE_DAYS.get());
        int forgotten = data.pruneRoster(now, GarrisonConfig.ROSTER_STALE_DAYS.get() * Tombstone.DAY_TICKS,
                guard -> Rosters.loaded(server, guard));
        if (forgotten > 0) LogUtils.getLogger().debug("Forgot {} roster entries of guards not seen for a long time", forgotten);
    }
}
