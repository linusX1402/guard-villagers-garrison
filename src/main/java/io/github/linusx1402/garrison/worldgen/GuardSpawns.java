package io.github.linusx1402.garrison.worldgen;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.GuardDuties;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.mixin.basemod.GuardAccessor;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.slf4j.Logger;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;
import tallestegg.guardvillagers.loot_tables.GuardLootTables;

/**
 * Spawns guards while village pieces are placed (called from {@code SinglePoolElementMixin}).
 *
 * <ul>
 *   <li>Village guards: when the town centre of a plains, desert, savanna, taiga or snowy village is placed,
 *       {@code villageGuards} guards (config) stand on free ground spots spread around the centre of that piece.
 *       Zombie villages are skipped; their town centres have no iron golem piece, so the base mod never put guards
 *       there either. This replaces the base mod's spawn, see {@link BaseGuardSpawns}.</li>
 *   <li>Building guards: every {@value #MARKER} data marker of a garrison building becomes one guard with the gear of
 *       the loot table {@code guardvillagersgarrison:entities/building_guard}, and the marker spot becomes air.</li>
 * </ul>
 *
 * <p>A piece is placed once per chunk it touches, always with that chunk as {@code chunkBB}. Every spot is therefore
 * worked out from the piece alone (same result in every chunk) and a guard is only spawned in the call whose chunk
 * contains its spot, so each guard exists exactly once. Spawning follows the vanilla worldgen pattern used by the
 * base mod: create against the server level, {@code finalizeSpawn} with the region, add to the region.
 */
public final class GuardSpawns {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final String MARKER = GarrisonMod.MOD_ID + ":guard_spawn";
    public static final ResourceKey<LootTable> BUILDING_GEAR =
            ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "entities/building_guard"));
    private static final Pattern TOWN_CENTRE = Pattern.compile("village/(plains|desert|savanna|taiga|snowy)/town_centers/.+");

    private GuardSpawns() {}

    /** How many guards a garrison building brings: one per {@link #MARKER} data marker in its template. */
    public static int markerCount(StructureTemplate template) {
        return (int) template.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), Blocks.STRUCTURE_BLOCK).stream()
                .filter(b -> b.nbt() != null && MARKER.equals(b.nbt().getStringOr("metadata", ""))).count();
    }

    public static void afterPlace(SinglePoolElement element, Identifier template, StructureTemplateManager templates,
            WorldGenLevel level, BlockPos position, Rotation rotation, BoundingBox chunkBB) {
        try {
            if (template.getNamespace().equals(GarrisonMod.MOD_ID)) {
                buildingGuards(element, templates, level, position, rotation, chunkBB);
            } else if (template.getNamespace().equals(Identifier.DEFAULT_NAMESPACE) && TOWN_CENTRE.matcher(template.getPath()).matches()) {
                villageGuards(element.getBoundingBox(templates, position, rotation), level, chunkBB);
            }
        } catch (RuntimeException e) {
            // never break world generation over a guard
            LOGGER.error("Could not spawn guards for {} at {}", template, position, e);
        }
    }

    // ------------------------------------------------------------------ garrison buildings

    private static void buildingGuards(SinglePoolElement element, StructureTemplateManager templates, WorldGenLevel level,
            BlockPos position, Rotation rotation, BoundingBox chunkBB) {
        for (StructureTemplate.StructureBlockInfo marker : element.getDataMarkers(templates, position, rotation, true)) {
            if (marker.nbt() == null || !MARKER.equals(marker.nbt().getStringOr("metadata", ""))) continue;
            BlockPos pos = marker.pos();
            if (!chunkBB.isInside(pos)) continue;
            // The template's structure block is never placed; whatever stood here before goes.
            if (!level.getBlockState(pos).isAir()) level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            RandomSource random = RandomSource.create(pos.asLong() ^ level.getSeed());
            spawn(level, pos, random, true);
        }
    }

    // ------------------------------------------------------------------ village town centres

    private static void villageGuards(BoundingBox piece, WorldGenLevel level, BoundingBox chunkBB) {
        int count = GarrisonConfig.VILLAGE_GUARDS.get();
        if (count <= 0 || !piece.intersects(chunkBB)) return;
        BoundingBox part = intersection(piece, chunkBB);
        // the same seed in every chunk of this piece
        RandomSource layout = RandomSource.create(piece.minX() * 341873128712L ^ piece.minZ() * 132897987541L ^ level.getSeed());
        double angle0 = layout.nextDouble() * Math.PI * 2;
        double cx = (piece.minX() + piece.maxX() + 1) / 2.0, cz = (piece.minZ() + piece.maxZ() + 1) / 2.0;
        double radius = Math.clamp(Math.min(piece.getXSpan(), piece.getZSpan()) / 2.0 - 1.5, 1.0, 4.0);
        Set<BlockPos> used = new HashSet<>();
        for (int i = 0; i < count; i++) {
            double a = angle0 + Math.PI * 2 * i / count;
            int tx = Mth.floor(cx + Math.cos(a) * radius), tz = Mth.floor(cz + Math.sin(a) * radius);
            if (!chunkBB.isInside(tx, chunkBB.minY(), tz)) continue; // another chunk of this piece spawns it
            BlockPos spot = findSpot(level, part, tx, tz, piece.minY(), piece.maxY() + 1, used);
            if (spot == null) {
                LOGGER.debug("No free spot for village guard {} near {} {}", i, tx, tz);
                continue;
            }
            used.add(spot);
            spawn(level, spot, RandomSource.create(spot.asLong() ^ level.getSeed()), false);
        }
    }

    /** Nearest standing spot to (tx, tz) inside {@code area}, searched in growing squares. */
    private static BlockPos findSpot(WorldGenLevel level, BoundingBox area, int tx, int tz, int minY, int maxY, Set<BlockPos> used) {
        int reach = Math.max(area.getXSpan(), area.getZSpan());
        for (int r = 0; r <= reach; r++) {
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                int x = tx + dx, z = tz + dz;
                if (x < area.minX() || x > area.maxX() || z < area.minZ() || z > area.maxZ()) continue;
                BlockPos spot = lowestStandable(level, x, z, minY, maxY);
                if (spot != null && !used.contains(spot)) return spot;
            }
        }
        return null;
    }

    /** First position from the bottom of the piece up with solid footing and room for a two block tall guard. */
    private static BlockPos lowestStandable(WorldGenLevel level, int x, int z, int minY, int maxY) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = minY; y <= maxY; y++) {
            p.set(x, y - 1, z);
            BlockState below = level.getBlockState(p);
            if (!below.getFluidState().isEmpty()) continue;
            VoxelShape floor = below.getCollisionShape(level, p);
            if (floor.isEmpty() || floor.max(Direction.Axis.Y) < 0.5 || floor.max(Direction.Axis.Y) > 1.0) continue;
            if (isFree(level, p.set(x, y, z)) && isFree(level, p.set(x, y + 1, z))) return new BlockPos(x, y, z);
        }
        return null;
    }

    private static boolean isFree(WorldGenLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getCollisionShape(level, pos).isEmpty() && state.getFluidState().isEmpty();
    }

    private static BoundingBox intersection(BoundingBox a, BoundingBox b) {
        return new BoundingBox(Math.max(a.minX(), b.minX()), Math.max(a.minY(), b.minY()), Math.max(a.minZ(), b.minZ()),
                Math.min(a.maxX(), b.maxX()), Math.min(a.maxY(), b.maxY()), Math.min(a.maxZ(), b.maxZ()));
    }

    // ------------------------------------------------------------------ the guard

    /** Creates, initialises and adds one guard standing on {@code pos}; building guards get the better gear. */
    public static Guard spawn(WorldGenLevel level, BlockPos pos, RandomSource random, boolean buildingGear) {
        ServerLevel server = level.getLevel();
        Guard guard = GuardEntityType.GUARD.get().create(server, EntitySpawnReason.STRUCTURE);
        if (guard == null) return null;
        guard.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, random.nextFloat() * 360f, 0f);
        // Like the base mod: sets the biome variant and asks for its equipment roll on the first tick.
        guard.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), EntitySpawnReason.STRUCTURE, null);
        if (buildingGear) applyBuildingGear(guard, server, random.nextLong());
        // A member of its village from the start, with no owner. The village is registered on its first tick (DutyState).
        GuardDuties.initial(guard, GuardDuty.UNASSIGNED.withMembership(Membership.PENDING_VILLAGE));
        level.addFreshEntityWithPassengers(guard);
        return guard;
    }

    /**
     * Rolls {@link #BUILDING_GEAR} like the base mod rolls its own table: a {@code guardvillagers:slot} table whose
     * {@code guardvillagers:slot} functions put each item into its slot (and the guard's inventory). The base roll is
     * switched off for this guard. Seeded, so it does not touch the level's random from a worldgen thread.
     */
    public static void applyBuildingGear(Guard guard, ServerLevel server, long seed) {
        ((GuardAccessor) guard).garrison$setSpawnWithArmor(false);
        LootTable table = server.getServer().reloadableRegistries().getLootTable(BUILDING_GEAR);
        LootParams params = new LootParams.Builder(server).withParameter(LootContextParams.THIS_ENTITY, guard).create(GuardLootTables.SLOT);
        table.getRandomItems(params, seed);
        RangedOffhand.apply(guard, RandomSource.create(seed ^ 0x5DEECE66DL));
        guard.addTag(io.github.linusx1402.garrison.naming.GuardNaming.BUILDING_TAG);
    }
}
