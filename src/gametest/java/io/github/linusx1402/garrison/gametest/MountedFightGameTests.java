package io.github.linusx1402.garrison.gametest;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.ai.Seats;
import io.github.linusx1402.garrison.model.*;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import org.slf4j.Logger;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Two combat bugs of mounted guards: they never target the mount they sit on or any mount that carries a guard (the hero
 * of the village hit a released pair's camel and its riders shot at it), and a pair on Stay or a post keeps its enemy while
 * it rides away between charges.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class MountedFightGameTests {
    private static final Logger LOGGER = LogUtils.getLogger();

    private MountedFightGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        GameTestArena.register(event, "fight_hero_hit_camel_not_targeted", 400, MountedFightGameTests::heroHitsCamel);
        GameTestArena.register(event, "fight_player_hit_camel_not_targeted", 200, MountedFightGameTests::playerHitsCamel);
        GameTestArena.register(event, "fight_guard_mount_never_targeted", 200, MountedFightGameTests::mountsNeverTargeted);
        GameTestArena.register(event, "fight_hostile_rider_mount_targetable", 200, MountedFightGameTests::hostileRiderMount);
        GameTestArena.register(event, "fight_mounting_target_is_dropped", 300, MountedFightGameTests::mountingDropsTarget);
        GameTestArena.register(event, "fight_pair_shares_enemy", 200, MountedFightGameTests::sharesEnemy);
        GameTestArena.register(event, "fight_camel_pair_stay_keeps_target", 1300, a -> pairFight(a, true, true));
        GameTestArena.register(event, "fight_camel_pair_post_keeps_target", 1300, a -> pairFight(a, false, true));
        GameTestArena.register(event, "fight_horse_spear_stay_keeps_target", 1300, a -> horseFight(a, true));
        GameTestArena.register(event, "fight_horse_spear_post_keeps_target", 1300, a -> horseFight(a, false));
        GameTestArena.register(event, "fight_camel_pair_gives_up_far_enemy", 900, MountedFightGameTests::farEnemy);
    }

    private static void platform(GameTestArena a) {
        for (int x = -30; x <= 30; x++) {
            for (int z = -40; z <= 40; z++) {
                a.level.setBlockAndUpdate(a.at(x, z).below(), Blocks.STONE.defaultBlockState());
                for (int y = 0; y < 5; y++) a.level.setBlockAndUpdate(a.at(x, z).above(y), Blocks.AIR.defaultBlockState());
            }
        }
    }

    private static ItemStack loadedCrossbow() {
        ItemStack crossbow = new ItemStack(Items.CROSSBOW);
        crossbow.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.of(new ItemStackTemplate(Items.ARROW)));
        return crossbow;
    }

    private record Pair(Camel camel, Guard driver, Guard gunner) {}

    private static Pair pair(GameTestArena a, GuardDuty duty) {
        Camel camel = a.spawn(EntityTypes.CAMEL, a.at(0, 0), c -> {
            c.setTamed(true);
            c.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        });
        Guard driver = a.guard(a.at(0, 0), duty);
        Guard gunner = a.guard(a.at(0, 0), duty);
        driver.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SPEAR));
        driver.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        gunner.setItemSlot(EquipmentSlot.MAINHAND, loadedCrossbow());
        MountLink link = MountLink.EMPTY.withHorse(Optional.of(camel.getUUID())).withWants(true);
        driver.setData(ModAttachments.MOUNT, link);
        gunner.setData(ModAttachments.MOUNT, link.withGunner(true));
        a.check(driver.startRiding(camel, true, true), "setup: the driver should board");
        a.check(gunner.startRiding(camel, true, true), "setup: the gunner should board");
        Mounts.ensureModifiers(driver);
        a.check(Seats.isGunner(gunner) && !Seats.isGunner(driver), "setup: the seats");
        return new Pair(camel, driver, gunner);
    }

    // ---- Bug A -------------------------------------------------------------------------------------------------

    /** The real path: a player with Hero of the Village hits the camel; nobody near may take it for an enemy. */
    private static void heroHitsCamel(GameTestArena a) {
        platform(a);
        Pair p = pair(a, GuardDuty.UNASSIGNED);
        Guard foot = a.guard(a.at(3, 3), GuardDuty.UNASSIGNED);
        ServerPlayer hero = a.helper.makeMockServerPlayerInLevel();
        hero.tickCount = 1;
        hero.setPos(a.centre.getX() + 2.5, a.centre.getY(), a.centre.getZ() + 2.5);
        hero.addEffect(new MobEffectInstance(MobEffects.HERO_OF_THE_VILLAGE, 6000));
        boolean[] bad = {false};
        String[] who = {""};
        int[] hits = {0};
        a.helper.startSequence().thenExecuteFor(200, () -> {
            // The level clock: a mock player does not tick by itself.
            if (a.level.getGameTime() % 20 == 0) {
                p.camel.hurtServer(a.level, a.level.damageSources().playerAttack(hero), 1.0F);
                hero.setLastHurtMob(p.camel);
                hits[0]++;
                a.check(p.camel.getLastHurtByMob() == hero, "setup: the camel knows who hit it");
            }
            for (Guard g : List.of(p.driver, p.gunner, foot)) {
                if (g.getTarget() == p.camel || g.getTarget() == p.driver || g.getTarget() == p.gunner || g.getTarget() == hero) {
                    bad[0] = true;
                    who[0] += g.getId() + "->" + g.getTarget().getType() + " ";
                }
            }
        }).thenExecute(() -> {
            a.check(hits[0] >= 5, "setup: the hero hit the camel " + hits[0] + " times");
            a.check(!bad[0], "a guard targeted the guards' camel, its riders or the hero: " + who[0]);
            a.succeed();
        });
    }

    /** A survival player without any standing hits the camel once by accident: the riders do not turn on him for it. */
    private static void playerHitsCamel(GameTestArena a) {
        platform(a);
        Pair p = pair(a, GuardDuty.UNASSIGNED);
        ServerPlayer player = a.helper.makeMockServerPlayerInLevel();
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        player.tickCount = 1;
        player.setPos(a.centre.getX() + 2.5, a.centre.getY(), a.centre.getZ() + 2.5);
        a.helper.startSequence().thenExecuteAfter(2, () -> {
            p.camel.hurtServer(a.level, a.level.damageSources().playerAttack(player), 1.0F);
            a.check(p.camel.getLastHurtByMob() == player, "setup: the camel knows who hit it");
        }).thenExecuteFor(60, () -> {
            for (Guard g : List.of(p.driver, p.gunner)) a.check(g.getTarget() != player, "a rider targeted the player for hitting the camel");
        }).thenExecute(a::succeed);
    }

    private static void mountsNeverTargeted(GameTestArena a) {
        platform(a);
        Pair p = pair(a, GuardDuty.UNASSIGNED);
        Guard foot = a.guard(a.at(3, 3), GuardDuty.UNASSIGNED);
        a.helper.startSequence().thenExecute(() -> {
            p.driver.setTarget(p.camel);
            p.gunner.setTarget(p.camel);
            p.driver.setTarget(p.gunner);
            p.gunner.setTarget(p.driver);
            foot.setTarget(p.camel);
            foot.setTarget(p.driver);
            a.check(p.driver.getTarget() == null, "the driver (" + p.driver.getTarget() + ") must not take its own camel or its gunner for a target");
            a.check(p.gunner.getTarget() == null, "the gunner must not take the camel or the driver for a target");
            a.check(foot.getTarget() == null, "a guard on foot must not target a camel with guards on it or its riders");
            a.succeed();
        });
    }

    private static void hostileRiderMount(GameTestArena a) {
        platform(a);
        Guard foot = a.guard(a.at(3, 3), GuardDuty.UNASSIGNED);
        Mob horse = a.spawn(EntityTypes.ZOMBIE_HORSE, a.at(6, 6), h -> h.setNoAi(true));
        Mob rider = a.spawn(EntityTypes.ZOMBIE, a.at(6, 6), z -> z.setNoAi(true));
        a.check(rider.startRiding(horse, true, true), "setup: the zombie should ride the horse");
        a.helper.startSequence().thenExecute(() -> {
            foot.setTarget(horse);
            a.check(foot.getTarget() == horse, "the horse of a zombie horseman stays a legal target");
            a.succeed();
        });
    }

    /** A guard that mounts the horse it was attacking drops that target. */
    private static void mountingDropsTarget(GameTestArena a) {
        platform(a);
        Guard guard = a.guard(a.at(0, 0), GuardDuty.UNASSIGNED);
        Horse horse = a.spawn(EntityTypes.HORSE, a.at(0, 1), h -> {
            h.setNoAi(true);
            h.setTamed(true);
            h.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        });
        a.helper.startSequence().thenExecute(() -> {
            guard.setTarget(horse);
            a.check(guard.getTarget() == horse, "setup: a free horse can be a target");
            guard.setData(ModAttachments.MOUNT, MountLink.EMPTY.withHorse(Optional.of(horse.getUUID())).withWants(true));
            a.check(guard.startRiding(horse, true, false), "setup: the guard should board");
        }).thenIdle(5).thenExecute(() -> {
            a.check(guard.getTarget() == null, "the guard sits on the horse it attacked and must drop it");
            a.succeed();
        });
    }

    /** A rider without a target takes the enemy of its partner. */
    private static void sharesEnemy(GameTestArena a) {
        platform(a);
        Pair p = pair(a, a.home(a.centre).withRole(GuardRole.STAY));
        p.driver.setNoAi(true);
        Mob zombie = a.spawn(EntityTypes.ZOMBIE, a.at(0, 6), z -> z.setNoAi(true));
        a.helper.startSequence().thenExecute(() -> p.gunner.setTarget(zombie)).thenIdle(20).thenExecute(() -> {
            a.check(p.driver.getTarget() == zombie, "the driver should take the enemy of the gunner, has " + p.driver.getTarget());
            a.succeed();
        });
    }

    // ---- Bug B -------------------------------------------------------------------------------------------------

    /** Per-test counters of a fight. */
    private static final class Stats {
        /** Ticks without a target although the enemy is within 8 blocks: the driver stands there and is attacked. */
        int idle;
        int ticks;
        int withTarget;
        int hits;
        int lastHit = -100;
        float health;
        double far;
        int returningTicks;
        String trace = "";
    }

    private static GuardDuty dutyFor(GameTestArena a, boolean stay) {
        if (stay) return a.home(a.centre).withRole(GuardRole.STAY);
        Territory t = a.territory(List.of(), List.of(a.centre), List.of());
        return GuardDuty.UNASSIGNED.withRole(GuardRole.POST).withTerritoryId(Optional.of(t.id()))
                .withPostId(t.posts().stream().findFirst().map(Post::id));
    }

    private static Mob toughZombie(GameTestArena a, boolean ai, int z) {
        return a.spawn(EntityTypes.ZOMBIE, a.at(0, z), m -> {
            m.setBaby(false);
            m.setNoAi(!ai);
            m.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
            m.setHealth(1000);
        });
    }

    private static void sample(Stats s, Guard driver, Mob enemy, BlockPos spot) {
        s.ticks++;
        if (driver.getTarget() != null) s.withTarget++;
        else if (driver.distanceTo(enemy) <= 8) s.idle++;
        if (enemy.getHealth() < s.health) {
            if (s.ticks - s.lastHit > 20) s.hits++;
            s.lastHit = s.ticks;
            s.health = enemy.getHealth();
        }
        s.far = Math.max(s.far, Math.hypot(driver.getX() - spot.getX(), driver.getZ() - spot.getZ()));
        if (s.ticks % 25 == 0 && s.ticks > 100 && s.ticks < 300) {
            s.trace += String.format("<t%d tgt=%s ret=%s dEnemy=%.1f dSpot=%.1f nav=%s tsel=%d> ", s.ticks, driver.getTarget() != null, io.github.linusx1402.garrison.ai.DutyState.of(driver).isReturning(), driver.distanceTo(enemy), Math.hypot(driver.getX() - spot.getX(), driver.getZ() - spot.getZ()), driver.getNavigation().isDone(), driver.targetSelector.getAvailableGoals().stream().filter(g -> g.isRunning()).count());
        }
        if (s.ticks % 100 == 0) {
            s.trace += String.format("[t%d tgt=%s d=%.1f hp=%.0f] ", s.ticks, driver.getTarget() != null,
                    Math.hypot(driver.getX() - spot.getX(), driver.getZ() - spot.getZ()), enemy.getHealth());
        }
    }

    private static void pairFight(GameTestArena a, boolean stay, boolean ai) {
        platform(a);
        Pair p = pair(a, dutyFor(a, stay));
        Mob zombie = toughZombie(a, ai, 8);
        Stats s = new Stats();
        s.health = 1000;
        BlockPos spot = a.centre;
        a.helper.startSequence().thenExecuteFor(400, () -> sample(s, p.driver, zombie, spot)).thenExecute(() -> {
            String result = (stay ? "stay" : "post") + " camel: target " + s.withTarget + " of " + s.ticks + ", idle beside the enemy " + s.idle + ", hits " + s.hits + ", furthest " + s.far + " " + s.trace;
            LOGGER.info("FIGHT {}", result);
            // A normal enemy is dead after a few hits; this one takes them all and is knocked further out by each, so a pair may give
            // it up once. Measured over 16 fights: 246 to 399 ticks with a target; without the fight room mostly 95 to 185.
            a.check(s.withTarget >= s.ticks * 0.47 && s.idle <= 20 && s.hits >= 3, result);
            zombie.kill(a.level);
        }).thenWaitUntil(() -> a.check(Math.hypot(p.driver.getX() - spot.getX(), p.driver.getZ() - spot.getZ()) <= 4.0, "the pair is back at its spot after the fight"))
                .thenExecute(a::succeed);
    }

    private static void horseFight(GameTestArena a, boolean stay) {
        platform(a);
        GuardDuty duty = dutyFor(a, stay);
        Guard guard = a.guard(a.at(0, 0), duty);
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SPEAR));
        guard.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        Horse horse = a.spawn(EntityTypes.HORSE, a.at(0, 0), h -> {
            h.setTamed(true);
            h.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        });
        guard.setData(ModAttachments.MOUNT, MountLink.EMPTY.withHorse(Optional.of(horse.getUUID())).withWants(true));
        guard.startRiding(horse, true, false);
        Mounts.ensureModifiers(guard);
        Mob zombie = toughZombie(a, true, 8);
        Stats s = new Stats();
        s.health = 1000;
        BlockPos spot = a.centre;
        a.helper.startSequence().thenExecuteFor(400, () -> sample(s, guard, zombie, spot)).thenExecute(() -> {
            String result = (stay ? "stay" : "post") + " horse: target " + s.withTarget + " of " + s.ticks + ", idle beside the enemy " + s.idle + ", hits " + s.hits + ", furthest " + s.far + " " + s.trace;
            LOGGER.info("FIGHT {}", result);
            // A normal enemy is dead after a few hits; this one takes them all and is knocked further out by each, so a pair may give
            // it up once. Measured over 16 fights: 246 to 399 ticks with a target; without the fight room mostly 95 to 185.
            a.check(s.withTarget >= s.ticks * 0.47 && s.idle <= 20 && s.hits >= 3, result);
            zombie.kill(a.level);
        }).thenWaitUntil(() -> a.check(Math.hypot(guard.getX() - spot.getX(), guard.getZ() - spot.getZ()) <= 4.0, "the rider is back at its spot after the fight"))
                .thenExecute(a::succeed);
    }

    /** An enemy that stands far beyond the chase limit is not chased: the pair stays near its post. */
    private static void farEnemy(GameTestArena a) {
        platform(a);
        Pair p = pair(a, dutyFor(a, false));
        Mob zombie = toughZombie(a, false, 36);
        double[] far = {0};
        a.helper.startSequence().thenExecuteFor(500, () ->
                far[0] = Math.max(far[0], Math.hypot(p.driver.getX() - a.centre.getX(), p.driver.getZ() - a.centre.getZ()))
        ).thenExecute(() -> {
            a.check(far[0] < 22, "the pair left its post for a far enemy, furthest " + far[0]);
            a.check(zombie.getHealth() >= 1000, "nobody may reach the far enemy");
            a.succeed();
        });
    }
}
