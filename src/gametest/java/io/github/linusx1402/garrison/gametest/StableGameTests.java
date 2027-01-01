package io.github.linusx1402.garrison.gametest;

import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.mixin.worldgen.StructureTemplatePoolAccessor;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.LevelRideGrid;
import io.github.linusx1402.garrison.rules.Rideable;
import io.github.linusx1402.garrison.worldgen.HorsePens;
import io.github.linusx1402.garrison.worldgen.StableSpawns;
import io.github.linusx1402.garrison.worldgen.VillagePieces;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.Pools;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.animal.feline.Cat;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.JigsawBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.ShelfBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pools.JigsawPlacement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.pools.alias.PoolAliasLookup;
import net.minecraft.world.level.levelgen.structure.structures.JigsawStructure;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import org.slf4j.Logger;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * The plains stable as a whole (and what differs in the desert one): assembled by jigsaw placement (so its own jigsaws expand), its processors, its loot, the
 * way out for the mounted guard, the config weight and the two garrison streets.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class StableGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final List<Rotation> ROTATIONS =
            List.of(Rotation.NONE, Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_180, Rotation.COUNTERCLOCKWISE_90);
    private static final Block LIME_WOOL = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace("lime_wool"));
    private static final String STABLE = GarrisonMod.MOD_ID + ":village/plains/stable";
    private static final String VILLAGERS = "minecraft:village/plains/villagers/";
    private static final String DESERT_STABLE = GarrisonMod.MOD_ID + ":village/desert/stable";
    private static final String DESERT_VILLAGERS = "minecraft:village/desert/villagers/";
    private static final String SPAWN = GarrisonMod.MOD_ID + ":village/common/spawn/";
    private static final String CATS = "minecraft:village/common/animals/cat_";
    /** Jigsaw seeds tried before a wanted outcome (rotation, a cat, a stable on the lot) counts as impossible. */
    private static final int SEEDS = 4000;

    private StableGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        for (Rotation rotation : ROTATIONS) {
            GameTestArena.register(event, "stable_whole_" + rotation.getSerializedName(), 200, a -> whole(a, rotation));
        }
        GameTestArena.register(event, "stable_max_depth", 200, StableGameTests::maxDepth);
        GameTestArena.register(event, "stable_processors", 200, StableGameTests::processors);
        GameTestArena.register(event, "stable_loot", 200, StableGameTests::loot);
        GameTestArena.register(event, "stable_way_out", 200, StableGameTests::wayOut);
        GameTestArena.register(event, "stable_share", 200, StableGameTests::share);
        GameTestArena.register(event, "stable_config_weight", 200, StableGameTests::configWeight);
        for (String street : VillagePieces.STREETS) {
            GameTestArena.register(event, "stable_on_" + street, 200, a -> {
                onStreet(a, "plains", street);
                a.succeed();
            });
        }
        GameTestArena.register(event, "desert_stable_places_on_both_streets", 200, a -> {
            VillagePieces.STREETS.forEach(street -> onStreet(a, "desert", street));
            a.succeed();
        });
        GameTestArena.register(event, "desert_stable_at_max_depth_fills_pools", 200, StableGameTests::desertMaxDepth);
        GameTestArena.register(event, "desert_stable_chest_tables_by_position", 200, StableGameTests::desertChests);
    }

    // ------------------------------------------------------------------ 1: the whole stable, one rotation

    private static void whole(GameTestArena a, Rotation rotation) {
        List<PoolElementStructurePiece> pieces = assembleAlone(a, a.at(0, 0), rotation, true);
        PoolElementStructurePiece stable = pieces.getFirst();
        BoundingBox box = stable.getBoundingBox();
        place(a, pieces, box);

        a.check(count(pieces, id -> id.startsWith(VILLAGERS)) == 2, "villager pieces: " + ids(pieces));
        a.check(count(pieces, id -> id.startsWith(CATS)) == 1, "cat pieces: " + ids(pieces));
        List<Villager> villagers = inside(a, Villager.class, box);
        List<Cat> cats = inside(a, Cat.class, box);
        a.check(villagers.size() == 2, villagers.size() + " villagers");
        a.check(cats.size() == 1, cats.size() + " cats");
        checkGarrisonMobs(a, pieces, box);

        for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            BlockState state = a.level.getBlockState(pos);
            a.check(!state.is(Blocks.STRUCTURE_BLOCK), "structure block at " + pos.toShortString());
            a.check(!state.is(LIME_WOOL), "lime wool at " + pos.toShortString());
            a.check(!state.is(Blocks.JIGSAW), "jigsaw at " + pos.toShortString());
        }
        StructureTemplate template = template(a);
        var settings = new StructurePlaceSettings().setRotation(stable.getRotation());
        var coarse = template.filterBlocks(stable.getPosition(), settings, Blocks.COARSE_DIRT);
        var smooth = template.filterBlocks(stable.getPosition(), settings, Blocks.SMOOTH_STONE);
        a.check(!coarse.isEmpty() && !smooth.isEmpty(), "the template has no coarse_dirt or smooth_stone floor");
        for (var info : coarse) {
            BlockState state = a.level.getBlockState(info.pos());
            a.check(info.pos().getY() == box.minY(), "coarse_dirt above y=0 in the template");
            a.check(state.is(Blocks.COARSE_DIRT) || state.is(Blocks.GRAVEL) || state.is(Blocks.GRASS_BLOCK),
                    "coarse_dirt floor at " + info.pos().toShortString() + " is " + state);
        }
        for (var info : smooth) {
            a.check(a.level.getBlockState(info.pos()).is(Blocks.SMOOTH_STONE),
                    "smooth_stone floor at " + info.pos().toShortString() + " is " + a.level.getBlockState(info.pos()));
        }
        finish(a, box);
    }

    /** One mounted guard on its horse and one loose wild horse, each standing on the floor of its jigsaw's cell. */
    private static void checkGarrisonMobs(GameTestArena a, List<PoolElementStructurePiece> pieces, BoundingBox box) {
        BlockPos guardCell = cellOf(a, pieces, StableSpawns.MOUNTED_GUARD);
        BlockPos horseCell = cellOf(a, pieces, StableSpawns.HORSE);
        for (BlockPos cell : List.of(guardCell, horseCell)) {
            a.check(a.level.getBlockState(cell).getCollisionShape(a.level, cell).isEmpty(), "the mob stands in a block at " + cell);
            a.check(!a.level.getBlockState(cell.below()).getCollisionShape(a.level, cell.below()).isEmpty(), "no floor below " + cell);
        }
        List<Guard> guards = inside(a, Guard.class, box);
        List<Horse> horses = inside(a, Horse.class, box);
        a.check(guards.size() == 1 && horses.size() == 2, guards.size() + " guards, " + horses.size() + " horses");
        Guard guard = guards.getFirst();
        a.check(guard.getVehicle() instanceof Horse, "the guard does not ride a horse");
        Horse mount = (Horse) guard.getVehicle();
        a.check(mount.position().equals(Vec3.atBottomCenterOf(guardCell)), "mount at " + mount.position() + ", cell " + guardCell);
        a.check(mount.isTamed() && mount.getItemBySlot(EquipmentSlot.SADDLE).is(Items.SADDLE), "the mount is not tamed and saddled");
        MountLink link = guard.getData(ModAttachments.MOUNT);
        a.check(link.wantsMount() && link.horse().equals(Optional.of(mount.getUUID())), "mount link is " + link);
        a.check(guard.getData(ModAttachments.GUARD_DUTY).membership().equals(Membership.PENDING_VILLAGE),
                "membership is " + guard.getData(ModAttachments.GUARD_DUTY).membership());
        Horse loose = horses.stream().filter(h -> h != mount).findFirst().orElseThrow();
        a.check(!loose.isTamed() && loose.getItemBySlot(EquipmentSlot.SADDLE).isEmpty() && loose.getPassengers().isEmpty(),
                "the loose horse is tamed, saddled or ridden");
        a.check(loose.position().equals(Vec3.atBottomCenterOf(horseCell)), "loose horse at " + loose.position() + ", cell " + horseCell);
    }

    // ------------------------------------------------------------------ 2: at the maximum jigsaw depth

    /** The stable on a child street at depth 2 of 2: its own jigsaws may only use the fallback pools. */
    private static void maxDepth(GameTestArena a) {
        String street = VillagePieces.STREETS.getFirst();
        StructurePoolElement start = streetElement(a, street);
        for (int seed = 0; seed < SEEDS; seed++) {
            List<PoolElementStructurePiece> pieces = assemble(a, start, "street", 2, a.at(seed % 20, seed / 20 % 20), seed);
            for (PoolElementStructurePiece stable : pieces.stream().filter(p -> STABLE.equals(id(p))).toList()) {
                BoundingBox box = stable.getBoundingBox();
                // only a stable on a child street is at the maximum depth
                if (holdingStreet(pieces, "plains", box).isEmpty()) continue;
                List<PoolElementStructurePiece> own = pieces.stream()
                        .filter(p -> p == stable || box.isInside(p.getBoundingBox().getCenter()) && isStableChild(id(p))).toList();
                LOGGER.info("Stable at max depth with seed {}: {}", seed, ids(own));
                place(a, own, box);
                checkGarrisonMobs(a, own, box);
                finish(a, box);
                return;
            }
        }
        a.check(false, "no stable on a child street in " + SEEDS + " seeds");
    }

    private static boolean isStableChild(String id) {
        return id.startsWith(GarrisonMod.MOD_ID + ":village/common/spawn/") || id.startsWith(VILLAGERS) || id.startsWith(CATS);
    }

    /** The desert stable at depth 2 of 2: the fallbacks of the camel pools still give it its spawn pieces. */
    private static void desertMaxDepth(GameTestArena a) {
        StructurePoolElement start = streetElement(a, "desert", VillagePieces.STREETS.getFirst());
        for (int seed = 0; seed < SEEDS; seed++) {
            List<PoolElementStructurePiece> pieces = assemble(a, start, "street", 2, a.at(seed % 20, seed / 20 % 20), seed);
            for (PoolElementStructurePiece stable : pieces.stream().filter(p -> DESERT_STABLE.equals(id(p))).toList()) {
                BoundingBox box = stable.getBoundingBox();
                if (holdingStreet(pieces, "desert", box).isEmpty()) continue;
                List<PoolElementStructurePiece> own = pieces.stream()
                        .filter(p -> box.isInside(p.getBoundingBox().getCenter())).toList();
                LOGGER.info("Desert stable at max depth with seed {}: {}", seed, ids(own));
                for (String spawn : List.of("camel", "mounted_camel_guard")) {
                    a.check(count(own, (SPAWN + spawn)::equals) == 1, "one " + spawn + " piece: " + ids(own));
                }
                // the vanilla villager pool falls back to nothing here: a stable at the last depth has no villagers (accepted)
                a.check(count(own, id -> id.startsWith(DESERT_VILLAGERS)) == 0, "villager pieces: " + ids(own));
                a.succeed();
                return;
            }
        }
        a.check(false, "no desert stable on a child street in " + SEEDS + " seeds");
    }

    /** The fletcher room's chest and the grindstone room's chest keep their own table in every rotation. */
    private static void desertChests(GameTestArena a) {
        StructurePoolElement element = stableElement(a, "desert");
        StructureTemplate template = a.level.getStructureTemplateManager().getOrEmpty(Identifier.parse(DESERT_STABLE));
        Map<BlockPos, String> chests = Map.of(new BlockPos(11, 1, 7), "chests/village/desert/stable_fletcher",
                new BlockPos(11, 1, 9), "chests/village/desert/stable");
        for (int n = 0; n < ROTATIONS.size(); n++) {
            Rotation rotation = ROTATIONS.get(n);
            BlockPos pos = a.at(n * 2, 0);
            BoundingBox box = element.getBoundingBox(a.level.getStructureTemplateManager(), pos, rotation);
            placeElement(a, element, pos, rotation);
            var settings = new StructurePlaceSettings().setRotation(rotation);
            a.check(template.filterBlocks(pos, settings, Blocks.CHEST).size() == chests.size(), "chests in the template");
            chests.forEach((cell, expected) -> {
                BlockPos at = StructureTemplate.calculateRelativePosition(settings, cell).offset(pos);
                a.check(a.level.getBlockEntity(at) instanceof RandomizableContainer c && c.getLootTable() != null,
                        rotation + ": no loot chest at " + cell);
                var key = ((RandomizableContainer) a.level.getBlockEntity(at)).getLootTable();
                a.check(key.identifier().toString().equals(GarrisonMod.MOD_ID + ":" + expected),
                        rotation + ": " + cell + " has " + key.identifier() + ", needs " + expected);
                a.check(a.level.getServer().reloadableRegistries().getLootTable(key) != LootTable.EMPTY,
                        expected + " does not resolve");
            });
            discard(a, box);
        }
        a.succeed();
    }

    /** The garrison street attached to the start piece (not the start itself) whose lot holds {@code box}. */
    private static Optional<PoolElementStructurePiece> holdingStreet(List<PoolElementStructurePiece> pieces, String style,
            BoundingBox box) {
        return pieces.stream().skip(1).filter(p -> id(p).startsWith(GarrisonMod.MOD_ID + ":village/" + style + "/streets/"))
                .filter(p -> {
                    BoundingBox outer = p.getBoundingBox();
                    return box.minX() >= outer.minX() && box.maxX() <= outer.maxX() && box.minZ() >= outer.minZ() && box.maxZ() <= outer.maxZ();
                }).findFirst();
    }

    // ------------------------------------------------------------------ 3: processors

    private static void processors(GameTestArena a) {
        StructurePoolElement element = stableElement(a);
        StructureTemplate template = template(a);
        int cobble = 0, mossy = 0, damaged = 0, chipped = 0;
        for (int n = 0; n < 60; n++) {
            Rotation rotation = ROTATIONS.get(n % 4);
            BlockPos pos = a.at(n % 8, n / 8);
            BoundingBox box = element.getBoundingBox(a.level.getStructureTemplateManager(), pos, rotation);
            placeElement(a, element, pos, rotation);
            var settings = new StructurePlaceSettings().setRotation(rotation);
            for (var info : template.filterBlocks(pos, settings, Blocks.COBBLESTONE)) {
                BlockState state = a.level.getBlockState(info.pos());
                a.check(state.is(Blocks.COBBLESTONE) || state.is(Blocks.MOSSY_COBBLESTONE), "cobblestone became " + state);
                cobble++;
                if (state.is(Blocks.MOSSY_COBBLESTONE)) mossy++;
            }
            for (var info : template.filterBlocks(pos, settings, Blocks.DAMAGED_ANVIL)) {
                BlockState state = a.level.getBlockState(info.pos());
                a.check(state.is(Blocks.DAMAGED_ANVIL) || state.is(Blocks.CHIPPED_ANVIL), "damaged anvil became " + state);
                Direction facing = state.getValue(HorizontalDirectionalBlock.FACING);
                a.check(facing == rotation.rotate(Direction.SOUTH), rotation + ": anvil faces " + facing);
                damaged++;
                if (state.is(Blocks.CHIPPED_ANVIL)) chipped++;
            }
            a.check(template.filterBlocks(pos, settings, LIME_WOOL).stream()
                    .noneMatch(info -> a.level.getBlockState(info.pos()).is(LIME_WOOL)), "lime wool was left");
            discard(a, box);
        }
        LOGGER.info("Stable processors: {}/{} cobblestone mossy, {}/{} anvils chipped", mossy, cobble, chipped, damaged);
        a.check(cobble >= 200, "only " + cobble + " cobblestone sampled");
        a.check(mossy > cobble * 0.05 && mossy < cobble * 0.15, mossy + " of " + cobble + " mossy, expected about 10%");
        a.check(damaged == 60, damaged + " anvils sampled");
        a.check(chipped >= 3 && chipped <= 24, chipped + " of " + damaged + " chipped, expected about 20%");
        a.succeed();
    }

    // ------------------------------------------------------------------ 4: loot

    private static void loot(GameTestArena a) {
        StructurePoolElement element = stableElement(a);
        BlockPos pos = a.at(0, 0);
        BoundingBox box = element.getBoundingBox(a.level.getStructureTemplateManager(), pos, Rotation.NONE);
        placeElement(a, element, pos, Rotation.NONE);
        int entranceY = template(a).filterBlocks(pos, new StructurePlaceSettings(), Blocks.JIGSAW).stream()
                .filter(i -> i.nbt() != null && i.nbt().getStringOr("name", "").equals("minecraft:building_entrance"))
                .findFirst().orElseThrow().pos().getY();

        Map<String, Integer> found = new HashMap<>();
        for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            BlockState state = a.level.getBlockState(p);
            if (state.getBlock() instanceof ShelfBlock) {
                a.check(a.level.getBlockEntity(p) instanceof Container shelf && shelf.isEmpty(), "shelf not empty at " + p.toShortString());
                found.merge("shelf", 1, Integer::sum);
                continue;
            }
            Block block = state.getBlock();
            String expected;
            if (block == Blocks.BARREL) expected = "barrels/village/plains/" + (p.getY() >= entranceY + 3 ? "stable_loft" : "stable");
            else if (block == Blocks.CHEST) expected = "chests/village/plains/stable";
            else if (block == Blocks.DECORATED_POT) expected = "pots/village/decorated_pot";
            else continue;
            a.check(a.level.getBlockEntity(p) instanceof RandomizableContainer c && c.getLootTable() != null,
                    "no loot table at " + p.toShortString());
            String table = ((RandomizableContainer) a.level.getBlockEntity(p)).getLootTable().identifier().toString();
            a.check(table.equals(GarrisonMod.MOD_ID + ":" + expected), p.toShortString() + " has " + table + ", needs " + expected);
            found.merge(expected, 1, Integer::sum);
        }
        for (String key : List.of("shelf", "barrels/village/plains/stable", "barrels/village/plains/stable_loft",
                "chests/village/plains/stable", "pots/village/decorated_pot")) {
            a.check(found.containsKey(key), "nothing found for " + key + ": " + found);
        }

        LootTable pots = a.level.getServer().reloadableRegistries().getLootTable(ResourceKey.create(Registries.LOOT_TABLE,
                Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "pots/village/decorated_pot")));
        a.check(pots != LootTable.EMPTY, "the pot table does not resolve");
        LootParams params = new LootParams.Builder(a.level).withParameter(LootContextParams.ORIGIN, Vec3.ZERO)
                .create(LootContextParamSets.CHEST);
        int empty = 0;
        for (int i = 0; i < 200; i++) {
            int stacks = pots.getRandomItems(params, RandomSource.create(i * 7919L)).size();
            a.check(stacks <= 1, "a pot rolled " + stacks + " stacks");
            if (stacks == 0) empty++;
        }
        a.check(empty > 0 && empty < 200, empty + " of 200 pot rolls were empty");
        finish(a, box);
    }

    // ------------------------------------------------------------------ 5: the way out

    private static void wayOut(GameTestArena a) {
        for (int i = 0; i < ROTATIONS.size(); i++) {
            Rotation rotation = ROTATIONS.get(i);
            List<PoolElementStructurePiece> pieces = assembleAlone(a, a.at(-48 + 32 * i, 0), rotation, false);
            PoolElementStructurePiece stable = pieces.getFirst();
            BoundingBox box = stable.getBoundingBox();
            place(a, pieces, box);
            BlockPos guard = cellOf(a, pieces, StableSpawns.MOUNTED_GUARD);
            BlockPos entrance = stable.getElement()
                    .getShuffledJigsawBlocks(a.level.getStructureTemplateManager(), stable.getPosition(), rotation, RandomSource.create(0))
                    .stream().filter(j -> j.name().getPath().equals("building_entrance")).findFirst().orElseThrow().pos();
            a.check(entrance.getY() == guard.getY(), rotation + ": entrance and guard are on different levels");
            a.check(reaches(new LevelRideGrid(a.level), guard, entrance, box.inflatedBy(4)),
                    rotation + ": no 2 wide way from " + guard.toShortString() + " to " + entrance.toShortString());
            discard(a, box);
        }
        a.succeed();
    }

    /** Whether a 2 x 2 horse footprint holding {@code from} can be moved, block by block, until it holds {@code to}. */
    private static boolean reaches(Rideable.Grid grid, BlockPos from, BlockPos to, BoundingBox bounds) {
        int y = from.getY();
        ArrayDeque<BlockPos> open = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        for (int x = from.getX() - 1; x <= from.getX(); x++) {
            for (int z = from.getZ() - 1; z <= from.getZ(); z++) {
                BlockPos corner = new BlockPos(x, y, z);
                if (Rideable.footprintPasses(grid, x, y, z) && seen.add(corner)) open.add(corner);
            }
        }
        while (!open.isEmpty()) {
            BlockPos c = open.poll();
            if (to.getX() >= c.getX() && to.getX() <= c.getX() + 1 && to.getZ() >= c.getZ() && to.getZ() <= c.getZ() + 1) return true;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos next = c.relative(d);
                if (bounds.isInside(next) && !seen.contains(next) && Rideable.footprintPasses(grid, next.getX(), y, next.getZ())) {
                    seen.add(next);
                    open.add(next);
                }
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ share of the garrison streets

    /** With the default weights about 20% of the garrison streets in plains villages hold a stable (owner decision). */
    private static void share(GameTestArena a) {
        int villages = 0, streets = 0, stables = 0;
        // On several threads, as world generation does it; by far the slowest GameTest otherwise. The list keeps the seed order.
        for (StructureStart start : MountedSpawnGameTests.plainsVillages(a, 1500,
                seed -> new net.minecraft.world.level.ChunkPos((int) (seed % 40) * 34, (int) (seed / 40) * 34)).parallel().toList()) {
            villages++;
            for (var ref : HorsePens.refs(start.getPieces())) {
                if (ref.templateId() == null) continue;
                if (ref.templateId().startsWith(GarrisonMod.MOD_ID + ":village/plains/streets/")) streets++;
                if (ref.templateId().equals(STABLE)) stables++;
            }
        }
        double share = streets == 0 ? 0 : stables / (double) streets;
        LOGGER.info("stable share: {} of {} garrison streets ({}) in {} villages ({} per village)", stables, streets, share, villages,
                stables / (double) villages);
        a.check(share > 0.15 && share < 0.25, "stables on " + stables + " of " + streets + " garrison streets");
        a.succeed();
    }

    // ------------------------------------------------------------------ 6: config weight

    /** Runs the real server-start configuration again with other weights; everything is restored in the same tick. */
    private static void configWeight(GameTestArena a) {
        Registry<StructureTemplatePool> pools = a.level.registryAccess().lookupOrThrow(Registries.TEMPLATE_POOL);
        List<ModConfigSpec.IntValue> values = List.of(GarrisonConfig.WEIGHT_BARRACKS, GarrisonConfig.WEIGHT_GUARD_TOWER,
                GarrisonConfig.WEIGHT_ARMOURY, GarrisonConfig.WEIGHT_STABLE);
        List<Integer> saved = values.stream().map(ModConfigSpec.IntValue::get).toList();
        List<PoolState> states = new ArrayList<>();
        for (String style : List.of("plains", "desert", "savanna", "taiga", "snowy")) {
            states.add(PoolState.of(pools.getValue(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "village/" + style + "/garrison"))));
            states.add(PoolState.of(pools.getValue(Identifier.withDefaultNamespace("village/" + style + "/streets"))));
        }
        try {
            values.get(3).set(0);
            configure(a, states);
            List<String> plains = garrisonIds(pools, "plains");
            String plainsDir = GarrisonMod.MOD_ID + ":village/plains/";
            a.check(plains.size() == 4 && java.util.Set.copyOf(plains).equals(java.util.Set.of(plainsDir + "barracks", plainsDir + "guard_tower_1",
                    plainsDir + "guard_tower_2", plainsDir + "armoury")), "stable weight 0: plains garrison pool is " + plains);
            List<String> desert = garrisonIds(pools, "desert");
            a.check(desert.size() == 3 && !desert.contains(DESERT_STABLE), "stable weight 0: desert garrison pool is " + desert);

            values.get(0).set(0);
            values.get(1).set(0);
            values.get(2).set(0);
            values.get(3).set(1);
            states.forEach(PoolState::restore);
            // the streets added at server start would hide that a style without a building gets none
            for (PoolState state : states) state.removeGarrisonStreets();
            configure(a, null);
            plains = garrisonIds(pools, "plains");
            a.check(plains.equals(List.of(STABLE)), "only the stable: plains garrison pool is " + plains);
            desert = garrisonIds(pools, "desert");
            a.check(desert.equals(List.of(DESERT_STABLE)), "only the stable: desert garrison pool is " + desert);
            for (String style : List.of("plains", "desert", "savanna", "taiga", "snowy")) {
                List<String> streets = pools.getValue(Identifier.withDefaultNamespace("village/" + style + "/streets")).getTemplates()
                        .stream().map(p -> VillagePieces.templateId(p.getFirst()))
                        .filter(id -> id != null && id.startsWith(GarrisonMod.MOD_ID + ":")).toList();
                if (style.equals("plains") || style.equals("desert")) {
                    a.check(streets.size() == VillagePieces.STREETS.size(), style + " streets are " + streets);
                }
                else a.check(garrisonIds(pools, style).isEmpty() && streets.isEmpty(), style + " got garrison streets " + streets);
            }
        } finally {
            for (int i = 0; i < values.size(); i++) values.get(i).set(saved.get(i));
            states.forEach(PoolState::restore);
            configure(a, null);
        }
        a.succeed();
    }

    /** The server-start handler of {@link VillagePieces}; with {@code restoreFirst} the pools are reset before it. */
    private static void configure(GameTestArena a, List<PoolState> restoreFirst) {
        if (restoreFirst != null) restoreFirst.forEach(PoolState::restore);
        // the weights are worldRestart values: set() only shows after the cache reset of a server restart
        GarrisonConfig.SPEC.resetCaches(ModConfigSpec.RestartType.WORLD);
        try {
            var method = VillagePieces.class.getDeclaredMethod("onServerAboutToStart", ServerAboutToStartEvent.class);
            method.setAccessible(true);
            method.invoke(null, new ServerAboutToStartEvent(a.level.getServer()));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private record PoolState(StructureTemplatePoolAccessor pool, List<Pair<StructurePoolElement, Integer>> raw,
            List<StructurePoolElement> templates) {
        static PoolState of(StructureTemplatePool pool) {
            var accessor = (StructureTemplatePoolAccessor) pool;
            return new PoolState(accessor, List.copyOf(accessor.garrison$rawTemplates()), List.copyOf(accessor.garrison$templates()));
        }

        void restore() {
            pool.garrison$setRawTemplates(new ArrayList<>(raw));
            pool.garrison$templates().clear();
            pool.garrison$templates().addAll(templates);
        }

        void removeGarrisonStreets() {
            Predicate<StructurePoolElement> street = e -> {
                String id = VillagePieces.templateId(e);
                return id != null && id.startsWith(GarrisonMod.MOD_ID + ":") && id.contains("/streets/");
            };
            pool.garrison$setRawTemplates(new ArrayList<>(
                    pool.garrison$rawTemplates().stream().filter(p -> !street.test(p.getFirst())).toList()));
            pool.garrison$templates().removeIf(street);
        }
    }

    private static List<String> garrisonIds(Registry<StructureTemplatePool> pools, String style) {
        return ((StructureTemplatePoolAccessor) pools.getValue(
                Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "village/" + style + "/garrison")))
                .garrison$rawTemplates().stream().map(p -> VillagePieces.templateId(p.getFirst())).toList();
    }

    // ------------------------------------------------------------------ 7: on the streets

    /**
     * A jigsaw run that attaches the street to another street, so it gets its lot as in a village. Every stable on it has
     * its entrance on the street.
     */
    private static void onStreet(GameTestArena a, String style, String street) {
        String wanted = GarrisonMod.MOD_ID + ":village/" + style + "/streets/" + street;
        String stableId = GarrisonMod.MOD_ID + ":village/" + style + "/stable";
        StructurePoolElement start = streetElement(a, style, VillagePieces.STREETS.getFirst());
        var templates = a.level.getStructureTemplateManager();
        int stables = 0;
        int seed = 0;
        for (; seed < SEEDS && stables < 6; seed++) {
            // the village quota is drawn from the start position, so it moves with the seed
            List<PoolElementStructurePiece> pieces = assemble(a, start, "street", 2, a.at(seed % 20, seed / 20 % 20), seed);
            for (PoolElementStructurePiece stable : pieces.stream().filter(p -> stableId.equals(id(p))).toList()) {
                Optional<PoolElementStructurePiece> holding = holdingStreet(pieces, style, stable.getBoundingBox())
                        .filter(p -> wanted.equals(id(p)));
                if (holding.isEmpty()) continue;
                stables++;
                PoolElementStructurePiece lot = holding.get();
                var entrance = stable.getElement().getShuffledJigsawBlocks(templates, stable.getPosition(), stable.getRotation(),
                        RandomSource.create(0)).stream().filter(j -> j.name().getPath().equals("building_entrance"))
                        .findFirst().orElseThrow();
                BlockPos front = entrance.pos().relative(entrance.state().getValue(JigsawBlock.ORIENTATION).front());
                boolean onStreet = lot.getElement().getShuffledJigsawBlocks(templates, lot.getPosition(), lot.getRotation(),
                        RandomSource.create(0)).stream().anyMatch(j -> j.pos().getX() == front.getX() && j.pos().getZ() == front.getZ());
                a.check(onStreet, "seed " + seed + ": the entrance at " + entrance.pos().toShortString() + " is not on the street");
            }
        }
        LOGGER.info("Stable on {} {}: {} placements in {} seeds", style, street, stables, seed);
        a.check(stables >= 2, "the " + style + " stable was placed only " + stables + " times on " + street);
    }

    // ------------------------------------------------------------------ jigsaw placement

    /**
     * The pieces of a jigsaw run of depth {@code maxDepth} starting with {@code element}, like {@code /place jigsaw} computes them; the
     * first one is the start piece. Nothing is placed.
     */
    private static List<PoolElementStructurePiece> assemble(GameTestArena a, StructurePoolElement element, String target,
            int maxDepth, BlockPos pos, long seed) {
        var generator = a.level.getChunkSource().getGenerator();
        RandomState randomState = a.level.getChunkSource().randomState();
        var empty = a.level.registryAccess().lookupOrThrow(Registries.TEMPLATE_POOL).getOrThrow(Pools.EMPTY);
        var context = new Structure.GenerationContext(a.level.registryAccess(), generator, generator.getBiomeSource(),
                randomState.createClimateSampler(SamplerContext.EMPTY_UNCACHED), randomState, a.level.getStructureTemplateManager(),
                seed, ChunkPos.containing(pos), a.level, b -> true);
        var stub = JigsawPlacement.addPieces(context, Holder.direct(new StructureTemplatePool(empty, List.of(Pair.of(element, 1)))),
                Optional.of(Identifier.withDefaultNamespace(target)), maxDepth, pos.above(), false, Optional.empty(),
                new JigsawStructure.MaxDistance(128), PoolAliasLookup.EMPTY, JigsawStructure.DEFAULT_DIMENSION_PADDING,
                JigsawStructure.DEFAULT_LIQUID_SETTINGS);
        a.check(stub.isPresent(), "no jigsaw start");
        List<PoolElementStructurePiece> pieces = new ArrayList<>();
        for (StructurePiece piece : stub.get().getPiecesBuilder().build().pieces()) {
            if (piece instanceof PoolElementStructurePiece pooled) pieces.add(pooled);
        }
        return pieces;
    }

    /** The stable as start piece in the wanted rotation; the cats pool has an empty entry, so a cat can be asked for. */
    private static List<PoolElementStructurePiece> assembleAlone(GameTestArena a, BlockPos pos, Rotation rotation, boolean withCat) {
        StructurePoolElement element = stableElement(a);
        for (int seed = 0; seed < SEEDS; seed++) {
            List<PoolElementStructurePiece> pieces = assemble(a, element, "building_entrance", 1, pos, seed);
            if (pieces.getFirst().getRotation() == rotation && (!withCat || count(pieces, id -> id.startsWith(CATS)) > 0)) {
                LOGGER.info("Stable {} with seed {}: {}", rotation, seed, ids(pieces));
                return pieces;
            }
        }
        a.check(false, "no run with rotation " + rotation + (withCat ? " and a cat" : "") + " in " + SEEDS + " seeds");
        return List.of();
    }

    /** Places the pieces as {@code /place jigsaw} does, after removing whatever entities are already there. */
    private static void place(GameTestArena a, List<PoolElementStructurePiece> pieces, BoundingBox box) {
        discard(a, box);
        for (PoolElementStructurePiece piece : pieces) {
            piece.place(a.level, a.level.structureManager(), a.level.getChunkSource().getGenerator(),
                    RandomSource.create(piece.getPosition().asLong()), BoundingBox.infinite(), piece.getPosition(), false);
        }
    }

    private static void placeElement(GameTestArena a, StructurePoolElement element, BlockPos pos, Rotation rotation) {
        a.check(element.place(a.level.getStructureTemplateManager(), a.level, a.level.structureManager(),
                a.level.getChunkSource().getGenerator(), pos, pos, rotation, BoundingBox.infinite(), RandomSource.create(pos.asLong()),
                LiquidSettings.APPLY_WATERLOGGING, false), "the stable was not placed");
    }

    // ------------------------------------------------------------------ helpers

    /** The stable's element from the plains garrison pool, with its real processors. */
    private static StructurePoolElement stableElement(GameTestArena a) {
        return stableElement(a, "plains");
    }

    private static StructurePoolElement stableElement(GameTestArena a, String style) {
        return element(a, Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "village/" + style + "/garrison"),
                GarrisonMod.MOD_ID + ":village/" + style + "/stable");
    }

    private static StructurePoolElement streetElement(GameTestArena a, String street) {
        return streetElement(a, "plains", street);
    }

    private static StructurePoolElement streetElement(GameTestArena a, String style, String street) {
        return element(a, Identifier.withDefaultNamespace("village/" + style + "/streets"),
                GarrisonMod.MOD_ID + ":village/" + style + "/streets/" + street);
    }

    private static StructurePoolElement element(GameTestArena a, Identifier pool, String templateId) {
        return a.level.registryAccess().lookupOrThrow(Registries.TEMPLATE_POOL).getValue(pool).getTemplates().stream()
                .map(Pair::getFirst).filter(e -> templateId.equals(VillagePieces.templateId(e))).findFirst()
                .orElseThrow(() -> new IllegalStateException(templateId + " is not in " + pool));
    }

    private static StructureTemplate template(GameTestArena a) {
        return a.level.getStructureTemplateManager().getOrEmpty(Identifier.parse(STABLE));
    }

    private static String id(PoolElementStructurePiece piece) {
        String id = VillagePieces.templateId(piece.getElement());
        return id == null ? "" : id;
    }

    private static List<String> ids(List<PoolElementStructurePiece> pieces) {
        return pieces.stream().map(StableGameTests::id).toList();
    }

    private static long count(List<PoolElementStructurePiece> pieces, Predicate<String> id) {
        return ids(pieces).stream().filter(id).count();
    }

    /** The single cell of a one-block spawn piece. */
    private static BlockPos cellOf(GameTestArena a, List<PoolElementStructurePiece> pieces, Identifier spawn) {
        var found = pieces.stream().filter(p -> spawn.toString().equals(id(p))).toList();
        a.check(found.size() == 1, found.size() + " pieces of " + spawn + " in " + ids(pieces));
        BoundingBox box = found.getFirst().getBoundingBox();
        return new BlockPos(box.minX(), box.minY(), box.minZ());
    }

    private static <T extends Entity> List<T> inside(GameTestArena a, Class<T> type, BoundingBox box) {
        return a.level.getEntitiesOfClass(type, AABB.of(box).inflate(1));
    }

    private static void discard(GameTestArena a, BoundingBox box) {
        inside(a, Entity.class, box).stream().filter(e -> !(e instanceof Player)).forEach(Entity::discard);
    }

    private static void finish(GameTestArena a, BoundingBox box) {
        discard(a, box);
        a.succeed();
    }
}
