package io.github.linusx1402.garrison.worldgen;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.rules.MountKind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * The mobs of the village stable. Its jigsaws place the one-block pieces {@code village/common/spawn/horse} and
 * {@code .../mounted_guard} through the pools {@code village/common/horses} and {@code .../mounted_guards}; a template can
 * only hold fixed data, so what spawns there is decided here. With {@code stableGuardMounted} off, the guard is an ordinary
 * building guard on foot.
 *
 * <p>The piece is the single cell the mob stands in, so it lies in exactly one chunk: the mob is only spawned in the call
 * whose chunk contains it, and therefore exists once. The template's jigsaw has its top to the south, so the rotated south
 * is the way the mob faces. Runs on worldgen threads: nothing outside {@code chunkBB} is read or written.
 */
public final class StableSpawns {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final Identifier HORSE = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "village/common/spawn/horse");
    public static final Identifier MOUNTED_GUARD =
            Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "village/common/spawn/mounted_guard");

    private StableSpawns() {}

    public static void afterPlace(SinglePoolElement element, Identifier template, StructureTemplateManager templates,
            WorldGenLevel level, BlockPos position, Rotation rotation, BoundingBox chunkBB) {
        boolean horse = HORSE.equals(template);
        if (!horse && !MOUNTED_GUARD.equals(template) || !chunkBB.isInside(position)) return;
        try {
            Vec3 pos = Vec3.atBottomCenterOf(position);
            float yaw = rotation.rotate(Direction.SOUTH).toYRot();
            RandomSource random = RandomSource.create(position.asLong() ^ level.getSeed());
            if (horse) spawnHorse(level, position, pos, yaw);
            else if (!GarrisonConfig.STABLE_GUARD_MOUNTED.get()) GuardSpawns.spawn(level, position, random, true);
            else GuardSpawns.spawnMountedGuard(level, pos, yaw, MountKind.HORSE, random);
        } catch (RuntimeException e) {
            // never break world generation over a stable
            LOGGER.error("Could not spawn the stable mob of {} at {}", template, position, e);
        }
    }

    /** A wild horse like a vanilla village's: a player has to tame and saddle it before a guard can use it. */
    private static void spawnHorse(WorldGenLevel level, BlockPos cell, Vec3 pos, float yaw) {
        Horse horse = EntityTypes.HORSE.create(level.getLevel(), EntitySpawnReason.STRUCTURE);
        if (horse == null) {
            LOGGER.warn("Could not create a stable horse at {}", cell);
            return;
        }
        horse.snapTo(pos.x, pos.y, pos.z, yaw, 0f);
        horse.finalizeSpawn(level, level.getCurrentDifficultyAt(cell), EntitySpawnReason.STRUCTURE, null);
        horse.setAge(0);
        horse.setPersistenceRequired();
        horse.setYHeadRot(yaw);
        horse.setYBodyRot(yaw);
        level.addFreshEntity(horse);
    }
}
