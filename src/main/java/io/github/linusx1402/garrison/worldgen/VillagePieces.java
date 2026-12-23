package io.github.linusx1402.garrison.worldgen;

import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.mixin.worldgen.StructureTemplatePoolAccessor;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntSupplier;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorList;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import org.slf4j.Logger;

/**
 * Adds the garrison buildings to the house pools of the five vanilla village styles.
 *
 * <p>NeoForge cannot append to an existing template pool with data alone, so when a server is about to start we add
 * {@code legacy_single_pool_element}s (the element type and processor lists vanilla houses of the same style use) to
 * the already loaded pools. Worldgen registries are rebuilt for every server start, so this runs once per pool; the
 * duplicate check only guards against the event firing twice for the same registries. Zombie village pools are left
 * alone.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class VillagePieces {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** Village style and the processor list its vanilla houses use. */
    private record Style(String name, String processors) {}

    private static final List<Style> STYLES = List.of(
            new Style("plains", "minecraft:mossify_10_percent"),
            new Style("desert", "minecraft:empty"),
            new Style("savanna", "minecraft:empty"),
            new Style("taiga", "minecraft:mossify_10_percent"),
            new Style("snowy", "minecraft:empty"));

    private record Building(String name, IntSupplier weight) {}

    private static final List<Building> BUILDINGS = List.of(
            new Building("barracks", GarrisonConfig.WEIGHT_BARRACKS::get),
            new Building("guard_tower", GarrisonConfig.WEIGHT_GUARD_TOWER::get),
            new Building("armoury", GarrisonConfig.WEIGHT_ARMOURY::get));

    private VillagePieces() {}

    /** Processor list the vanilla houses of a village style use, e.g. {@code minecraft:mossify_10_percent} for plains. */
    public static String processorsFor(String style) {
        return STYLES.stream().filter(s -> s.name().equals(style)).map(Style::processors).findFirst().orElse("minecraft:empty");
    }

    @SubscribeEvent
    static void onServerAboutToStart(ServerAboutToStartEvent event) {
        RegistryAccess access = event.getServer().registryAccess();
        Registry<StructureTemplatePool> pools = access.lookupOrThrow(Registries.TEMPLATE_POOL);
        Registry<StructureProcessorList> processorLists = access.lookupOrThrow(Registries.PROCESSOR_LIST);
        int added = 0;

        for (Style style : STYLES) {
            StructureTemplatePool pool = pools.getValue(Identifier.withDefaultNamespace("village/" + style.name() + "/houses"));
            Holder<StructureProcessorList> processors = processorLists.get(Identifier.parse(style.processors())).orElse(null);
            if (pool == null || processors == null) {
                LOGGER.warn("Village house pool or processor list for {} is missing, no garrison buildings there", style.name());
                continue;
            }
            for (Building building : BUILDINGS) {
                int weight = building.weight().getAsInt();
                if (weight <= 0) continue;
                String location = GarrisonMod.MOD_ID + ":village/" + style.name() + "/" + building.name();
                StructurePoolElement element = StructurePoolElement.legacy(location, processors).apply(StructureTemplatePool.Projection.RIGID);
                if (add(pool, element, location, weight)) added++;
            }
        }
        LOGGER.info("Added {} garrison buildings to the village house pools", added);
    }

    private static boolean add(StructureTemplatePool pool, StructurePoolElement element, String location, int weight) {
        StructureTemplatePoolAccessor accessor = (StructureTemplatePoolAccessor) pool;
        List<Pair<StructurePoolElement, Integer>> raw = accessor.garrison$rawTemplates();
        if (raw.stream().anyMatch(p -> p.getFirst().toString().contains(location))) return false;

        List<Pair<StructurePoolElement, Integer>> copy = new ArrayList<>(raw);
        copy.add(Pair.of(element, weight));
        accessor.garrison$setRawTemplates(copy);
        for (int i = 0; i < weight; i++) accessor.garrison$templates().add(element);
        return true;
    }
}
