package io.github.linusx1402.garrison.data;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.Tombstone;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Forgets old tombstones when the world starts and once per in-game day. */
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
        int gone = GarrisonData.get(server).pruneTombstones(overworld.getGameTime(), GarrisonConfig.TOMBSTONE_DAYS.get());
        if (gone > 0) LogUtils.getLogger().debug("Forgot {} old territory tombstones", gone);
    }
}
