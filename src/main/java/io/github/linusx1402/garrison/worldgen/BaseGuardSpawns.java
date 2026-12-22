package io.github.linusx1402.garrison.worldgen;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonMod;
import java.util.List;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import org.slf4j.Logger;
import tallestegg.guardvillagers.configuration.GuardConfig;

/**
 * Switches off the base mod's own initial village guards; {@link GuardSpawns} spawns them instead.
 *
 * <p>The base mod spawns guards from a mixin into {@link SinglePoolElement#place} for every piece listed in its common
 * config "Structure pieces that spawn guards" (default {@code minecraft:village/common/iron_golem}), at the piece's
 * corner, and a flag on the shared element lets each listed element do that only once per server run. We remove the
 * vanilla village entries ({@code minecraft:village/...}) from that list in memory; entries for other structures
 * (datapacks, other mods) stay and keep working.
 *
 * <p>Why the config value and not a mixin: the base mod's code is a mixin handler merged into vanilla's class under a
 * generated name, which our mixins cannot target reliably. The config value is public API of the base mod. The change
 * is not written to the base mod's file; it is applied again before every server start and whenever the base mod's
 * config is reloaded. Only an explicit save of that config (for example from a config screen) would write it.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class BaseGuardSpawns {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String BASE_MOD = "guardvillagers";
    private static final String VILLAGE_PREFIX = "minecraft:village/";

    private BaseGuardSpawns() {}

    /** Called from the mod constructor: re-apply after every load or reload of the base mod's configs. */
    public static void listenToBaseConfig() {
        ModList.get().getModContainerById(BASE_MOD).ifPresent(container -> {
            IEventBus bus = container.getEventBus();
            if (bus == null) return;
            bus.addListener(ModConfigEvent.Loading.class, e -> strip());
            bus.addListener(ModConfigEvent.Reloading.class, e -> strip());
        });
    }

    @SubscribeEvent
    static void onServerAboutToStart(ServerAboutToStartEvent event) {
        strip();
    }

    static synchronized void strip() {
        try {
            var value = GuardConfig.COMMON.structuresThatSpawnGuards;
            List<? extends String> current = value.get();
            List<String> kept = current.stream().filter(s -> !s.startsWith(VILLAGE_PREFIX)).map(String::valueOf).toList();
            if (kept.size() == current.size()) return;
            value.set(kept);
            LOGGER.info("Village guards are spawned by Guard Villagers: Garrison; removed {} from the base mod's guard spawn pieces",
                    current.stream().filter(s -> s.startsWith(VILLAGE_PREFIX)).toList());
        } catch (IllegalStateException | NullPointerException e) {
            // base config not loaded yet; the next load event or server start applies it
            LOGGER.debug("Base mod config not ready", e);
        }
    }
}
