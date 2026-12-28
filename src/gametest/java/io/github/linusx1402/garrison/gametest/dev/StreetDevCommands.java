package io.github.linusx1402.garrison.gametest.dev;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.worldgen.ArmouryVillagers;
import io.github.linusx1402.garrison.worldgen.GarrisonQuota;
import io.github.linusx1402.garrison.worldgen.GuardSpawns;
import io.github.linusx1402.garrison.worldgen.VillagePieces;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.slf4j.Logger;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Dev only (gametest source set, not in the jar): the in-game check of how many garrison buildings villages get.
 * Registers under the {@code garrisondev} literal of {@link DevCommands} (Brigadier merges the two).
 * <ul>
 *   <li>{@code /garrisondev streets <perStyle> startsOnly}: walks the village placement grid outwards from 0,0, reads
 *       every village start at {@code STRUCTURE_STARTS} only (no terrain) until every style has {@code perStyle}
 *       villages, and logs per village and in total how many garrison buildings and streets the villages got, plus any
 *       rule breach (a type twice, a garrison street without exactly one building, a building outside a garrison
 *       street, garrison pieces in a zombie village).</li>
 *   <li>{@code /garrisondev streets <perStyle>}: full mode on the villages the last starts-only run found (preferring
 *       those with garrison buildings): generates them and counts the guards per garrison building and the tagged
 *       villagers per armoury. Leaves camera spots for the driver in {@link #shots}.</li>
 *   <li>{@code /garrisondev streets regen <c0> <c1> <c2> <c3>}: rebuilds the starts of the last starts-only run with
 *       other count weights (for tuning without a restart) and logs the distribution.</li>
 * </ul>
 * Every command bumps {@link #finished} when it is done.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class StreetDevCommands {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String P = "[streets] ";
    static final List<String> STYLES = List.of("plains", "desert", "savanna", "taiga", "snowy");
    private static final int MAX_CELLS = 12000;

    public static volatile int finished;
    /** Camera spots (tp arguments) of the last full run, by screenshot name. */
    public static final Map<String, String> shots = new LinkedHashMap<>();

    /** A village start found by the last starts-only run. */
    private record Found(String style, Holder<Structure> structure, ChunkPos chunk, Tally tally) {}

    private static final List<Found> found = new ArrayList<>();

    private StreetDevCommands() {}

    @SubscribeEvent
    static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("garrisondev")
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .then(Commands.literal("streets")
                        .then(Commands.literal("regen")
                                .then(Commands.argument("c0", IntegerArgument.integer(0, 1000))
                                        .then(Commands.argument("c1", IntegerArgument.integer(0, 1000))
                                                .then(Commands.argument("c2", IntegerArgument.integer(0, 1000))
                                                        .then(Commands.argument("c3", IntegerArgument.integer(0, 1000))
                                                                .executes(c -> done(regen(c.getSource(), new int[] {
                                                                        IntegerArgument.getInteger(c, "c0"), IntegerArgument.getInteger(c, "c1"),
                                                                        IntegerArgument.getInteger(c, "c2"), IntegerArgument.getInteger(c, "c3")}))))))))
                        .then(Commands.argument("perStyle", IntegerArgument.integer(1, 500))
                                .executes(c -> done(full(c.getSource(), IntegerArgument.getInteger(c, "perStyle"))))
                                .then(Commands.literal("startsOnly")
                                        .executes(c -> done(startsOnly(c.getSource(), IntegerArgument.getInteger(c, "perStyle"))))))));
    }

    /**
     * Dev (client check mnt2): the box of a plains village found by the last starts-only run, with chunks around it
     * generated. {@code stable}: the first plains village with exactly one stable, its box is the stable; else the first
     * plains village without one, its box is the centre piece.
     */
    public static java.util.Optional<BoundingBox> plainsSpot(ServerLevel level, boolean stable) {
        return plainsSpot(level, stable, 0);
    }

    /** As above; {@code skip}: villages without a stable to pass over first. */
    public static java.util.Optional<BoundingBox> plainsSpot(ServerLevel level, boolean stable, int skip) {
        for (Found f : found) {
            if (!f.style().equals("plains") || f.tally().zombie()) continue;
            if (stable ? f.tally().stables() != 1 : f.tally().stables() != 0) continue;
            StructureStart start = level.getChunk(f.chunk().x(), f.chunk().z(), ChunkStatus.STRUCTURE_STARTS).getStartForStructure(f.structure().value());
            if (start == null || start.getPieces().isEmpty()) continue;
            BoundingBox centre = start.getPieces().get(0).getBoundingBox();
            generate(level, centre.inflatedBy(48));
            for (PoolElementStructurePiece p : f.tally().buildings()) generate(level, p.getBoundingBox().inflatedBy(4));
            if (!stable) {
                if (skip-- > 0) continue;
                return java.util.Optional.of(centre);
            }
            for (PoolElementStructurePiece p : f.tally().buildings()) if (shortId(p).endsWith("stable")) return java.util.Optional.of(p.getBoundingBox());
        }
        return java.util.Optional.empty();
    }

    private static int done(int result) {
        finished++;
        return result;
    }

    // ------------------------------------------------------------------ what one village holds

    /** The garrison pieces of one village start and the rule breaches among them. */
    record Tally(int pieces, boolean zombie, String centre, Map<String, Integer> types, List<PoolElementStructurePiece> buildings,
            List<PoolElementStructurePiece> streets, int streetsWrong, int emptyStreets, int buildingsOutside) {
        int stables() {
            return types.getOrDefault("stable", 0);
        }

        int buildingCount() {
            return buildings.size();
        }

        boolean duplicate() {
            return types.values().stream().anyMatch(n -> n > 1);
        }

        boolean garrison() {
            return !buildings.isEmpty() || !streets.isEmpty();
        }
    }

    static Tally tally(StructureStart start) {
        Map<String, Integer> types = new HashMap<>();
        List<PoolElementStructurePiece> buildings = new ArrayList<>();
        List<PoolElementStructurePiece> streets = new ArrayList<>();
        String centre = "?";
        for (StructurePiece piece : start.getPieces()) {
            if (!(piece instanceof PoolElementStructurePiece pooled)) continue;
            String id = VillagePieces.templateId(pooled.getElement());
            if ("?".equals(centre)) centre = id == null ? pooled.getElement().toString() : id;
            GarrisonQuota.Classified c = GarrisonQuota.classify(id);
            if (c.kind() == GarrisonQuota.Kind.BUILDING) {
                types.merge(c.type(), 1, Integer::sum);
                buildings.add(pooled);
            } else if (c.kind() == GarrisonQuota.Kind.STREET) {
                streets.add(pooled);
            }
        }
        int streetsWrong = 0, emptyStreets = 0;
        for (PoolElementStructurePiece street : streets) {
            int inside = 0;
            for (PoolElementStructurePiece b : buildings) if (insideXZ(b.getBoundingBox(), street.getBoundingBox())) inside++;
            if (inside != 1) streetsWrong++;
            if (inside == 0) emptyStreets++;
        }
        int outside = 0;
        for (PoolElementStructurePiece b : buildings) {
            boolean in = false;
            for (PoolElementStructurePiece street : streets) in |= insideXZ(b.getBoundingBox(), street.getBoundingBox());
            if (!in) outside++;
        }
        return new Tally(start.getPieces().size(), centre.contains("zombie"), centre, types, buildings, streets, streetsWrong, emptyStreets, outside);
    }

    private static boolean insideXZ(BoundingBox inner, BoundingBox outer) {
        return inner.minX() >= outer.minX() && inner.maxX() <= outer.maxX() && inner.minZ() >= outer.minZ() && inner.maxZ() <= outer.maxZ();
    }

    static String shortId(PoolElementStructurePiece piece) {
        String id = VillagePieces.templateId(piece.getElement());
        return id == null ? "?" : id.replaceAll(".*village/", "");
    }

    /** Distribution of garrison buildings per village, per style and overall. */
    private static final class Summary {
        final Map<String, int[]> byStyle = new LinkedHashMap<>();
        final int[] overall = new int[4];
        int villages, duplicates, streetsWrong, buildingsOutside, zombieVillages, zombieWithGarrison, streets;
        int stableVillages, twoStables, emptyStreets;
        long piecesWith, piecesWithout;
        int with, without;

        Summary() {
            for (String s : STYLES) byStyle.put(s, new int[4]);
        }

        void add(String style, Tally t) {
            villages++;
            int n = Math.min(3, t.buildingCount());
            overall[n]++;
            byStyle.get(style)[n]++;
            if (t.duplicate()) duplicates++;
            streetsWrong += t.streetsWrong();
            emptyStreets += t.emptyStreets();
            if (t.stables() > 0) stableVillages++;
            if (t.stables() > 1) twoStables++;
            buildingsOutside += t.buildingsOutside();
            streets += t.streets().size();
            if (t.zombie()) {
                zombieVillages++;
                if (t.garrison()) zombieWithGarrison++;
            }
            if (t.buildingCount() > 0) {
                with++;
                piecesWith += t.pieces();
            } else {
                without++;
                piecesWithout += t.pieces();
            }
        }

        void log(String label) {
            LOG.info(P + "{}: {} villages", label, villages);
            LOG.info(P + "{}: overall {}", label, row(overall));
            for (var e : byStyle.entrySet()) LOG.info(P + "{}:   {} {}", label, e.getKey(), row(e.getValue()));
            LOG.info(P + "{}: duplicate type {}, garrison streets without exactly one building {}, buildings outside a garrison street {}",
                    label, duplicates, streetsWrong, buildingsOutside);
            LOG.info(P + "{}: villages with a stable {}, with two or more stables {}, garrison streets without a building {}{}", label,
                    stableVillages, twoStables, emptyStreets, twoStables > 0 || emptyStreets > 0 ? " PROBLEM" : "");
            LOG.info(P + "{}: zombie villages {} ({} with garrison pieces); garrison streets {} (avg {} per village)", label, zombieVillages,
                    zombieWithGarrison, streets, fmt(villages == 0 ? 0 : streets / (double) villages));
            LOG.info(P + "{}: avg pieces per village: with garrison {} ({} villages), without {} ({} villages)", label,
                    fmt(with == 0 ? 0 : piecesWith / (double) with), with, fmt(without == 0 ? 0 : piecesWithout / (double) without), without);
        }

        static String row(int[] c) {
            int total = c[0] + c[1] + c[2] + c[3];
            StringBuilder sb = new StringBuilder("0/1/2/3 = ").append(c[0]).append('/').append(c[1]).append('/').append(c[2]).append('/').append(c[3]);
            if (total > 0) {
                sb.append(" (");
                for (int i = 0; i < 4; i++) sb.append(i == 0 ? "" : "/").append(Math.round(100.0 * c[i] / total));
                sb.append("%, >=1: ").append(Math.round(100.0 * (total - c[0]) / total)).append("%)");
            }
            return sb.toString();
        }
    }

    private static String fmt(double d) {
        return String.format(Locale.ROOT, "%.2f", d);
    }

    private static List<Holder<Structure>> villageStructures(RegistryAccess access) {
        var structures = access.lookupOrThrow(Registries.STRUCTURE);
        List<Holder<Structure>> out = new ArrayList<>();
        for (String style : STYLES) {
            out.add(structures.getOrThrow(ResourceKey.create(Registries.STRUCTURE, Identifier.withDefaultNamespace("village_" + style))));
        }
        return out;
    }

    // ------------------------------------------------------------------ starts only

    static int startsOnly(CommandSourceStack source, int perStyle) {
        ServerLevel level = source.getLevel();
        List<Holder<Structure>> villages = villageStructures(level.registryAccess());
        RandomSpreadStructurePlacement placement = null;
        for (StructurePlacement p : level.getChunkSource().getGeneratorState().getPlacementsForStructure(villages.get(0))) {
            if (p instanceof RandomSpreadStructurePlacement r) placement = r;
        }
        if (placement == null) {
            LOG.error(P + "no random spread placement for villages");
            return 0;
        }
        long seed = level.getChunkSource().getGeneratorState().getLevelSeed();
        int spacing = placement.spacing();
        found.clear();
        Summary summary = new Summary();
        Map<String, Integer> perStyleCount = new HashMap<>();
        int cells = 0;
        long t0 = System.currentTimeMillis();
        // square rings of placement cells around 0,0
        outer:
        for (int ring = 0; ; ring++) {
            for (int gx = -ring; gx <= ring; gx++) {
                for (int gz = -ring; gz <= ring; gz++) {
                    if (Math.max(Math.abs(gx), Math.abs(gz)) != ring) continue;
                    if (++cells > MAX_CELLS) break outer;
                    ChunkPos chunk = placement.getPotentialStructureChunk(seed, gx * spacing, gz * spacing);
                    var access = level.getChunk(chunk.x(), chunk.z(), ChunkStatus.STRUCTURE_STARTS);
                    for (int s = 0; s < villages.size(); s++) {
                        StructureStart start = access.getStartForStructure(villages.get(s).value());
                        if (start == null || start.getPieces().isEmpty()) continue;
                        String style = STYLES.get(s);
                        Tally t = tally(start);
                        summary.add(style, t);
                        found.add(new Found(style, villages.get(s), chunk, t));
                        perStyleCount.merge(style, 1, Integer::sum);
                        logVillage(style, chunk, t);
                        if (t.streetsWrong() > 0) streetDiag(level, start, t);
                    }
                    boolean enough = true;
                    for (String style : STYLES) enough &= perStyleCount.getOrDefault(style, 0) >= perStyle;
                    if (enough) break outer;
                }
            }
        }
        LOG.info(P + "startsOnly: {} placement cells in {} s, per style {}", Math.min(cells, MAX_CELLS),
                (System.currentTimeMillis() - t0) / 1000, perStyleCount);
        LOG.info(P + "garrison streets refused for terrain or room so far: {}", GarrisonQuota.streetsRefused());
        LOG.info(P + "config: count weights {}, promote {}, building types {}", java.util.Arrays.toString(GarrisonQuota.countWeights()),
                GarrisonQuota.promoteChance(), GarrisonQuota.typesByStyle());
        summary.log("startsOnly");
        int v = summary.villages;
        int[] o = summary.overall;
        source.sendSuccess(() -> Component.literal("streets startsOnly: " + v + " villages, " + Summary.row(o)), false);
        return v;
    }

    private static void logVillage(String style, ChunkPos chunk, Tally t) {
        List<String> b = t.buildings().stream().map(StreetDevCommands::shortId).toList();
        if (t.stables() > 1 || t.emptyStreets() > 0)
            LOG.warn(P + "PROBLEM village {} chunk {},{}: {} stables, {} garrison streets without a building", style, chunk.x(), chunk.z(),
                    t.stables(), t.emptyStreets());
        LOG.info(P + "village {} chunk {},{} ({}{}): {} pieces, buildings {} {}, garrison streets {}{}{}", style, chunk.x(), chunk.z(),
                t.centre().replaceAll(".*village/", ""), t.zombie() ? ", ZOMBIE" : "", t.pieces(), t.buildingCount(), b, t.streets().size(),
                t.duplicate() ? " DUPLICATE" : "", t.streetsWrong() > 0 || t.buildingsOutside() > 0
                        ? " STREET-RULE (" + t.streetsWrong() + " streets wrong, " + t.buildingsOutside() + " outside)" : "");
    }

    /** For garrison streets without exactly one building: the street box height range against the terrain under it. */
    private static void streetDiag(ServerLevel level, StructureStart start, Tally t) {
        var generator = level.getChunkSource().getGenerator();
        var randomState = level.getChunkSource().randomState();
        for (PoolElementStructurePiece street : t.streets()) {
            BoundingBox sb = street.getBoundingBox();
            int inside = 0;
            for (PoolElementStructurePiece b : t.buildings()) if (insideXZ(b.getBoundingBox(), sb)) inside++;
            if (inside == 1) continue;
            int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
            for (int x = sb.minX(); x <= sb.maxX(); x += 3)
                for (int z = sb.minZ(); z <= sb.maxZ(); z += 3) {
                    int h = generator.getFirstFreeHeight(x, z, net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE_WG, level, randomState);
                    lo = Math.min(lo, h);
                    hi = Math.max(hi, h);
                }
            List<String> others = new ArrayList<>();
            for (StructurePiece piece : start.getPieces()) {
                if (piece != street && piece instanceof PoolElementStructurePiece pe && t.buildings().stream().noneMatch(b -> b == pe)
                        && insideXZ(piece.getBoundingBox(), sb)) others.add(shortId(pe));
            }
            LOG.info(P + "  street {} box y {}..{} holds {} buildings, other pieces in its lot {}; terrain under it {}..{} (relative to box min {}..{})",
                    shortId(street), sb.minY(), sb.maxY(), inside, others, lo, hi, lo - sb.minY(), hi - sb.minY());
        }
    }

    // ------------------------------------------------------------------ regen with other count weights

    static int regen(CommandSourceStack source, int[] weights) {
        ServerLevel level = source.getLevel();
        if (found.isEmpty()) {
            LOG.error(P + "regen: run startsOnly first");
            return 0;
        }
        RegistryAccess access = level.registryAccess();
        ChunkGenerator generator = level.getChunkSource().getGenerator();
        RandomState randomState = level.getChunkSource().randomState();
        var sampler = randomState.createClimateSampler(SamplerContext.builder().build());
        int[] before = GarrisonQuota.countWeights();
        double promote = GarrisonQuota.promoteChance();
        var types = GarrisonQuota.typesByStyle();
        Summary summary = new Summary();
        try {
            GarrisonQuota.configure(weights, promote, types);
            for (Found f : found) {
                StructureStart start = f.structure().value().generate(f.structure(), level.dimension(), access, generator,
                        generator.getBiomeSource(), sampler, randomState, level.getStructureTemplateManager(), level.getSeed(),
                        f.chunk(), level, biome -> true);
                if (start == null || start.getPieces().isEmpty()) continue;
                summary.add(f.style(), tally(start));
            }
        } finally {
            GarrisonQuota.configure(before, promote, types);
        }
        String label = "regen " + java.util.Arrays.toString(weights);
        summary.log(label);
        int[] o = summary.overall;
        source.sendSuccess(() -> Component.literal(label + ": " + Summary.row(o)), false);
        return summary.villages;
    }

    // ------------------------------------------------------------------ full

    static int full(CommandSourceStack source, int perStyle) {
        ServerLevel level = source.getLevel();
        if (found.isEmpty()) {
            LOG.error(P + "full: run startsOnly first");
            return 0;
        }
        shots.clear();
        // per style: villages with garrison buildings first, then the rest, up to perStyle; plus every zombie village
        List<Found> pick = new ArrayList<>();
        for (String style : STYLES) {
            List<Found> withG = found.stream().filter(f -> f.style().equals(style) && f.tally().buildingCount() > 0).toList();
            List<Found> without = found.stream().filter(f -> f.style().equals(style) && f.tally().buildingCount() == 0 && !f.tally().zombie()).toList();
            int fromWith = Math.min(withG.size(), Math.max(perStyle - 1, 1));
            for (int i = 0; i < fromWith; i++) pick.add(withG.get(i));
            for (int i = 0; i < without.size() && pick.stream().filter(f -> f.style().equals(style)).count() < perStyle; i++) pick.add(without.get(i));
        }
        for (Found f : found) if (f.tally().zombie() && !pick.contains(f)) pick.add(f);

        Map<String, int[]> perType = new LinkedHashMap<>(); // type -> {buildings, with the right guards, armoury villagers ok}
        int villages = 0, problems = 0, armouries = 0, armouriesOk = 0, guardBuildings = 0, guardsOk = 0;
        Map<String, Integer> stylesWithGarrison = new HashMap<>();
        List<Integer> villagerCounts = new ArrayList<>();
        long t0 = System.currentTimeMillis();
        for (Found f : pick) {
            // the start object is the same one the chunk holds, so generation places exactly these pieces
            StructureStart start = level.getChunk(f.chunk().x(), f.chunk().z(), ChunkStatus.STRUCTURE_STARTS).getStartForStructure(f.structure().value());
            if (start == null || start.getPieces().isEmpty()) {
                LOG.warn(P + "full: no start at chunk {} any more", f.chunk());
                continue;
            }
            Tally t = tally(start);
            BoundingBox centre = start.getPieces().get(0).getBoundingBox();
            generate(level, centre.inflatedBy(32));
            for (PoolElementStructurePiece p : t.buildings()) generate(level, p.getBoundingBox().inflatedBy(4));
            for (PoolElementStructurePiece p : t.streets()) generate(level, p.getBoundingBox().inflatedBy(2));
            villages++;
            if (t.zombie() && t.garrison()) {
                problems++;
                LOG.error(P + "full: ZOMBIE village {} at chunk {} has garrison pieces", f.style(), f.chunk());
            }
            if (t.duplicate() || t.streetsWrong() > 0 || t.buildingsOutside() > 0) problems++;
            List<String> info = new ArrayList<>();
            for (PoolElementStructurePiece p : t.buildings()) {
                String name = shortId(p);
                String type = name.replaceAll(".*/", "");
                AABB box = AABB.of(p.getBoundingBox());
                int guards = level.getEntitiesOfClass(Guard.class, box.inflate(1)).size();
                int tagged = level.getEntitiesOfClass(Villager.class, box.inflate(3), v -> v.entityTags().contains(ArmouryVillagers.TAG)).size();
                // the stable has one mounted guard, every other building one guard per marker
                int wanted = type.equals("stable") ? 1 : GuardSpawns.markerCount(level.getStructureTemplateManager().getOrEmpty(
                        Identifier.parse(VillagePieces.templateId(p.getElement()))));
                guardBuildings++;
                if (guards == wanted) guardsOk++;
                else {
                    problems++;
                    LOG.error(P + "full: {} at {} has {} guards (want {})", name, p.getBoundingBox().getCenter().toShortString(), guards, wanted);
                }
                if (type.equals("armoury")) {
                    armouries++;
                    villagerCounts.add(tagged);
                    if (tagged >= ArmouryVillagers.MIN && tagged <= ArmouryVillagers.MAX) armouriesOk++;
                    else {
                        problems++;
                        LOG.error(P + "full: {} at {} has {} armoury villagers (want 1..3)", name, p.getBoundingBox().getCenter().toShortString(), tagged);
                    }
                } else if (tagged > 0) {
                    LOG.warn(P + "full: {} at {} has {} tagged villagers nearby (from a neighbouring armoury?)", name,
                            p.getBoundingBox().getCenter().toShortString(), tagged);
                }
                int[] pt = perType.computeIfAbsent(type, k -> new int[2]);
                pt[0]++;
                if (guards == wanted) pt[1]++;
                stylesWithGarrison.merge(f.style(), 1, Integer::sum);
                info.add(name + " guards=" + guards + (type.equals("armoury") ? " villagers=" + tagged : ""));
                // camera spots: the first garrison building per style seen from above, the street in view
                String shot = "street_" + f.style();
                if (!shots.containsKey(shot)) shots.put(shot, aboveShot(p.getBoundingBox(), t, level));
            }
            LOG.info(P + "full: village {} chunk {},{} ({}{}): {}, garrison streets {}", f.style(), f.chunk().x(), f.chunk().z(),
                    t.centre().replaceAll(".*village/", ""), t.zombie() ? ", ZOMBIE" : "", info, t.streets().size());
        }
        LOG.info(P + "full: {} villages in {} s; buildings by type {}", villages, (System.currentTimeMillis() - t0) / 1000,
                perType.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()[0] + " (right guards: " + e.getValue()[1] + ")").toList());
        LOG.info(P + "full: garrison buildings {}, with the right guards {}; armouries {}, with 1..3 villagers {}, villager counts {}",
                guardBuildings, guardsOk, armouries, armouriesOk, villagerCounts);
        LOG.info(P + "full: styles with a garrison building {} (of {}); problems {}", stylesWithGarrison, STYLES.size(), problems);
        LOG.info(P + "camera spots {}", shots);
        int p = problems, v = villages;
        source.sendSuccess(() -> Component.literal("streets full: " + v + " villages, " + p + " problems (see log)"), false);
        return problems;
    }

    /** A spot above and beside the building, looking down at it, so the street next to it is in view too. */
    private static String aboveShot(BoundingBox building, Tally t, ServerLevel level) {
        double cx = (building.minX() + building.maxX() + 1) / 2.0, cz = (building.minZ() + building.maxZ() + 1) / 2.0;
        int ground = building.minY();
        // look from the side of the street (the street box centre), so the entrance faces the camera
        double sx = cx, sz = cz;
        for (PoolElementStructurePiece street : t.streets()) {
            if (insideXZ(building, street.getBoundingBox())) {
                BoundingBox b = street.getBoundingBox();
                sx = (b.minX() + b.maxX() + 1) / 2.0;
                sz = (b.minZ() + b.maxZ() + 1) / 2.0;
            }
        }
        double dx = sx - cx, dz = sz - cz, len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1) {
            dx = -1;
            dz = -1;
            len = Math.sqrt(2);
        }
        double fx = cx + dx / len * 14, fz = cz + dz / len * 14;
        return String.format(Locale.ROOT, "%.2f %.2f %.2f facing %.2f %.2f %.2f", fx, ground + 22.0, fz, cx, ground + 2.0, cz);
    }

    private static void generate(ServerLevel level, BoundingBox box) {
        for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++)
            for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) level.getChunk(cx, cz);
    }
}
