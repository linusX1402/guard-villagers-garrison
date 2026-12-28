package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.ai.Seats;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** The guard on the back seat of a camel fights from where it sits and never moves the camel. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class CamelGunnerGameTests {
    private CamelGunnerGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        GameTestArena.register(event, "gunner_shoots_while_riding", 200, CamelGunnerGameTests::shoots);
        GameTestArena.register(event, "gunner_shot_passes_driver_and_camel", 200, CamelGunnerGameTests::passesDriver);
        GameTestArena.register(event, "gunner_shoots_forward_past_driver", 200, a -> forward(a, loadedCrossbow()));
        GameTestArena.register(event, "gunner_shoots_forward_past_driver_bow", 200, a -> forward(a, new ItemStack(Items.BOW)));
        GameTestArena.register(event, "gunner_shoots_forward_past_player", 200, CamelGunnerGameTests::forwardPastPlayer);
        GameTestArena.register(event, "gunner_blocked_by_other_guard_in_lane", 300, CamelGunnerGameTests::blockedInLane);
        GameTestArena.register(event, "gunner_never_steers", 300, CamelGunnerGameTests::neverSteers);
        GameTestArena.register(event, "melee_gunner_hits_only_in_reach", 300, a -> meleeInReach(a, new ItemStack(Items.IRON_SWORD)));
        GameTestArena.register(event, "melee_gunner_hits_only_in_reach_spear", 300, a -> meleeInReach(a, new ItemStack(Items.IRON_SPEAR)));
        GameTestArena.register(event, "gunner_does_not_shoot_ally", 200, CamelGunnerGameTests::sparesAlly);
    }

    /** A camel with a driver without AI (the camel faces +z) and a gunner with AI behind it. */
    private record Pair(Camel camel, Guard driver, Guard gunner) {}

    private static Pair pair(GameTestArena a, ItemStack weapon, io.github.linusx1402.garrison.model.GuardDuty duty) {
        Camel camel = a.spawn(EntityTypes.CAMEL, a.at(0, 0), c -> {
            c.setTamed(true);
            c.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        });
        Guard driver = a.spawn(GuardEntityType.GUARD.get(), a.at(0, 0), g -> g.setNoAi(true));
        Guard gunner = a.guard(a.at(0, 0), duty);
        gunner.setItemSlot(EquipmentSlot.MAINHAND, weapon);
        MountLink link = MountLink.EMPTY.withHorse(Optional.of(camel.getUUID())).withWants(true);
        driver.setData(ModAttachments.MOUNT, link);
        gunner.setData(ModAttachments.MOUNT, link.withGunner(true));
        a.check(driver.startRiding(camel, true, true), "setup: the driver should board");
        a.check(gunner.startRiding(camel, true, true), "setup: the gunner should board");
        Mounts.ensureModifiers(driver);
        a.check(Seats.isGunner(gunner) && !Seats.isGunner(driver), "setup: the seats");
        face(camel, driver, gunner);
        return new Pair(camel, driver, gunner);
    }

    /** The camel and its riders face +z, where the zombies stand: a random spawn yaw made the old tests flaky. */
    private static void face(Camel camel, Guard... riders) {
        camel.setYRot(0f);
        camel.yRotO = 0f;
        camel.setYBodyRot(0f);
        camel.setYHeadRot(0f);
        for (Guard rider : riders) {
            rider.setYRot(0f);
            rider.yRotO = 0f;
            rider.setYHeadRot(0f);
        }
    }

    private static ItemStack loadedCrossbow() {
        ItemStack crossbow = new ItemStack(Items.CROSSBOW);
        crossbow.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.of(new ItemStackTemplate(Items.ARROW)));
        return crossbow;
    }

    private static Zombie zombie(GameTestArena a, BlockPos pos) {
        return a.spawn(EntityTypes.ZOMBIE, pos, z -> {
            z.setNoAi(true);
            z.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        });
    }

    private static void shoots(GameTestArena a) {
        Pair p = pair(a, loadedCrossbow(), io.github.linusx1402.garrison.model.GuardDuty.UNASSIGNED);
        Zombie zombie = zombie(a, a.at(7, 0));
        float before = zombie.getHealth();
        Vec3 start = p.camel().position();
        a.helper.startSequence().thenWaitUntil(() -> {
            p.gunner().setTarget(zombie);
            a.check(zombie.getHealth() < before, "the gunner should hit the zombie from its seat");
        }).thenExecute(() -> {
            a.check(p.gunner().getVehicle() == p.camel() && Seats.isGunner(p.gunner()), "the gunner still sits behind");
            a.check(p.camel().position().distanceTo(start) < 1.0, "the camel stayed where it was");
            a.succeed();
        });
    }

    private static void passesDriver(GameTestArena a) {
        Pair p = pair(a, loadedCrossbow(), io.github.linusx1402.garrison.model.GuardDuty.UNASSIGNED);
        // In line with both seats and the camel's head: the bolt starts behind the driver.
        Zombie zombie = zombie(a, a.at(0, 8));
        float before = zombie.getHealth();
        float driverHealth = p.driver().getHealth();
        float camelHealth = p.camel().getHealth();
        a.helper.startSequence().thenWaitUntil(() -> {
            p.gunner().setTarget(zombie);
            a.check(zombie.getHealth() < before, "the bolt should get past the driver and the camel");
        }).thenExecute(() -> {
            a.check(p.driver().getHealth() == driverHealth, "the driver took no hit");
            a.check(p.camel().getHealth() == camelHealth, "the camel took no hit");
            a.succeed();
        });
    }

    /** The target is straight ahead of the camel, so the driver stands exactly in the base mod's line-of-fire cone. */
    private static void forward(GameTestArena a, ItemStack weapon) {
        Pair p = pair(a, weapon, io.github.linusx1402.garrison.model.GuardDuty.UNASSIGNED);
        Zombie zombie = zombie(a, a.at(0, 8));
        float before = zombie.getHealth();
        float driverHealth = p.driver().getHealth();
        a.helper.startSequence().thenWaitUntil(() -> {
            p.gunner().setTarget(zombie);
            a.check(zombie.getHealth() < before, "the gunner should shoot forward past its driver");
        }).thenExecute(() -> {
            a.check(p.driver().getHealth() == driverHealth, "the driver took no hit");
            a.check(Seats.isGunner(p.gunner()), "the gunner still sits behind");
            a.succeed();
        });
    }

    private static void forwardPastPlayer(GameTestArena a) {
        Camel camel = a.spawn(EntityTypes.CAMEL, a.at(0, 0), c -> {
            c.setTamed(true);
            c.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        });
        ServerPlayer player = a.helper.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        player.tickCount = 1; // 0 means the login is still running
        player.setPos(camel.getX(), camel.getY(), camel.getZ());
        a.check(player.startRiding(camel, true, true), "setup: the player boards the front seat");
        Guard gunner = a.guard(a.at(0, 0), io.github.linusx1402.garrison.model.GuardDuty.UNASSIGNED);
        gunner.setItemSlot(EquipmentSlot.MAINHAND, loadedCrossbow());
        gunner.setData(ModAttachments.MOUNT, MountLink.EMPTY.withHorse(Optional.of(camel.getUUID())).withWants(true).withGunner(true));
        a.check(gunner.startRiding(camel, true, true), "setup: the guard boards behind");
        a.check(camel.getFirstPassenger() == player && Seats.isGunner(gunner), "setup: the seats");
        face(camel, gunner);
        player.setYRot(0f);
        Zombie zombie = zombie(a, a.at(0, 8));
        float before = zombie.getHealth();
        float playerHealth = player.getHealth();
        a.helper.startSequence().thenWaitUntil(() -> {
            gunner.setTarget(zombie);
            a.check(zombie.getHealth() < before, "the gunner should shoot forward past the player");
        }).thenExecute(() -> {
            a.check(player.getHealth() == playerHealth, "the player took no hit");
            a.succeed();
        });
    }

    private static void blockedInLane(GameTestArena a) {
        Pair p = pair(a, loadedCrossbow(), io.github.linusx1402.garrison.model.GuardDuty.UNASSIGNED);
        // A guard on foot, not on this camel, stands in the lane: that one still blocks the shot.
        Guard blocker = a.spawn(GuardEntityType.GUARD.get(), a.at(0, 4), g -> g.setNoAi(true));
        Zombie zombie = zombie(a, a.at(0, 8));
        float before = zombie.getHealth();
        float blockerHealth = blocker.getHealth();
        long begin = a.level.getGameTime();
        a.helper.startSequence().thenWaitUntil(() -> {
            p.gunner().setTarget(zombie);
            a.check(zombie.getHealth() == before, "no shot through a guard that is not on the camel");
            a.check(blocker.getHealth() == blockerHealth, "the guard in the lane took no hit");
            a.helper.assertTrue(a.level.getGameTime() - begin >= 120, "120 ticks");
        }).thenExecute(a::succeed);
    }

    private static void neverSteers(GameTestArena a) {
        // A post 30 blocks away, and a follow order on top: none of it may move the camel.
        Pair p = pair(a, loadedCrossbow(), a.home(a.at(30, 0)));
        p.gunner().setFollowing(true);
        Vec3 start = p.camel().position();
        long begin = a.level.getGameTime();
        a.helper.startSequence().thenWaitUntil(() -> {
            a.check(p.camel().position().distanceTo(start) < 1.0, "the camel moved " + p.camel().position().distanceTo(start));
            a.check(p.gunner().getVehicle() == p.camel(), "the gunner stays on");
            a.check(p.camel().getControllingPassenger() == p.driver(), "the driver still steers");
            a.helper.assertTrue(a.level.getGameTime() - begin >= 250, "250 ticks");
        }).thenExecute(a::succeed);
    }

    private static void meleeInReach(GameTestArena a, ItemStack weapon) {
        Pair p = pair(a, weapon, io.github.linusx1402.garrison.model.GuardDuty.UNASSIGNED);
        Zombie far = zombie(a, a.at(6, 0));
        Zombie near = zombie(a, a.at(1, 0));
        float farHealth = far.getHealth();
        float nearHealth = near.getHealth();
        Vec3 start = p.camel().position();
        long begin = a.level.getGameTime();
        a.helper.startSequence().thenWaitUntil(() -> {
            if (a.level.getGameTime() - begin < 100) {
                p.gunner().setTarget(far);
                a.helper.assertTrue(false, "waiting out the first phase");
            }
        }).thenExecute(() -> {
            a.check(far.getHealth() == farHealth, "a zombie out of reach is not struck");
            a.check(p.camel().position().distanceTo(start) < 1.0, "the camel did not chase it");
        }).thenWaitUntil(() -> {
            p.gunner().setTarget(near);
            a.check(near.getHealth() < nearHealth, "a zombie in reach is struck");
        }).thenExecute(() -> {
            a.check(p.camel().position().distanceTo(start) < 1.0, "the camel stayed where it was");
            a.succeed();
        });
    }

    private static void sparesAlly(GameTestArena a) {
        Pair p = pair(a, new ItemStack(Items.IRON_SWORD), io.github.linusx1402.garrison.model.GuardDuty.UNASSIGNED);
        Villager villager = a.spawn(EntityTypes.VILLAGER, a.at(1, 0), v -> v.setNoAi(true));
        Zombie zombie = zombie(a, a.at(-1, 0));
        float villagerHealth = villager.getHealth();
        float zombieHealth = zombie.getHealth();
        a.helper.startSequence().thenWaitUntil(() -> {
            p.gunner().setTarget(zombie);
            a.check(zombie.getHealth() < zombieHealth, "the gunner fights its target");
        }).thenExecute(() -> {
            a.check(villager.getHealth() == villagerHealth, "the villager next to the camel is not hurt");
            a.succeed();
        });
    }
}
