package io.github.linusx1402.garrison.worldgen;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonMod;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.regex.Pattern;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.slf4j.Logger;

/**
 * Spawns 1 to 3 unemployed villagers in every garrison armoury while it is placed (called from
 * {@code SinglePoolElementMixin}, after {@link GuardSpawns}). They take the biome villager type of the village and
 * claim the armoury's job blocks the vanilla way. No beds are added for them.
 *
 * <p>Like the guards, a piece is placed once per chunk it touches. The count comes from a random seeded with the piece
 * position and the world seed, and the spots are judged on the template's own blocks, not on the level (whose other
 * chunks may not be written yet). So every chunk call agrees on count and spots, and a villager is only spawned in the
 * call whose chunk holds its spot.
 */
public final class ArmouryVillagers {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final String TAG = GarrisonMod.MOD_ID + ".armoury_villager";
    public static final int MIN = 1, MAX = 3;
    /** How far from a guard marker a villager may stand. */
    private static final int RING = 2;
    private static final long SALT = 0x41524D4F5552594CL;
    private static final Pattern ARMOURY = Pattern.compile("village/(plains|desert|savanna|taiga|snowy)/armoury");

    private ArmouryVillagers() {}

    public static void afterPlace(SinglePoolElement element, Identifier template, StructureTemplateManager templates,
            WorldGenLevel level, BlockPos position, Rotation rotation, BoundingBox chunkBB) {
        if (!template.getNamespace().equals(GarrisonMod.MOD_ID) || !ARMOURY.matcher(template.getPath()).matches()) return;
        try {
            List<BlockPos> markers = new ArrayList<>();
            for (StructureTemplate.StructureBlockInfo marker : element.getDataMarkers(templates, position, rotation, true)) {
                if (marker.nbt() != null && GuardSpawns.MARKER.equals(marker.nbt().getStringOr("metadata", ""))) markers.add(marker.pos());
            }
            if (markers.isEmpty()) {
                LOGGER.warn("Armoury {} at {} has no {} marker, no villagers", template, position, GuardSpawns.MARKER);
                return;
            }
            Map<BlockPos, BlockState> blocks = TemplateBlocks.world(templates.getOrEmpty(template), position, rotation);
            RandomSource random = RandomSource.create(mix(position.asLong(), level.getSeed()));
            int count = MIN + random.nextInt(MAX - MIN + 1);
            Set<BlockPos> used = new HashSet<>(markers); // the guards stand on the markers
            for (int i = 0; i < count; i++) {
                float yaw = random.nextFloat() * 360f;
                BlockPos spot = findSpot(blocks, markers.get(i % markers.size()), used);
                if (spot == null) {
                    LOGGER.debug("No free spot for armoury villager {} of {} at {}", i, template, position);
                    continue;
                }
                used.add(spot);
                if (chunkBB.isInside(spot)) spawn(level, spot, yaw);
            }
        } catch (RuntimeException e) {
            // never break world generation over a villager
            LOGGER.error("Could not spawn armoury villagers for {} at {}", template, position, e);
        }
    }

    static long mix(long position, long seed) {
        long h = position * 0x9E3779B97F4A7C15L ^ seed ^ SALT;
        h ^= h >>> 33;
        h *= 0xFF51AFD7ED558CCDL;
        h ^= h >>> 33;
        return h;
    }

    /** First free standing spot in growing rings (radius 1 to {@value #RING}) around a marker, on its floor or ±1. */
    private static BlockPos findSpot(Map<BlockPos, BlockState> blocks, BlockPos marker, Set<BlockPos> used) {
        for (int r = 1; r <= RING; r++) {
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                for (int dy : new int[] {0, 1, -1}) {
                    BlockPos p = marker.offset(dx, dy, dz);
                    if (!used.contains(p) && standable(blocks, p)) return p;
                }
            }
        }
        return null;
    }

    /** Solid footing below and two free blocks, all three inside the template (structure void counts as unknown). */
    private static boolean standable(Map<BlockPos, BlockState> blocks, BlockPos pos) {
        BlockState floor = blocks.get(pos.below());
        if (floor == null || !floor.getFluidState().isEmpty()) return false;
        VoxelShape shape = floor.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        if (shape.isEmpty() || shape.max(Direction.Axis.Y) < 0.5 || shape.max(Direction.Axis.Y) > 1.0) return false;
        return isFree(blocks.get(pos)) && isFree(blocks.get(pos.above()));
    }

    private static boolean isFree(BlockState state) {
        if (state == null || state.is(Blocks.JIGSAW)) return false;
        if (state.is(Blocks.STRUCTURE_BLOCK)) return true; // data markers become air
        return state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty() && state.getFluidState().isEmpty();
    }

    /** Creates an adult, unemployed, persistent villager standing on {@code pos} and adds it to the level. */
    public static Villager spawn(WorldGenLevel level, BlockPos pos, float yaw) {
        Villager villager = EntityTypes.VILLAGER.create(level.getLevel(), EntitySpawnReason.STRUCTURE);
        if (villager == null) return null;
        villager.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, yaw, 0f);
        // sets the biome villager type; the group data keeps it an adult
        villager.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), EntitySpawnReason.STRUCTURE, new AgeableMob.AgeableMobGroupData(false));
        villager.setVillagerData(villager.getVillagerData().withProfession(level.registryAccess(), VillagerProfession.NONE));
        villager.setPersistenceRequired();
        villager.addTag(TAG);
        level.addFreshEntityWithPassengers(villager);
        return villager;
    }
}
