package io.github.linusx1402.garrison.worldgen;

import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.mixin.worldgen.SinglePoolElementAccessor;
import io.github.linusx1402.garrison.mixin.worldgen.StructureTemplatePoolAccessor;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
 *   <li>re-weight the garrison pool from the barracks, guard tower, armoury and stable weights of the config (0 removes
 *       a type; a style whose pool is left without a building gets no garrison streets; only plains and desert have a
 *       stable);</li>
 *   <li>hand the building count weights and the number of building types left in each style's pool to
 *       {@link GarrisonQuota}.</li>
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

    /** The styles with a village stable; each has its own processor list {@code stable_<style>}. */
    private static final Set<String> STABLE_STYLES = Set.of("plains", "desert");

    /** The styles whose armoury has its own processor list {@code armoury_<style>}. */
    private static final Set<String> ARMOURY_LIST_STYLES = Set.of("plains", "savanna");

    /** The garrison street templates of every style, under {@code village/<style>/streets/}. */
    public static final List<String> STREETS = List.of("garrison_straight_01", "garrison_straight_02");

    private VillagePieces() {}

    /**
     * Processor list a garrison building uses in {@code template_pool/village/<style>/garrison.json}: the one of the vanilla
     * houses of its style, e.g. {@code minecraft:mossify_10_percent} for plains. The desert barracks, the plains barracks, the savanna {@code barracks_1}
     * ({@code barracks_plains}), the plains and savanna armouries
     * ({@code armoury_<style>}), the second plains guard tower ({@code guard_tower_2_plains}) and the stables have their own.
     *
     * @param name the template name below the style, with its variant suffix if it has one: {@code guard_tower_2}. The
     *             legacy {@code guard_tower} and {@code guard_tower_1} of the plains keep the vanilla list, the legacy savanna {@code barracks} keeps {@code minecraft:empty}.
     */
    public static String processorsFor(String style, String name) {
        String type = name.replaceFirst("_[0-9]+$", "");
        if (style.equals("plains") && name.equals("guard_tower_2")) return GarrisonMod.MOD_ID + ":guard_tower_2_plains";
        if (style.equals("desert") && type.equals("barracks")) return GarrisonMod.MOD_ID + ":barracks_desert";
        if (style.equals("plains") && type.equals("barracks")) return GarrisonMod.MOD_ID + ":barracks_plains";
        if (style.equals("savanna") && name.equals("barracks_1")) return GarrisonMod.MOD_ID + ":barracks_savanna";
        if (type.equals("armoury") && ARMOURY_LIST_STYLES.contains(style)) return GarrisonMod.MOD_ID + ":armoury_" + style;
        if (type.equals("stable") && STABLE_STYLES.contains(style)) return GarrisonMod.MOD_ID + ":stable_" + style;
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
                "armoury", GarrisonConfig.WEIGHT_ARMOURY.get(),
                "stable", GarrisonConfig.WEIGHT_STABLE.get());
        int[] countWeights = {
                GarrisonConfig.COUNT_0.get(), GarrisonConfig.COUNT_1.get(), GarrisonConfig.COUNT_2.get(), GarrisonConfig.COUNT_3.get()};
        double promote = GarrisonConfig.GARRISON_STREET_PROMOTE.get();
        // no types until the pools are re-weighted below, so nothing is left over from an earlier server
        GarrisonQuota.configure(countWeights, promote, Map.of());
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
        Map<String, Integer> types = new HashMap<>();

        for (Style style : STYLES) {
            StructureTemplatePool garrison = pools.getValue(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "village/" + style.name() + "/garrison"));
            StructureTemplatePool streets = pools.getValue(Identifier.withDefaultNamespace("village/" + style.name() + "/streets"));
            Holder<StructureProcessorList> processors = processorLists.get(Identifier.parse(style.streetProcessors())).orElse(null);
            if (garrison == null || streets == null || processors == null) {
                LOGGER.warn("Garrison pool, street pool or street processors for {} are missing, no garrison there", style.name());
                continue;
            }
            reweight(garrison, weights);
            int styleTypes = GarrisonQuota.countTypes(((StructureTemplatePoolAccessor) garrison).garrison$rawTemplates().stream()
                    .map(p -> templateId(p.getFirst())).toList());
            if (styleTypes == 0) {
                LOGGER.info("The garrison pool of {} villages has no garrison building left, so they get no garrison streets", style.name());
                continue;
            }
            types.put(style.name(), styleTypes);
            for (String street : STREETS) {
                String location = GarrisonMod.MOD_ID + ":village/" + style.name() + "/streets/" + street;
                StructurePoolElement element = StructurePoolElement.legacy(location, processors)
                        .apply(StructureTemplatePool.Projection.TERRAIN_MATCHING);
                if (add(streets, element, location, streetWeight)) added++;
            }
        }
        GarrisonQuota.configure(countWeights, promote, types);
        LOGGER.info("Added {} garrison streets to the village street pools", added);
    }

    /** Sets the weight of each garrison building in its pool from the config; weight 0 removes it. */
    private static void reweight(StructureTemplatePool pool, Map<String, Integer> weights) {
        StructureTemplatePoolAccessor accessor = (StructureTemplatePoolAccessor) pool;
        List<Pair<StructurePoolElement, Integer>> raw = new ArrayList<>();
        List<Pair<StructurePoolElement, Integer>> old = accessor.garrison$rawTemplates();
        List<Integer> shared = GarrisonQuota.poolWeights(old.stream().map(p -> templateId(p.getFirst())).toList(),
                old.stream().map(Pair::getSecond).toList(), weights);
        for (int i = 0; i < old.size(); i++) {
            if (shared.get(i) > 0) raw.add(Pair.of(old.get(i).getFirst(), shared.get(i)));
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
