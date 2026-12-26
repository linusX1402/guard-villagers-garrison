package io.github.linusx1402.garrison.ai;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Replaces the base mod's door goal. Why: that goal closed the door behind a guard whoever stood in the doorway, so
 * two guards passing a door in opposite directions shut it on each other again and again. It also only opened a door
 * when another mob was already coming through. This one opens the door it walks through, and closes it only once no
 * friendly mob is at the door or about to walk through it.
 */
public final class GuardDoorGoal extends OpenDoorGoal {
    /** Anyone this close to the door (blocks) is still passing through. */
    private static final double DOORWAY = 2.5;
    /** Mobs this far away may be heading for the door on their path. */
    private static final double APPROACH = 8.0;
    /** How many upcoming path nodes count as "about to walk through". */
    private static final int LOOKAHEAD = 4;

    public GuardDoorGoal(Guard guard) {
        super(guard, true);
    }

    /** A rider does not open doors: the mounted path check keeps routes clear of them. */
    @Override
    public boolean canUse() {
        return !(mob instanceof Guard guard && Mounts.ridesOwnMount(guard)) && super.canUse();
    }

    @Override
    public void stop() {
        // Left open: the last one through closes it.
        if (!othersPassing()) super.stop();
    }

    private boolean othersPassing() {
        AABB near = new AABB(doorPos).inflate(DOORWAY);
        if (!mob.level().getEntitiesOfClass(LivingEntity.class, near, this::friendly).isEmpty()) return true;
        AABB around = new AABB(doorPos).inflate(APPROACH);
        return !mob.level().getEntitiesOfClass(Mob.class, around, m -> friendly(m) && pathCrosses(m, doorPos)).isEmpty();
    }

    private boolean friendly(LivingEntity entity) {
        return entity != mob && entity.isAlive() && !(entity instanceof Enemy) && (entity instanceof Mob || entity instanceof Player);
    }

    private static boolean pathCrosses(Mob mob, BlockPos door) {
        Path path = mob.getNavigation().getPath();
        if (path == null || path.isDone()) return false;
        int end = Math.min(path.getNodeCount(), path.getNextNodeIndex() + LOOKAHEAD);
        for (int i = Math.max(0, path.getNextNodeIndex() - 1); i < end; i++) {
            BlockPos node = path.getNodePos(i);
            if (node.getX() == door.getX() && node.getZ() == door.getZ() && Math.abs(node.getY() - door.getY()) <= 1) return true;
        }
        return false;
    }
}
