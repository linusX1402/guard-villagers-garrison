package io.github.linusx1402.garrison.worldgen;

import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.mixin.worldgen.SinglePoolElementAccessor;
import io.github.linusx1402.garrison.mixin.worldgen.StructureTemplatePoolAccessor;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorList;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import org.slf4j.Logger;

/**
 * Puts the garrison buildings into the five vanilla village styles through garrison streets.
 *
 * <p>The buildings are not in the vanilla house pools: they live in the data pool
 * {@code guardvillagersgarrison:village/<style>/garrison}, and the only jigsaws that target it are the building entrances
 * of the garrison streets ({@code guardvillagersgarrison:village/<style>/streets/garrison_*}). So a garrison building
 * never takes a house slot, and a village gets its garrison on top of its normal houses. How many and which ones one
 * village keeps is decided while it is built, see {@link GarrisonQuota} and {@code JigsawPlacerMixin}.
 *
 * <p>NeoForge cannot append to an existing template pool with data alone, so when a server is about to start we
 * <ul>
 *   <li>add the garrison streets ({@code legacy_single_pool_element}, terrain matching, the processor list vanilla
 *       streets of the style use) to {@code minecraft:village/<style>/streets} with the configured street weight;</li>
 *   <li>re-weight the garrison pool from the barracks, guard tower and armoury weights of the config (0 removes a type;
 *       if all are 0 no garrison streets are added);</li>
 *   <li>hand the building count weights and the number of building types left in the pool to {@link GarrisonQuota}.</li>
 * </ul>
 * Worldgen registries are rebuilt for every server start, so this runs once per pool; the duplicate check only guards
 * against the event firing twice for the same registries. Zombie village pools are left alone: zombie villages get no
 * garrison.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class VillagePieces {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** Village style, the processor list its vanilla houses use and the one its vanilla streets use. */
    private record Style(String name, String houseProcessors, String streetProcessors) {}

    private static final List<Style> STYLES = List.of(
            new Style("plains", "minecraft:mossify_10_percent", "minecraft:street_plains"),
            new Style("desert", "minecraft:empty", "minecraft:empty"),
            new Style("savanna", "minecraft:empty", "minecraft:street_savanna"),
            new Style("taiga", "minecraft:mossify_10_percent", "minecraft:street_snowy_or_taiga"),
            new Style("snowy", "minecraft:empty", "minecraft:street_snowy_or_taiga"));

    /** The garrison street templates of every style, under {@code village/<style>/streets/}. */
    public static final List<String> STREETS = List.of("garrison_straight_01", "garrison_straight_02");

    private VillagePieces() {}

    /**
     * Processor list a garrison building uses in {@code template_pool/village/<style>/garrison.json}: the one of the vanilla
     * houses of its style, e.g. {@code minecraft:mossify_10_percent} for plains. The desert barracks have their own.
     */
    public static String processorsFor(String style, String type) {
        if (style.equals("desert") && type.equals("barracks")) return GarrisonMod.MOD_ID + ":barracks_desert";
        return STYLES.stream().filter(s -> s.name().equals(style)).map(Style::houseProcessors).findFirst().orElse("minecraft:empty");
    }

    /** The template id of a pool element, or null if it is not a single (or legacy) element with an id. */
    public static String templateId(StructurePoolElement element) {
        if (!(element instanceof SinglePoolElement)) return null;
        return ((SinglePoolElementAccessor) element).garrison$template().left().map(Object::toString).orElse(null);
    }

    @SubscribeEvent
    static void onServerAboutToStart(ServerAboutToStartEvent event) {
        Map<String, Integer> weights = Map.of(
                "barracks", GarrisonConfig.WEIGHT_BARRACKS.get(),
                "guard_tower", GarrisonConfig.WEIGHT_GUARD_TOWER.get(),
                "armoury", GarrisonConfig.WEIGHT_ARMOURY.get());
        GarrisonQuota.configure(new int[] {
                GarrisonConfig.COUNT_0.get(), GarrisonConfig.COUNT_1.get(), GarrisonConfig.COUNT_2.get(), GarrisonConfig.COUNT_3.get()},
                GarrisonConfig.GARRISON_STREET_PROMOTE.get(), (int) weights.values().stream().filter(w -> w > 0).count());
        int streetWeight = GarrisonConfig.GARRISON_STREET_WEIGHT.get();
        if (weights.values().stream().allMatch(w -> w <= 0)) {
            LOGGER.warn("All garrison building weights are 0, so villages get no garrison streets or buildings");
            return;
        }
        if (streetWeight <= 0) {
            LOGGER.info("garrisonStreetWeight is 0, so villages get no garrison streets or buildings");
            return;
        }

        RegistryAccess access = event.getServer().registryAccess();
        Registry<StructureTemplatePool> pools = access.lookupOrThrow(Registries.TEMPLATE_POOL);
        Registry<StructureProcessorList> processorLists = access.lookupOrThrow(Registries.PROCESSOR_LIST);
        int added = 0;

        for (Style style : STYLES) {
            StructureTemplatePool garrison = pools.getValue(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "village/" + style.name() + "/garrison"));
            StructureTemplatePool streets = pools.getValue(Identifier.withDefaultNamespace("village/" + style.name() + "/streets"));
            Holder<StructureProcessorList> processors = processorLists.get(Identifier.parse(style.streetProcessors())).orElse(null);
            if (garrison == null || streets == null || processors == null) {
                LOGGER.warn("Garrison pool, street pool or street processors for {} are missing, no garrison there", style.name());
                continue;
            }
            reweight(garrison, weights);
            for (String street : STREETS) {
                String location = GarrisonMod.MOD_ID + ":village/" + style.name() + "/streets/" + street;
                StructurePoolElement element = StructurePoolElement.legacy(location, processors)
                        .apply(StructureTemplatePool.Projection.TERRAIN_MATCHING);
                if (add(streets, element, location, streetWeight)) added++;
            }
        }
        LOGGER.info("Added {} garrison streets to the village street pools", added);
    }

    /** Sets the weight of each garrison building in its pool from the config; weight 0 removes it. */
    private static void reweight(StructureTemplatePool pool, Map<String, Integer> weights) {
        StructureTemplatePoolAccessor accessor = (StructureTemplatePoolAccessor) pool;
        List<Pair<StructurePoolElement, Integer>> raw = new ArrayList<>();
        for (Pair<StructurePoolElement, Integer> entry : accessor.garrison$rawTemplates()) {
            GarrisonQuota.Classified c = GarrisonQuota.classify(templateId(entry.getFirst()));
            int weight = c.kind() == GarrisonQuota.Kind.BUILDING ? weights.getOrDefault(c.type(), entry.getSecond()) : entry.getSecond();
            if (weight > 0) raw.add(Pair.of(entry.getFirst(), weight));
        }
        accessor.garrison$setRawTemplates(raw);
        accessor.garrison$templates().clear();
        for (Pair<StructurePoolElement, Integer> entry : raw) {
            for (int i = 0; i < entry.getSecond(); i++) accessor.garrison$templates().add(entry.getFirst());
        }
    }

    private static boolean add(StructureTemplatePool pool, StructurePoolElement element, String location, int weight) {
        StructureTemplatePoolAccessor accessor = (StructureTemplatePoolAccessor) pool;
        List<Pair<StructurePoolElement, Integer>> raw = accessor.garrison$rawTemplates();
        if (raw.stream().anyMatch(p -> location.equals(templateId(p.getFirst())))) return false;

        List<Pair<StructurePoolElement, Integer>> copy = new ArrayList<>(raw);
        copy.add(Pair.of(element, weight));
        accessor.garrison$setRawTemplates(copy);
        for (int i = 0; i < weight; i++) accessor.garrison$templates().add(element);
        return true;
    }
}
