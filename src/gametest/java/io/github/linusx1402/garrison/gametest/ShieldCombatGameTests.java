package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.GuardDuty;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * A guard with a shield and a sword blocks while a shot is coming and otherwise closes in. The guards here have no AI
 * (their goals are not ticked, so nothing changes the target behind the test's back); the shield goal's own decision is
 * asked directly, as {@link CrossbowReloadGameTests} does for the reload goal.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class ShieldCombatGameTests {
    private static final int Z = -150_000;

    private ShieldCombatGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "shield_raises_vs_drawn_bow", 100, -90_000, Z, ShieldCombatGameTests::raisesVsDrawnBow);
        M3aArena.register(event, "shield_replaces_lowered_spear", 100, -101_000, Z, ShieldCombatGameTests::replacesSpear);
        M3aArena.register(event, "shield_stays_down_for_spear_vs_zombie", 100, -103_000, Z, ShieldCombatGameTests::spearVsZombie);
        M3aArena.register(event, "shield_down_without_shot", 100, -92_000, Z, ShieldCombatGameTests::downWithoutShot);
        M3aArena.register(event, "shield_blocks_shooter_that_is_not_target", 100, -94_000, Z, ShieldCombatGameTests::otherShooter);
        M3aArena.register(event, "shield_blocks_incoming_arrow", 100, -96_000, Z, ShieldCombatGameTests::incomingArrow);
        M3aArena.register(event, "shield_never_vs_witch", 100, -99_000, Z, ShieldCombatGameTests::witchNeverBlocked);
        M3aArena.register(event, "shield_guard_reaches_and_hits_archer", 400, -98_000, Z, ShieldCombatGameTests::hitsArcher);
    }

    private static Guard shieldGuard(M3aArena a, boolean noAi) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, noAi);
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        guard.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        return guard;
    }

    private static Mob skeleton(M3aArena a, Guard guard, int dx, boolean draw) {
        Mob s = EntityTypes.SKELETON.create(a.level, EntitySpawnReason.COMMAND);
        BlockPos at = a.ground(dx, 0);
        s.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        s.setNoAi(true);
        s.setPersistenceRequired();
        s.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
        a.level.addFreshEntity(s);
        a.track(s);
        if (draw) s.startUsingItem(InteractionHand.MAIN_HAND);
        return s;
    }

    private static Goal shieldGoal(M3aArena a, Guard guard) {
        Goal goal = guard.goalSelector.getAvailableGoals().stream().map(g -> g.getGoal())
                .filter(g -> g.getClass().getSimpleName().equals("RaiseShieldGoal")).findFirst().orElse(null);
        a.check(goal != null, "the shield goal is registered");
        return goal;
    }

    private static void raisesVsDrawnBow(M3aArena a) {
        Guard guard = shieldGuard(a, true);
        Mob s = skeleton(a, guard, 8, true);
        Goal goal = shieldGoal(a, guard);
        guard.setTarget(s);
        a.later(10, () -> {
            a.check(s.isUsingItem(), "the skeleton keeps drawing");
            a.check(goal.canUse(), "shield goes up while the bow is drawn at 8 blocks");
            a.finish();
        });
    }

    /** At 3 blocks the base mod would block; a spear guard keeps charging, a sword guard still blocks. */
    private static void spearVsZombie(M3aArena a) {
        Guard guard = shieldGuard(a, true);
        Mob zombie = EntityTypes.ZOMBIE.create(a.level, EntitySpawnReason.COMMAND);
        BlockPos zp = a.ground(3, 0);
        zombie.setPos(zp.getX() + 0.5, zp.getY(), zp.getZ() + 0.5);
        zombie.setNoAi(true);
        zombie.setPersistenceRequired();
        a.level.addFreshEntity(zombie);
        a.track(zombie);
        Goal shield = shieldGoal(a, guard);
        guard.setTarget(zombie);
        a.later(5, () -> {
            a.check(shield.canUse(), "control: a sword guard blocks at 3 blocks");
            guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SPEAR));
            a.check(!shield.canUse(), "a spear guard doesn't");
            a.finish();
        });
    }

    /** A lowered spear gives way to the shield when a shot comes, and the shield stays up when the spear goal ends. */
    private static void replacesSpear(M3aArena a) {
        Guard guard = shieldGuard(a, true);
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SPEAR));
        Mob s = skeleton(a, guard, 8, false);
        Goal shield = shieldGoal(a, guard);
        Goal spear = guard.goalSelector.getAvailableGoals().stream().map(g -> g.getGoal())
                .filter(g -> g instanceof io.github.linusx1402.garrison.ai.GuardSpearGoal).findFirst().orElseThrow();
        guard.setTarget(s);
        guard.startUsingItem(InteractionHand.MAIN_HAND);
        a.later(5, () -> {
            a.check(!shield.canUse(), "no shot yet: no shield");
            a.check(guard.getUsedItemHand() == InteractionHand.MAIN_HAND && guard.isUsingItem(), "the spear stays lowered");
            s.startUsingItem(InteractionHand.MAIN_HAND);
        });
        a.later(20, () -> {
            a.check(shield.canUse(), "the shield is wanted while the bow is drawn");
            a.check(guard.isUsingItem() && guard.getUseItem().is(Items.SHIELD), "the shield replaces the lowered spear");
            a.check(!spear.canContinueToUse(), "the charge yields");
            spear.stop();
            a.check(guard.isUsingItem() && guard.getUseItem().is(Items.SHIELD), "the shield stays up when the spear goal ends");
            a.finish();
        });
    }

    /** A witch as target (at 3 blocks, where the base mod would block) never makes the guard raise the shield. */
    private static void witchNeverBlocked(M3aArena a) {
        Guard guard = shieldGuard(a, true);
        Mob w = EntityTypes.WITCH.create(a.level, EntitySpawnReason.COMMAND);
        BlockPos at = a.ground(3, 0);
        w.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        w.setNoAi(true);
        w.setPersistenceRequired();
        a.level.addFreshEntity(w);
        a.track(w);
        Goal goal = shieldGoal(a, guard);
        guard.setTarget(w);
        int[] blocked = {0};
        for (int t = 1; t <= 40; t += 3) {
            a.later(t, () -> {
                if (goal.canUse() || guard.isBlocking()) blocked[0]++;
            });
        }
        a.later(45, () -> {
            a.check(blocked[0] == 0, "no shield against a witch (raised " + blocked[0] + " times)");
            a.finish();
        });
    }

    /** At 3 blocks the base mod would block (distance <= 4); with an archer and no shot the guard stays down and strikes. */
    private static void downWithoutShot(M3aArena a) {
        Guard guard = shieldGuard(a, true);
        Mob s = skeleton(a, guard, 3, false);
        Goal goal = shieldGoal(a, guard);
        guard.setTarget(s);
        a.later(5, () -> {
            for (int i = 0; i < 3; i++) a.check(!goal.canUse(), "no shot coming, no shield (call " + i + ")");
            a.finish();
        });
    }

    private static void otherShooter(M3aArena a) {
        Guard guard = shieldGuard(a, true);
        Mob zombie = EntityTypes.ZOMBIE.create(a.level, EntitySpawnReason.COMMAND);
        BlockPos zp = a.ground(-10, 0);
        zombie.setPos(zp.getX() + 0.5, zp.getY(), zp.getZ() + 0.5);
        zombie.setNoAi(true);
        zombie.setPersistenceRequired();
        a.level.addFreshEntity(zombie);
        a.track(zombie);
        Mob s = skeleton(a, guard, 10, true);
        s.setTarget(guard);
        Goal goal = shieldGoal(a, guard);
        guard.setTarget(zombie);
        a.later(10, () -> {
            a.check(goal.canUse(), "shield goes up for a shooter that is not the target");
            a.finish();
        });
    }

    private static void incomingArrow(M3aArena a) {
        Guard guard = shieldGuard(a, true);
        Mob zombie = EntityTypes.ZOMBIE.create(a.level, EntitySpawnReason.COMMAND);
        BlockPos zp = a.ground(-6, 0);
        zombie.setPos(zp.getX() + 0.5, zp.getY(), zp.getZ() + 0.5);
        zombie.setNoAi(true);
        zombie.setPersistenceRequired();
        a.level.addFreshEntity(zombie);
        a.track(zombie);
        Goal goal = shieldGoal(a, guard);
        guard.setTarget(zombie);
        a.later(2, () -> {
            a.check(!goal.canUse(), "a zombie target alone: base result, no shield at 6 blocks");
            Arrow arrow = EntityTypes.ARROW.create(a.level, EntitySpawnReason.COMMAND);
            arrow.setNoGravity(true);
            arrow.setPos(guard.getX() + 8, guard.getY() + 1.0, guard.getZ());
            arrow.setDeltaMovement(-1.0, 0, 0);
            a.level.addFreshEntity(arrow);
            a.track(arrow);
            a.later(2, () -> {
                a.check(goal.canUse(), "shield goes up for an arrow arriving within a few ticks");
                a.finish();
            });
        });
    }

    private static void hitsArcher(M3aArena a) {
        Guard guard = shieldGuard(a, false);
        Mob s = skeleton(a, guard, 8, false);
        s.setHealth(s.getMaxHealth());
        guard.setTarget(s);
        a.later(350, () -> {
            a.check(!s.isAlive() || s.getHealth() < s.getMaxHealth(), "the guard reached the archer and hit it");
            a.finish();
        });
    }
}
