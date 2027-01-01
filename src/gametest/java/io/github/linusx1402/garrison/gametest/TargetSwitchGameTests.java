package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.AttackerLog;
import io.github.linusx1402.garrison.ai.RetreatState;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Settlement;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Target switching (s3): the switching goal, the hit takeover veto, vexes and the config switch. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class TargetSwitchGameTests {
    private static final int Z = -520_000;
    private static int slot;

    private TargetSwitchGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        reg(event, "target_ranged_switches_to_closer_attacker", 140, TargetSwitchGameTests::rangedSwitches);
        reg(event, "target_ranged_switches_when_hit", 140, TargetSwitchGameTests::rangedHit);
        reg(event, "target_melee_keeps_reachable_target_when_hit", 140, TargetSwitchGameTests::meleeKeeps);
        reg(event, "target_melee_switches_when_out_of_reach", 160, TargetSwitchGameTests::meleeSwitches);
        reg(event, "target_switching_off_in_config", 140, TargetSwitchGameTests::off);
        reg(event, "target_retreating_guard_unchanged", 120, TargetSwitchGameTests::retreating);
        reg(event, "target_vex_hit_keeps_pillager", 160, TargetSwitchGameTests::vexKeepsPillager);
        reg(event, "target_vex_alone_is_fought", 160, TargetSwitchGameTests::vexAlone);
        reg(event, "target_bow_keeps_draw_when_hit", 160, TargetSwitchGameTests::bowKeepsDraw);
    }

    private static void reg(RegisterGameTestsEvent event, String name, int ticks, Consumer<M3aArena> body) {
        M3aArena.register(event, name, ticks, -2_000 * slot++, Z, body);
    }

    private static Guard guard(M3aArena a, ItemStack weapon, boolean still) {
        return guard(a, weapon, still, false);
    }

    private static Guard guard(M3aArena a, ItemStack weapon, boolean still, boolean natural) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = a.guard(a.ground(0, 0), HelpingGameTests.duty(a, s, GuardRole.HOME), false);
        guard.setItemSlot(EquipmentSlot.MAINHAND, weapon);
        // The base mod's nearest-enemy goal would pick the nearest enemy at once and mask what the tests look at.
        if (!natural) guard.targetSelector.removeAllGoals(g -> g instanceof net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal);
        if (still) guard.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        return guard;
    }

    private static Mob foe(M3aArena a, EntityType<? extends Mob> type, int x, int z, float health) {
        Mob mob = type.create(a.level, EntitySpawnReason.COMMAND);
        BlockPos p = a.ground(x, z);
        mob.setPos(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
        mob.setNoAi(true);
        mob.setPersistenceRequired();
        mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(health);
        mob.setHealth(health);
        a.level.addFreshEntity(mob);
        a.track(mob);
        return mob;
    }

    private static void hit(M3aArena a, Guard guard, Mob by) {
        guard.hurtServer(a.level, a.level.damageSources().mobAttack(by), 1f);
    }

    /** Runs {@code check} on each tick from {@code from} to {@code to}. */
    private static void each(M3aArena a, int from, int to, Consumer<Integer> check) {
        for (int t = from; t <= to; t++) {
            int tick = t;
            a.later(t, () -> check.accept(tick));
        }
    }

    private static void rangedSwitches(M3aArena a) {
        Guard guard = guard(a, new ItemStack(Items.BOW), true);
        Mob far = foe(a, EntityTypes.ZOMBIE, 12, 0, 200);
        Mob near = foe(a, EntityTypes.ZOMBIE, 3, 0, 200);
        a.later(2, () -> {
            guard.setTarget(far);
            AttackerLog.record(guard, near);
        });
        a.later(30, () -> a.check(guard.getTarget() == far, "held 40 ticks first, target=" + guard.getTarget() + " vis=" + guard.hasLineOfSight(far)));
        a.later(100, () -> {
            a.check(guard.getTarget() == near, "the bow guard moved to the enemy that hit it from 3 blocks");
            a.finish();
        });
    }

    private static void rangedHit(M3aArena a) {
        Guard guard = guard(a, new ItemStack(Items.BOW), true);
        Mob far = foe(a, EntityTypes.ZOMBIE, 12, 0, 200);
        Mob near = foe(a, EntityTypes.ZOMBIE, 3, 0, 200);
        a.later(2, () -> guard.setTarget(far));
        a.later(50, () -> hit(a, guard, near));
        a.later(110, () -> {
            a.check(guard.getTarget() == near, "hit by a close enemy after the hold time: the bow guard switches");
            a.finish();
        });
    }

    private static void meleeKeeps(M3aArena a) {
        Guard guard = guard(a, new ItemStack(Items.IRON_SWORD), false);
        Mob mine = foe(a, EntityTypes.ZOMBIE, 2, 0, 400);
        Mob other = foe(a, EntityTypes.ZOMBIE, -3, 0, 400);
        a.later(2, () -> guard.setTarget(mine));
        a.later(50, () -> hit(a, guard, other));
        each(a, 50, 110, t -> a.check(guard.getTarget() == mine, "melee keeps target (tick " + t + ") now=" + guard.getTarget() + " ts=" + guard.getLastHurtByMobTimestamp() + " tc=" + guard.tickCount));
        a.later(112, a::finish);
    }

    private static void meleeSwitches(M3aArena a) {
        Guard guard = guard(a, new ItemStack(Items.IRON_SWORD), true);
        Mob far = foe(a, EntityTypes.ZOMBIE, 8, 0, 400);
        Mob near = foe(a, EntityTypes.ZOMBIE, 2, 0, 400);
        a.later(2, () -> guard.setTarget(far));
        a.later(50, () -> hit(a, guard, near));
        a.later(130, () -> {
            a.check(guard.getTarget() == near, "target out of reach and another enemy hits: melee guard switches");
            a.finish();
        });
    }

    private static void off(M3aArena a) {
        GarrisonConfig.TARGET_SWITCHING.set(false);
        a.onRelease(() -> GarrisonConfig.TARGET_SWITCHING.set(true));
        Guard guard = guard(a, new ItemStack(Items.BOW), true);
        Mob far = foe(a, EntityTypes.ZOMBIE, 12, 0, 200);
        Mob near = foe(a, EntityTypes.ZOMBIE, 3, 0, 200);
        a.later(2, () -> {
            guard.setTarget(far);
            AttackerLog.record(guard, near);
        });
        a.later(120, () -> {
            a.check(guard.getTarget() == far, "switching off: the target stays");
            a.finish();
        });
    }

    private static void retreating(M3aArena a) {
        Guard guard = guard(a, new ItemStack(Items.BOW), false);
        guard.setHealth(guard.getMaxHealth() * 0.2F);
        Mob foe = foe(a, EntityTypes.ZOMBIE, 6, 0, 200);
        a.later(2, () -> guard.setTarget(foe));
        a.later(10, () -> AttackerLog.record(guard, foe));
        each(a, 20, 100, t -> {
            a.check(RetreatState.isRetreating(guard), "the guard retreats");
            a.check(guard.getTarget() == null, "a retreating guard gets no target back (tick " + t + ")");
        });
        a.later(102, a::finish);
    }

    private static void vexKeepsPillager(M3aArena a) {
        Guard guard = guard(a, new ItemStack(Items.IRON_SWORD), false);
        Mob pillager = foe(a, EntityTypes.PILLAGER, 2, 0, 400);
        Mob vex = foe(a, EntityTypes.VEX, -2, 0, 400);
        a.later(2, () -> guard.setTarget(pillager));
        a.later(50, () -> hit(a, guard, vex));
        each(a, 50, 120, t -> a.check(guard.getTarget() == pillager, "the pillager is kept after a vex hit (tick " + t + ")"));
        a.later(122, a::finish);
    }

    private static void vexAlone(M3aArena a) {
        Guard guard = guard(a, new ItemStack(Items.IRON_SWORD), false, true);
        Mob vex = foe(a, EntityTypes.VEX, 4, 0, 400);
        a.later(120, () -> {
            a.check(guard.getTarget() == vex, "a guard alone with a vex fights it");
            a.finish();
        });
    }

    private static void bowKeepsDraw(M3aArena a) {
        Guard guard = guard(a, new ItemStack(Items.BOW), true);
        Mob mine = foe(a, EntityTypes.ZOMBIE, 10, 0, 400);
        Mob other = foe(a, EntityTypes.ZOMBIE, 3, 0, 400);
        a.later(2, () -> guard.setTarget(mine));
        int[] before = {-1};
        each(a, 8, 100, t -> {
            if (before[0] == -1 && guard.isUsingItem() && guard.getTicksUsingItem() >= 5 && guard.getTicksUsingItem() < 15) {
                before[0] = guard.getTicksUsingItem();
                hit(a, guard, other);
            } else if (before[0] > 0) {
                a.check(guard.getTarget() == mine, "the bow target is kept");
                a.check(guard.isUsingItem() && guard.getTicksUsingItem() > before[0], "the draw goes on after the hit");
                before[0] = -2;
            }
        });
        a.later(102, () -> {
            a.check(before[0] == -2, "a draw was seen and checked");
            a.finish();
        });
    }
}
