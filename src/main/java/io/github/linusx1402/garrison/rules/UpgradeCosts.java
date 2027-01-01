package io.github.linusx1402.garrison.rules;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.land.SettlementLevel;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddServerReloadListenersEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The upgrade costs from the data pack ({@code data/<ns>/upgrade_costs/<level>.json}, hamlet to castle), reloaded with the
 * server resources. A level without a valid file has no cost: the upgrade to it is refused, never free.
 */
public final class UpgradeCosts extends SimpleJsonResourceReloadListener<UpgradeCost> {
    private static final Logger LOGGER = LoggerFactory.getLogger(UpgradeCosts.class);
    static final String DIR = "upgrade_costs";
    private static volatile Map<SettlementLevel, UpgradeCost> costs = Map.of();

    private UpgradeCosts() {
        super(UpgradeCost.CODEC, FileToIdConverter.json(DIR));
    }

    @EventBusSubscriber(modid = GarrisonMod.MOD_ID)
    static final class Hook {
        @SubscribeEvent
        static void onAddListeners(AddServerReloadListenersEvent event) {
            event.addListener(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, DIR), new UpgradeCosts());
        }
    }

    @Override
    protected void apply(Map<Identifier, UpgradeCost> loaded, ResourceManager manager, ProfilerFiller profiler) {
        costs = pick(loaded);
        for (SettlementLevel level : SettlementLevel.values()) {
            if (level != SettlementLevel.OUTPOST && !costs.containsKey(level)) {
                LOGGER.error("No valid upgrade cost for {}: upgrading to it is refused", level.key());
            }
        }
    }

    /** The costs of the files named after a level (namespace of this mod); everything else is ignored. */
    static Map<SettlementLevel, UpgradeCost> pick(Map<Identifier, UpgradeCost> loaded) {
        Map<SettlementLevel, UpgradeCost> out = new EnumMap<>(SettlementLevel.class);
        for (SettlementLevel level : SettlementLevel.values()) {
            if (level == SettlementLevel.OUTPOST) continue;
            UpgradeCost cost = loaded.get(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, level.key()));
            if (cost != null) out.put(level, cost);
        }
        return Map.copyOf(out);
    }

    /** The cost of buying {@code target}; empty when there is no valid file for it (the upgrade is then refused). */
    public static Optional<UpgradeCost> costFor(SettlementLevel target) {
        return Optional.ofNullable(costs.get(target));
    }
}
