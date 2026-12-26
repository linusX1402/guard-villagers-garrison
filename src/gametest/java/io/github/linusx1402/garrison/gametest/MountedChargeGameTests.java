package io.github.linusx1402.garrison.gametest;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import org.slf4j.Logger;
import tallestegg.guardvillagers.common.entities.Guard;

/** Speed of a mounted guard (a goal modifier of 1.0 is what a player gets riding the horse) and the mounted spear charge. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class MountedChargeGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();

    private MountedChargeGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        GameTestArena.register(event, "mounted_ground_speed", 1500, MountedChargeGameTests::groundSpeed);
        GameTestArena.register(event, "mounted_spear_hits_level", 900, a -> hit(a, false, false));
        GameTestArena.register(event, "mounted_spear_hits_lower", 900, a -> hit(a, true, false));
        GameTestArena.register(event, "mounted_spear_hits_baby", 900, a -> hit(a, false, true));
        GameTestArena.register(event, "mounted_spear_charges_vindicator_home", 1400, a -> chargesFastEnemy(a, GuardRole.HOME));
        GameTestArena.register(event, "mounted_spear_charges_vindicator_stay", 1400, a -> chargesFastEnemy(a, GuardRole.STAY));
        GameTestArena.register(event, "mounted_archer_bow_home", 1200, a -> archerKeepsDistance(a, Items.BOW, GuardRole.HOME));
        GameTestArena.register(event, "mounted_archer_crossbow_home", 1200, a -> archerKeepsDistance(a, Items.CROSSBOW, GuardRole.HOME));
        GameTestArena.register(event, "mounted_archer_crossbow_stay", 1200, a -> archerKeepsDistance(a, Items.CROSSBOW, GuardRole.STAY));
        GameTestArena.register(event, "mounted_spear_jabs_then_charges", 500, MountedChargeGameTests::jabsThenCharges);
        GameTestArena.register(event, "mounted_spear_keeps_chaser", 1400, MountedChargeGameTests::chased);
        GameTestArena.register(event, "mounted_spear_keeps_charging_home", 1100, a -> keepsCharging(a, a.home(a.centre)));
        GameTestArena.register(event, "mounted_spear_keeps_charging_stay", 1100, a -> keepsCharging(a, a.home(a.centre).withRole(GuardRole.STAY)));
        GameTestArena.register(event, "mounted_spear_keeps_charging_stray", 1100, a -> keepsCharging(a, GuardDuty.UNASSIGNED));
    }

    private static Guard rider(GameTestArena a, BlockPos at, double horseBase, Horse[] horseOut) {
        Guard guard = a.guard(at, a.home(at));
        Horse horse = a.spawn(EntityTypes.HORSE, at, h -> {
            h.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(horseBase);
            h.setTamed(true);
            h.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        });
        guard.setData(ModAttachments.MOUNT, MountLink.EMPTY.withHorse(Optional.of(horse.getUUID())).withWants(true));
        guard.startRiding(horse, true, false);
        Mounts.ensureModifiers(guard);
        horseOut[0] = horse;
        return guard;
    }

    private static void platform(GameTestArena a, int z0, int z1, int raise) {
        for (int x = -12; x <= 12; x++) {
            for (int z = z0; z <= z1; z++) {
                a.level.setBlockAndUpdate(a.at(x, z).below(), Blocks.STONE.defaultBlockState());
                for (int y = 0; y < 5; y++) a.level.setBlockAndUpdate(a.at(x, z).above(y), Blocks.AIR.defaultBlockState());
                for (int y = 0; y < raise; y++) a.level.setBlockAndUpdate(a.at(x, z).above(y), Blocks.STONE.defaultBlockState());
            }
        }
    }

    /** Real ground speed over a long straight run, for several horses and goal modifiers; the duty speeds are a quarter and a third. */
    private static void groundSpeed(GameTestArena a) {
        double[][] cases = {{0.1125, 1.0}, {0.225, 1.0}, {0.3375, 1.0}, {0.225, 0.5}, {0.225, 0.6}};
        platform(a, -60, 60, 0);
        Horse[] h = new Horse[1];
        Guard guard = rider(a, a.at(0, -55), 0.225, h);
        // only the test steers the horse
        guard.goalSelector.removeAllGoals(g -> true);
        int[] phase = {0, 0};
        double[] mark = new double[2];
        double[] results = new double[cases.length];
        a.helper.startSequence().thenExecute(() -> { }).thenWaitUntil(() -> {
            int i = phase[0];
            int t = phase[1]++;
            if (i >= cases.length) return;
            if (t == 0) {
                h[0].getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(cases[i][0]);
                Mounts.ensureModifiers(guard);
                h[0].teleportTo(a.centre.getX() + 0.5, a.centre.getY(), a.centre.getZ() - 55.5);
                h[0].setDeltaMovement(0, 0, 0);
            }
            if (t % 10 == 1) h[0].getNavigation().moveTo(a.centre.getX() + 0.5, a.centre.getY(), a.centre.getZ() + 55.5, cases[i][1]);
            if (t == 60) {
                mark[0] = h[0].getX();
                mark[1] = h[0].getZ();
            }
            if (t == 120) {
                results[i] = Math.hypot(h[0].getX() - mark[0], h[0].getZ() - mark[1]) / 60.0 * 20.0;
                LOGGER.info("S1-MEASURE base {} modifier {} -> {} blocks/s (42.16 * base = {})", cases[i][0], cases[i][1], results[i], 42.16 * cases[i][0]);
                h[0].getNavigation().stop();
                phase[0]++;
                phase[1] = 0;
            }
            a.check(false, "measuring " + i);
        }).thenWaitUntil(() -> a.check(phase[0] >= cases.length, "measured")).thenExecute(() -> {
            for (int i = 0; i < 3; i++) {
                double want = 42.16 * cases[i][0];
                // Measured: a mob's ground speed saturates near 10.5 blocks/s (horse 0.3375 would need 14.2), so the fastest horse is only held to 70%.
                double low = i == 2 ? 0.7 : 0.85;
                double high = i == 2 ? 1.1 : 1.15;
                a.check(results[i] >= low * want && results[i] <= high * want, "horse " + cases[i][0] + " at modifier 1.0: " + results[i] + " blocks/s, a player gets " + want);
            }
            double full = results[1];
            a.check(Math.abs(results[3] / full - 0.25) <= 0.05, "duty walk (0.5) is a quarter of full speed: " + results[3] / full);
            a.check(Math.abs(results[4] / full - 0.36) <= 0.06, "duty travel (0.6) is 36% of full speed: " + results[4] / full);
            a.succeed();
        });
    }

    /**
     * A mounted spear guard charges a stationary 1000-health zombie 18 blocks away and must damage it by its kinetic charge:
     * on the same height, one block lower (the guard's side is a block higher), and a baby.
     */
    private static void hit(GameTestArena a, boolean lower, boolean baby) {
        platform(a, -14, 24, 0);
        if (lower) platform(a, -14, 7, 1);
        Horse[] h = new Horse[1];
        BlockPos start = a.at(0, -10).above(lower ? 1 : 0);
        Guard guard = rider(a, start, 0.225, h);
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SPEAR));
        guard.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        Mob zombie = a.spawn(EntityTypes.ZOMBIE, a.at(0, 12), z -> {
            z.setNoAi(true);
            z.setBaby(baby);
            z.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
            z.setHealth(1000);
        });
        float[] minHealth = {1000};
        double[] maxPitch = {0};
        a.helper.startSequence().thenExecuteFor(700, () -> {
            if (guard.getTarget() != zombie) guard.setTarget(zombie);
            minHealth[0] = Math.min(minHealth[0], zombie.getHealth());
            if (guard.isPassenger()) maxPitch[0] = Math.max(maxPitch[0], Math.abs(guard.getXRot()));
        }).thenExecute(() -> {
            LOGGER.info("S1-MEASURE hit lower={} baby={}: zombie health {} of 1000, eye {} above feet, max pitch {}", lower, baby, minHealth[0],
                    guard.getEyeY() - guard.getY(), maxPitch[0]);
            a.check(minHealth[0] < 1000, "the charge damaged the zombie (lower " + lower + ", baby " + baby + "), health " + minHealth[0]
                    + ", max pitch " + maxPitch[0] + ", eye above the horse's feet " + (guard.getEyeY() - h[0].getY()));
            a.succeed();
        });
    }

    /** A vindicator is nearly as fast as a horse: the guard must still get far enough away to charge it, not only jab it. */
    private static void chargesFastEnemy(GameTestArena a, GuardRole role) {
        platform(a, -30, 30, 0);
        Horse[] h = new Horse[1];
        Guard guard = rider(a, a.at(0, 0), 0.225, h);
        guard.setData(ModAttachments.GUARD_DUTY, a.home(a.centre).withRole(role));
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SPEAR));
        guard.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        Mob vindicator = a.spawn(EntityTypes.VINDICATOR, a.at(0, 9), z -> {
            z.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
            z.setHealth(1000);
            z.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(0);
        });
        int[] n = {0, 0, 0, -100, 0}; // charges that hit, jabs that hit, ticks without a target, last hit, tick
        float[] health = {1000};
        double[] far = {0, 0}; // furthest from the enemy, furthest from the centre
        a.helper.startSequence().thenExecuteFor(1200, () -> {
            int t = n[4]++;
            if (vindicator.getTarget() == null) vindicator.setTarget(guard);
            if (guard.getTarget() == null) n[2]++;
            if (vindicator.getHealth() < health[0]) {
                health[0] = vindicator.getHealth();
                if (t - n[3] > 10) n[guard.wasRecentlyStabbed(vindicator, 3) ? 0 : 1]++;
                n[3] = t;
            }
            far[0] = Math.max(far[0], guard.distanceTo(vindicator));
            far[1] = Math.max(far[1], Math.hypot(guard.getX() - a.centre.getX(), guard.getZ() - a.centre.getZ()));
        }).thenExecute(() -> {
            String result = role + ": charges that hit " + n[0] + ", jabs " + n[1] + ", no target " + n[2] + " of 1200, damage " + (1000 - vindicator.getHealth())
                    + ", furthest from the enemy " + far[0] + ", from the centre " + far[1];
            LOGGER.info("FAST {}", result);
            a.check(n[0] >= 8 && n[0] >= n[1] && n[2] < 100, result);
            a.succeed();
        });
    }

    /** A mounted archer rides clear of two husks that come from different sides, and still shoots its target. */
    private static void archerKeepsDistance(GameTestArena a, net.minecraft.world.item.Item weapon, GuardRole role) {
        platform(a, -26, 26, 0);
        Horse[] h = new Horse[1];
        Guard guard = rider(a, a.at(0, 0), 0.225, h);
        guard.setData(ModAttachments.GUARD_DUTY, a.home(a.centre).withRole(role));
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(weapon));
        guard.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        Mob[] husks = new Mob[2];
        for (int i = 0; i < 2; i++) {
            husks[i] = a.spawn(EntityTypes.HUSK, a.at(0, i == 0 ? 8 : -8), z -> {
                z.setBaby(false);
                z.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
                z.setHealth(1000);
                z.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(0);
            });
        }
        int[] ticks = {0, 0, 0}; // all, an enemy within 5 blocks, without a target
        double[] sum = {0, 0}; // nearest enemy, furthest from the centre
        a.helper.startSequence().thenExecuteFor(1000, () -> {
            for (Mob husk : husks) if (husk.getTarget() == null) husk.setTarget(guard);
            double nearest = Math.min(guard.distanceTo(husks[0]), guard.distanceTo(husks[1]));
            ticks[0]++;
            if (nearest < 5) ticks[1]++;
            if (guard.getTarget() == null) ticks[2]++;
            sum[0] += nearest;
            sum[1] = Math.max(sum[1], Math.hypot(guard.getX() - a.centre.getX(), guard.getZ() - a.centre.getZ()));
        }).thenExecute(() -> {
            float lost = 2000 - husks[0].getHealth() - husks[1].getHealth();
            String result = weapon + " " + role + ": mean distance " + sum[0] / ticks[0] + ", within 5 blocks " + ticks[1] + " of " + ticks[0] + " ticks, no target "
                    + ticks[2] + ", damage dealt " + lost + ", furthest " + sum[1];
            LOGGER.info("ARCHER {}", result);
            // A guard told to stay has little room between two enemies.
            a.check(ticks[1] < ticks[0] / (role == GuardRole.STAY ? 5 : 10) && lost >= 20 && ticks[2] < 100, result);
            a.succeed();
        });
    }

    /** An enemy right at the horse, too close for a charge: the guard jabs it, rides away and comes back with a charge. */
    private static void jabsThenCharges(GameTestArena a) {
        platform(a, -26, 26, 0);
        Horse[] h = new Horse[1];
        Guard guard = rider(a, a.at(0, 0), 0.225, h);
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SPEAR));
        guard.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        Mob husk = a.spawn(EntityTypes.HUSK, a.at(0, 2), z -> {
            z.setNoAi(true);
            z.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
            z.setHealth(1000);
        });
        int[] at = {0, -1, -1, -1}; // tick, first hit, away again, hit after that
        float[] health = {1000};
        a.helper.startSequence().thenExecuteFor(300, () -> {
            int t = at[0]++;
            boolean hit = husk.getHealth() < health[0];
            health[0] = husk.getHealth();
            if (at[1] < 0 && hit) at[1] = t;
            if (at[1] >= 0 && at[2] < 0 && guard.distanceTo(husk) >= 7) at[2] = t;
            if (at[2] >= 0 && at[3] < 0 && hit) at[3] = t;
        }).thenExecute(() -> {
            String result = "jab at tick " + at[1] + ", away at " + at[2] + ", next hit at " + at[3];
            LOGGER.info("JAB {}", result);
            a.check(at[1] >= 0 && at[1] < 60 && at[2] >= 0 && at[3] >= 0, result);
            a.succeed();
        });
    }

    /** A husk that runs after a guard told to stay must not draw it away from its spot and end the fight. */
    private static void chased(GameTestArena a) {
        platform(a, -26, 26, 0);
        Horse[] h = new Horse[1];
        Guard guard = rider(a, a.at(0, 0), 0.225, h);
        guard.setData(ModAttachments.GUARD_DUTY, a.home(a.centre).withRole(GuardRole.STAY));
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SPEAR));
        guard.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        Mob husk = a.spawn(EntityTypes.HUSK, a.at(0, 7), z -> {
            z.setBaby(false);
            z.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
            z.setHealth(1000);
            // Its hits do nothing: being hit would hand the guard its target back.
            z.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(0);
        });
        int[] ticks = {0, 0, 0}; // without a target, longest such stretch, current stretch
        double[] far = {0};
        a.helper.startSequence().thenExecuteFor(1200, () -> {
            if (husk.getTarget() == null) husk.setTarget(guard);
            far[0] = Math.max(far[0], Math.hypot(guard.getX() - a.centre.getX(), guard.getZ() - a.centre.getZ()));
            ticks[2] = guard.getTarget() == null ? ticks[2] + 1 : 0;
            if (ticks[2] > 0) ticks[0]++;
            ticks[1] = Math.max(ticks[1], ticks[2]);
        }).thenExecute(() -> {
            String result = "health " + husk.getHealth() + " of 1000, without a target " + ticks[0] + " of 1200 ticks, longest " + ticks[1] + ", furthest " + far[0];
            LOGGER.info("CHASED {}", result);
            a.check(ticks[1] < 60 && ticks[0] < 120 && husk.getHealth() < 1000, result);
            a.succeed();
        });
    }

    /**
     * A mounted spear guard finds its enemy itself and keeps attacking it: at least three separate charges hit, without
     * the enemy ever fighting back. The test never sets the target, so a guard that loses it while riding away fails here.
     */
    private static void keepsCharging(GameTestArena a, GuardDuty duty) {
        platform(a, -26, 26, 0);
        Horse[] h = new Horse[1];
        Guard guard = rider(a, a.at(0, 0), 0.225, h);
        guard.setData(ModAttachments.GUARD_DUTY, duty);
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SPEAR));
        guard.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        Mob zombie = a.spawn(EntityTypes.ZOMBIE, a.at(0, 7), z -> {
            z.setNoAi(true);
            z.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            z.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
            z.setHealth(1000);
        });
        float[] health = {1000};
        int[] state = {0, -100, 0, 0}; // tick, last hit, charges that hit, ticks without a target
        a.helper.startSequence().thenExecuteFor(900, () -> {
            int t = state[0]++;
            if (guard.getTarget() == null) state[3]++;
            if (zombie.getHealth() < health[0]) {
                if (t - state[1] > 30) state[2]++;
                state[1] = t;
                health[0] = zombie.getHealth();
            }
        }).thenExecute(() -> {
            a.check(state[2] >= 3 && state[3] < 100, duty.role() + ": charges that hit " + state[2] + ", ticks without a target " + state[3] + " of 900");
            a.succeed();
        });
    }
}
