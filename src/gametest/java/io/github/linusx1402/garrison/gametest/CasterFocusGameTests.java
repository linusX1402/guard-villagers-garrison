package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.CasterFocus;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Caster focus: who goes for a witch or evoker, the pause for a close hitter, and the claim's life cycle. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class CasterFocusGameTests {
    private static final int Z = -800_000;

    private CasterFocusGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "caster_ranged_guard_targets_witch", 120, 0, Z, a -> ranged(a, EntityTypes.WITCH));
        M3aArena.register(event, "caster_evoker_works_the_same", 120, 2_000, Z, a -> ranged(a, EntityTypes.EVOKER));
        M3aArena.register(event, "caster_two_guards_one_focuses", 120, 4_000, Z, CasterFocusGameTests::twoGuards);
        M3aArena.register(event, "caster_six_guards_two_focus", 120, 6_000, Z, CasterFocusGameTests::sixGuards);
        M3aArena.register(event, "caster_melee_far_no_near_yes", 120, 8_000, Z, CasterFocusGameTests::meleeRange);
        M3aArena.register(event, "caster_close_hitter_pauses_then_returns", 260, 10_000, Z, CasterFocusGameTests::pause);
        M3aArena.register(event, "caster_far_arrow_keeps_focus", 120, 12_000, Z, CasterFocusGameTests::farArrow);
        M3aArena.register(event, "caster_claim_freed_when_caster_dies", 120, 14_000, Z, CasterFocusGameTests::casterDies);
        M3aArena.register(event, "caster_focus_survives_a_comrades_arrow", 120, 15_000, Z, CasterFocusGameTests::comradesArrow);
        M3aArena.register(event, "caster_config_off_none", 120, 16_000, Z, CasterFocusGameTests::configOff);
        M3aArena.register(event, "caster_lone_guard_none", 120, 18_000, Z, CasterFocusGameTests::lone);
    }

    private static Settlement settlement(M3aArena a) {
        Settlement s = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.ground(0, 0));
        a.onRelease(() -> a.data().removeSettlement(s.id()));
        return s;
    }

    private static Guard guard(M3aArena a, Settlement s, int x, int z, boolean bow) {
        GuardDuty duty = HelpingGameTests.duty(a, s, GuardRole.HOME);
        Guard g = a.guard(a.ground(x, z), duty, false);
        g.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(bow ? Items.BOW : Items.IRON_SWORD));
        return g;
    }

    private static Mob mob(M3aArena a, EntityType<? extends Mob> type, int x, int z) {
        Mob m = type.create(a.level, EntitySpawnReason.COMMAND);
        BlockPos p = a.ground(x, z);
        m.setPos(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
        m.setNoAi(true);
        m.setPersistenceRequired();
        a.level.addFreshEntity(m);
        a.track(m);
        return m;
    }

    private static int focusing(List<Guard> guards, LivingEntity caster) {
        return (int) guards.stream().filter(g -> g.getTarget() == caster).count();
    }

    private static void ranged(M3aArena a, EntityType<? extends Mob> type) {
        Settlement s = settlement(a);
        Guard g1 = guard(a, s, 0, 0, true);
        Guard g2 = guard(a, s, 2, 0, true);
        Mob caster = mob(a, type, 10, 0);
        Mob pillager = mob(a, EntityTypes.PILLAGER, 8, 3);
        g1.setTarget(pillager);
        g2.setTarget(pillager);
        a.later(60, () -> {
            a.check(focusing(List.of(g1, g2), caster) == 1, "exactly one of two ranged guards focuses the caster");
            a.finish();
        });
    }

    private static void twoGuards(M3aArena a) {
        ranged(a, EntityTypes.WITCH);
    }

    private static void sixGuards(M3aArena a) {
        Settlement s = settlement(a);
        List<Guard> guards = new ArrayList<>();
        for (int i = 0; i < 6; i++) guards.add(guard(a, s, i, 0, true));
        Mob witch = mob(a, EntityTypes.WITCH, 10, 0);
        Mob pillager = mob(a, EntityTypes.PILLAGER, 8, 3);
        guards.forEach(g -> g.setTarget(pillager));
        a.later(60, () -> {
            a.check(focusing(guards, witch) == 2, "6 guards give two focusers on one witch, got " + focusing(guards, witch));
            a.finish();
        });
    }

    private static void meleeRange(M3aArena a) {
        Settlement s = settlement(a);
        Guard far = guard(a, s, 0, 0, false);
        Guard near = guard(a, s, 0, 6, false);
        Mob witch = mob(a, EntityTypes.WITCH, 0, 12);
        Mob pillager = mob(a, EntityTypes.PILLAGER, 3, 3);
        far.setTarget(pillager);
        near.setTarget(pillager);
        a.later(60, () -> {
            a.check(far.getTarget() != witch, "a melee guard 12 blocks away does not go for the witch");
            a.check(near.getTarget() == witch, "a melee guard 6 blocks away does");
            a.finish();
        });
    }

    private static void pause(M3aArena a) {
        Settlement s = settlement(a);
        Guard g1 = guard(a, s, 0, 0, true);
        Guard g2 = guard(a, s, 2, 0, true);
        Mob witch = mob(a, EntityTypes.WITCH, 10, 0);
        Mob pillager = mob(a, EntityTypes.PILLAGER, 8, 3);
        for (Mob m : new Mob[] {witch, pillager}) { // neither may be shot dead before the test is over
            m.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(1000.0);
            m.setHealth(1000.0F);
        }
        g1.setTarget(pillager);
        g2.setTarget(pillager);
        a.later(50, () -> {
            Guard focuser = g1.getTarget() == witch ? g1 : g2;
            a.check(focuser.getTarget() == witch, "one guard focuses before the hit");
            Mob hitter = mob(a, EntityTypes.PILLAGER, 0, 2);
            hitter.setPos(focuser.getX(), focuser.getY(), focuser.getZ() + 1.5); // bow guards move about: next to where it is now
            focuser.setLastHurtByMob(hitter);
            focuser.setTarget(hitter);
            a.later(10, () -> {
                a.check(focuser.getTarget() == hitter, "a close hitter pauses the focus");
                hitter.discard();
                a.later(120, () -> {
                    // The other guard may have taken the witch over meanwhile.
                    a.check(g1.getTarget() == witch || g2.getTarget() == witch, "one guard is on the witch again afterwards, target " + focuser.getTarget()
                            + ", witch alive " + witch.isAlive() + ", sees it " + focuser.hasLineOfSight(witch) + ", at " + focuser.position().subtract(witch.position())
                            + ", other guard " + (focuser == g1 ? g2 : g1).getTarget());
                    a.finish();
                });
            });
        });
    }

    private static void farArrow(M3aArena a) {
        Settlement s = settlement(a);
        Guard g1 = guard(a, s, 0, 0, true);
        Guard g2 = guard(a, s, 2, 0, true);
        Mob witch = mob(a, EntityTypes.WITCH, 10, 0);
        Mob pillager = mob(a, EntityTypes.PILLAGER, 8, 3);
        g1.setTarget(pillager);
        g2.setTarget(pillager);
        a.later(50, () -> {
            Guard focuser = g1.getTarget() == witch ? g1 : g2;
            Mob skeleton = mob(a, EntityTypes.SKELETON, (int) (focuser.getX() - a.corner.getX()), -15);
            focuser.setLastHurtByMob(skeleton);
            focuser.setTarget(skeleton);
            a.later(10, () -> {
                a.check(focuser.getTarget() == witch, "an arrow from 15 blocks does not end the focus");
                a.finish();
            });
        });
    }

    /** A stray arrow of the other guard must not pause the focus: it is no enemy. */
    private static void comradesArrow(M3aArena a) {
        Settlement s = settlement(a);
        Guard g1 = guard(a, s, 0, 0, true);
        Guard g2 = guard(a, s, 2, 0, true);
        Mob witch = mob(a, EntityTypes.WITCH, 10, 0);
        Mob pillager = mob(a, EntityTypes.PILLAGER, 8, 3);
        g1.setTarget(pillager);
        g2.setTarget(pillager);
        a.later(25, () -> {
            Guard focuser = CasterFocus.holds(g1) ? g1 : g2;
            Guard other = focuser == g1 ? g2 : g1;
            a.check(CasterFocus.holds(focuser), "a claim is held");
            focuser.setLastHurtByMob(other);
            a.later(3, () -> {
                a.check(CasterFocus.holds(focuser), "the claim is still held after a comrade's arrow");
                a.check(focuser.getTarget() == witch, "the witch is still the target");
                a.finish();
            });
        });
    }

    private static void casterDies(M3aArena a) {
        Settlement s = settlement(a);
        Guard g1 = guard(a, s, 0, 0, true);
        Guard g2 = guard(a, s, 2, 0, true);
        Mob witch = mob(a, EntityTypes.WITCH, 10, 0);
        Mob pillager = mob(a, EntityTypes.PILLAGER, 8, 3);
        g1.setTarget(pillager);
        g2.setTarget(pillager);
        a.later(50, () -> {
            a.check(CasterFocus.holds(g1) || CasterFocus.holds(g2), "a claim is held");
            witch.kill(a.level);
            a.later(40, () -> {
                a.check(!CasterFocus.holds(g1) && !CasterFocus.holds(g2), "the claim is freed when the witch dies");
                a.finish();
            });
        });
    }

    private static void configOff(M3aArena a) {
        GarrisonConfig.CASTER_FOCUS.set(false);
        a.onRelease(() -> GarrisonConfig.CASTER_FOCUS.set(true));
        Settlement s = settlement(a);
        Guard g1 = guard(a, s, 0, 0, true);
        Guard g2 = guard(a, s, 2, 0, true);
        Mob witch = mob(a, EntityTypes.WITCH, 10, 0);
        Mob pillager = mob(a, EntityTypes.PILLAGER, 8, 3);
        g1.setTarget(pillager);
        g2.setTarget(pillager);
        a.later(60, () -> {
            a.check(focusing(List.of(g1, g2), witch) == 0, "with the config off nobody focuses");
            a.finish();
        });
    }

    private static void lone(M3aArena a) {
        Settlement s = settlement(a);
        Guard g = guard(a, s, 0, 0, true);
        Mob witch = mob(a, EntityTypes.WITCH, 10, 0);
        Mob pillager = mob(a, EntityTypes.PILLAGER, 8, 3);
        g.setTarget(pillager);
        a.later(60, () -> {
            a.check(g.getTarget() != witch, "a lone guard gets no special rule");
            a.finish();
        });
    }
}
