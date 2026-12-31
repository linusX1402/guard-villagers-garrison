package io.github.linusx1402.garrison.ai;

import java.util.EnumSet;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * The blow of a goat horn before a serious fight: the guard stands, faces the enemy, blows (the horn shows in its hand when
 * it comes from the pouch, through {@link MainHandMeal}) and after {@link HornRules#BLOW_TICKS} takes the target.
 */
public final class HornGoal extends Goal {
    private final Guard guard;
    private boolean swapped;
    private int hurtAtStart;

    public HornGoal(Guard guard) {
        this.guard = guard;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    private @Nullable LivingEntity target() {
        UUID id = DutyState.of(guard).hornTarget();
        return id != null && guard.level() instanceof ServerLevel level && level.getEntity(id) instanceof LivingEntity e && e.isAlive() ? e : null;
    }

    @Override
    public boolean canUse() {
        return DutyState.of(guard).hornTarget() != null && target() != null && guard.isAlive();
    }

    @Override
    public boolean canContinueToUse() {
        return canUse() && !RetreatState.isRetreating(guard) && guard.getLastHurtByMobTimestamp() == hurtAtStart;
    }

    @Override
    public void start() {
        LivingEntity target = target();
        if (target == null || !(guard.level() instanceof ServerLevel level)) return;
        guard.getNavigation().stop();
        hurtAtStart = guard.getLastHurtByMobTimestamp();
        // A crossbow guard in the middle of a reload would keep "using" it, and the horn would show for one tick only.
        guard.stopUsingItem();
        int slot = GuardHorns.storeSlot(guard);
        // Only the safe swap of the meals: the weapon is saved while the horn is in the hand, and given back at the end.
        swapped = slot >= 0 && !MainHandMeal.isEating(guard) && MainHandMeal.begin(guard, slot);
        ItemStack horn = swapped ? guard.getMainHandItem() : GuardHorns.find(guard);
        HornCall.blow(level, guard, target, horn);
    }

    @Override
    public void tick() {
        LivingEntity target = target();
        if (target == null) return;
        guard.getNavigation().stop();
        if (guard.getVehicle() instanceof Mob mount) mount.getNavigation().stop();
        guard.getLookControl().setLookAt(target, 30.0F, 30.0F);
        DutyState state = DutyState.of(guard);
        long now = guard.level().getGameTime();
        if (now - state.hornStart() < HornRules.BLOW_TICKS) return;
        state.hornDone(target.getUUID(), now + 200);
        state.endHorn();
        giveBack();
        guard.setTarget(target);
    }

    @Override
    public void stop() {
        DutyState.of(guard).endHorn();
        giveBack();
    }

    private void giveBack() {
        if (swapped) MainHandMeal.end(guard);
        swapped = false;
    }
}
