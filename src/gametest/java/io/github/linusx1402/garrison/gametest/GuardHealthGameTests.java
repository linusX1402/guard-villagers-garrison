package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.GuardHealth;
import io.github.linusx1402.garrison.model.GuardDuty;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Guard max health: an old guard (base 20) moves to 30 (35 on Hard), scaled, once; and regeneration out of combat. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class GuardHealthGameTests {
    private static final int Z = -160_000;

    private GuardHealthGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "health_old_guard_scaled_once", 60, -90_000, Z, GuardHealthGameTests::scaledOnce);
        M3aArena.register(event, "health_hard_bonus", 60, -92_000, Z, GuardHealthGameTests::hard);
        M3aArena.register(event, "health_keeps_modifiers", 60, -94_000, Z, GuardHealthGameTests::modifiers);
        M3aArena.register(event, "regen_after_delay", 1100, -96_000, Z, GuardHealthGameTests::regen);
        M3aArena.register(event, "regen_not_in_combat", 620, -98_000, Z, GuardHealthGameTests::noRegenInCombat);
    }

    private static Guard oldGuard(M3aArena a, double health) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, true);
        guard.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20.0);
        guard.setHealth((float) health);
        return guard;
    }

    private static void scaledOnce(M3aArena a) {
        a.guarded(() -> {
            Guard guard = oldGuard(a, 10.0);
            GuardHealth.sync(guard);
            a.check(Math.abs(guard.getMaxHealth() - 30f) < 1e-3 && Math.abs(guard.getHealth() - 15f) < 1e-3,
                    "30 / 15, is " + guard.getMaxHealth() + " / " + guard.getHealth());
            GuardHealth.sync(guard);
            GuardHealth.sync(guard);
            a.check(Math.abs(guard.getMaxHealth() - 30f) < 1e-3 && Math.abs(guard.getHealth() - 15f) < 1e-3,
                    "unchanged by repeats, is " + guard.getMaxHealth() + " / " + guard.getHealth());
            a.finish();
        });
    }

    private static void hard(M3aArena a) {
        a.guarded(() -> {
            Difficulty before = a.level.getDifficulty();
            a.level.getServer().setDifficulty(Difficulty.HARD, true);
            a.onRelease(() -> a.level.getServer().setDifficulty(before, true));
            Guard guard = oldGuard(a, 20.0);
            GuardHealth.sync(guard);
            a.check(Math.abs(guard.getMaxHealth() - 35f) < 1e-3 && Math.abs(guard.getHealth() - 35f) < 1e-3,
                    "35 / 35 on Hard, is " + guard.getMaxHealth() + " / " + guard.getHealth());
            a.finish();
        });
    }

    private static void modifiers(M3aArena a) {
        a.guarded(() -> {
            Guard guard = oldGuard(a, 20.0);
            guard.getAttribute(Attributes.MAX_HEALTH).addPermanentModifier(new AttributeModifier(
                    net.minecraft.resources.Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "test_bonus"),
                    10.0, AttributeModifier.Operation.ADD_VALUE));
            guard.setHealth(15f);
            GuardHealth.sync(guard);
            // base 30 + 10 = 40, ratio 15/30 = 0.5 -> 20
            a.check(Math.abs(guard.getMaxHealth() - 40f) < 1e-3 && Math.abs(guard.getHealth() - 20f) < 1e-3,
                    "40 / 20 with the modifier kept, is " + guard.getMaxHealth() + " / " + guard.getHealth());
            a.finish();
        });
    }

    private static void regen(M3aArena a) {
        a.guarded(() -> {
            Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, true);
            guard.setHealth(5f);
            GuardHealth.touch(guard);
            // Before 30 s only the base mod's own heal (1 per 10 s) may have run.
            a.later(500, () -> a.check(guard.getHealth() <= 5f + 3f, "no extra healing before the delay, health " + guard.getHealth()));
            a.later(620, () -> {
                float start = guard.getHealth();
                // Over the next 20 s: 1 per 2 s = 10, plus the base mod's 2.
                a.later(400, () -> {
                    float gained = guard.getHealth() - start;
                    a.check(gained >= 9f && gained <= 14f, "about 1 health per 2 s after the delay, gained " + gained + " in 20 s");
                    a.finish();
                });
            });
        });
    }

    private static void noRegenInCombat(M3aArena a) {
        a.guarded(() -> {
            Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, true);
            Zombie zombie = EntityTypes.ZOMBIE.create(a.level, EntitySpawnReason.COMMAND);
            zombie.setPos(a.ground(8, 0).getX() + 0.5, a.ground(8, 0).getY(), a.ground(8, 0).getZ() + 0.5);
            zombie.setNoAi(true);
            zombie.setPersistenceRequired();
            a.level.addFreshEntity(zombie);
            a.track(zombie);
            guard.setHealth(5f);
            guard.setTarget(zombie);
            GuardHealth.touch(guard);
            a.later(560, () -> {
                // Only the base mod's own heal (1 per 10 s) may have run.
                a.check(guard.getHealth() <= 5f + 2f, "no extra healing in combat, health " + guard.getHealth());
                a.finish();
            });
        });
    }
}
