package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.ai.Seats;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** A player on a guard's camel: he drives and the guard becomes the gunner; when he leaves the guard drives. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class CamelPlayerGameTests {
    private CamelPlayerGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        GameTestArena.register(event, "player_boarding_drives_guard_becomes_gunner", 200, CamelPlayerGameTests::boards);
        GameTestArena.register(event, "stranger_refused", 100, CamelPlayerGameTests::stranger);
        GameTestArena.register(event, "player_leaving_guard_moves_front_and_follows", 200, CamelPlayerGameTests::leaves);
        GameTestArena.register(event, "gunner_behind_player_shoots", 300, CamelPlayerGameTests::shoots);
        GameTestArena.register(event, "ordered_guard_takes_back_seat_of_players_camel", 300, CamelPlayerGameTests::ordered);
        GameTestArena.register(event, "lone_gunner_after_reload_becomes_driver", 200, CamelPlayerGameTests::reload);
        GameTestArena.register(event, "player_boarding_in_window_becomes_leader", 200, CamelPlayerGameTests::boardsInWindow);
        GameTestArena.register(event, "logout_leaves_camel_and_guard", 200, CamelPlayerGameTests::logout);
        GameTestArena.register(event, "player_without_mount_right_refused", 100, CamelPlayerGameTests::noMountRight);
    }

    @SuppressWarnings("deprecation")
    private static ServerPlayer player(GameTestArena a) {
        ServerPlayer player = a.helper.makeMockServerPlayerInLevel();
        player.tickCount = 1; // 0 means the login is still running
        player.setPos(a.centre.getX() + 4.5, a.centre.getY(), a.centre.getZ() + 2.5);
        return player;
    }

    private static Camel camel(GameTestArena a, ServerPlayer owner) {
        return a.spawn(EntityTypes.CAMEL, a.at(6, 2), c -> {
            c.setNoAi(true);
            c.setTamed(true);
            c.setOwner(owner);
            c.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        });
    }

    /** A guard of {@code owner} that drives the camel and holds a post-less home duty. */
    private static Guard driver(GameTestArena a, Camel camel, UUID owner, boolean ai) {
        Guard guard = a.spawn(GuardEntityType.GUARD.get(), a.at(2, 2), g -> {
            g.setData(ModAttachments.GUARD_DUTY, GuardDuty.UNASSIGNED.withCommander(Optional.of(owner)).withRole(GuardRole.HOME)
                    .withHome(Optional.of(net.minecraft.core.GlobalPos.of(a.level.dimension(), a.at(6, 2)))));
            if (!ai) g.setNoAi(true);
        });
        guard.setData(ModAttachments.MOUNT, new MountLink(Optional.of(camel.getUUID()), true, 0L));
        a.check(guard.startRiding(camel, true, true), "the guard should get on");
        return guard;
    }

    private static void boards(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, player);
        Guard guard = driver(a, camel, player.getUUID(), false);
        a.check(player.startRiding(camel), "the player may board a camel whose guard he commands");
        a.helper.startSequence().thenWaitUntil(() -> {
            a.helper.assertTrue(camel.getFirstPassenger() == player && camel.getPassengers().size() == 2 && camel.getPassengers().get(1) == guard, "the player steers, the guard sits behind");
            MountLink link = Mounts.link(guard);
            a.helper.assertTrue(link.gunner() && Seats.isGunner(guard), "the guard is the gunner, got " + link);
            a.helper.assertTrue(guard.isFollowing() && guard.getData(ModAttachments.GUARD_DUTY).leader().equals(Optional.of(player.getUUID())),
                    "it follows the player");
        }).thenExecute(a::succeed);
    }

    private static void stranger(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, player);
        Guard guard = driver(a, camel, UUID.randomUUID(), false);
        a.check(!player.startRiding(camel), "a stranger may not board");
        a.check(camel.getFirstPassenger() == guard && camel.getPassengers().size() == 1, "the guard still rides alone");
        a.check(!Mounts.link(guard).gunner(), "nothing changed for the guard");
        a.succeed();
    }

    private static void leaves(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, player);
        Guard guard = driver(a, camel, player.getUUID(), false);
        a.check(player.startRiding(camel), "the player boards");
        a.helper.startSequence().thenWaitUntil(() -> a.helper.assertTrue(Seats.isGunner(guard) && guard.isFollowing(), "gunner first"))
                .thenExecute(player::stopRiding)
                .thenWaitUntil(() -> {
                    a.helper.assertTrue(camel.getFirstPassenger() == guard, "the guard is in front");
                    a.helper.assertTrue(!Mounts.link(guard).gunner() && Mounts.ridesOwnMount(guard), "it is the driver, got " + Mounts.link(guard));
                    a.helper.assertTrue(guard.isFollowing() && guard.getData(ModAttachments.GUARD_DUTY).leader().equals(Optional.of(player.getUUID())),
                            "it follows the player as a mounted guard");
                }).thenExecute(a::succeed);
    }

    private static void shoots(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, player);
        Guard guard = driver(a, camel, player.getUUID(), true);
        ItemStack crossbow = new ItemStack(Items.CROSSBOW);
        crossbow.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.of(new ItemStackTemplate(Items.ARROW)));
        guard.setItemSlot(EquipmentSlot.MAINHAND, crossbow);
        a.check(player.startRiding(camel), "the player boards");
        Zombie zombie = a.spawn(EntityTypes.ZOMBIE, a.at(6, 9), z -> {
            z.setNoAi(true);
            z.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        });
        float before = zombie.getHealth();
        a.helper.startSequence().thenWaitUntil(() -> {
            a.helper.assertTrue(Seats.isGunner(guard), "gunner first");
            guard.setTarget(zombie);
            a.helper.assertTrue(zombie.getHealth() < before, "the gunner should hit the zombie");
        }).thenExecute(() -> {
            a.check(guard.getVehicle() == camel && camel.getFirstPassenger() == player, "seats unchanged");
            a.succeed();
        });
    }

    private static void ordered(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, player);
        a.check(player.startRiding(camel), "the player drives");
        Guard guard = a.spawn(GuardEntityType.GUARD.get(), a.at(5, 2), g -> g.setData(ModAttachments.GUARD_DUTY,
                GuardDuty.UNASSIGNED.withCommander(Optional.of(player.getUUID())).withRole(GuardRole.HOME)));
        a.check(GuardOrders.mountHorse(player, guard, camel.getUUID()).success(), "the back seat is offered behind the player");
        a.helper.startSequence().thenWaitUntil(() -> {
            a.helper.assertTrue(camel.getFirstPassenger() == player && camel.getPassengers().size() == 2
                    && camel.getPassengers().get(1) == guard, "the guard sits behind the player");
            a.helper.assertTrue(Mounts.link(guard).gunner() && guard.isFollowing(), "it is a gunner and follows the player");
        }).thenExecute(a::succeed);
    }

    /** A guard alone in front with the gunner flag and nobody to wait for (chunk reload after the player left). */
    private static void reload(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, player);
        Guard guard = a.spawn(GuardEntityType.GUARD.get(), a.at(2, 2), g -> {
            g.setNoAi(true);
            g.setData(ModAttachments.GUARD_DUTY, GuardDuty.UNASSIGNED.withCommander(Optional.of(player.getUUID())).withRole(GuardRole.HOME));
        });
        guard.setData(ModAttachments.MOUNT, new MountLink(Optional.of(camel.getUUID()), true, 0L, true));
        a.check(guard.startRiding(camel, true, true), "the guard should get on");
        a.helper.startSequence().thenWaitUntil(() -> a.helper.assertTrue(
                !Mounts.link(guard).gunner() && Mounts.ridesOwnMount(guard), "it drives, got " + Mounts.link(guard)))
                .thenExecute(a::succeed);
    }

    /** The driver is unseated and the gunner steers for it; a player takes the front seat: the gunner behind him follows him. */
    private static void boardsInWindow(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, player);
        Guard driver = driver(a, camel, player.getUUID(), false);
        Guard gunner = a.spawn(GuardEntityType.GUARD.get(), a.at(3, 2), g -> {
            g.setNoAi(true);
            g.setData(ModAttachments.GUARD_DUTY, GuardDuty.UNASSIGNED.withCommander(Optional.of(player.getUUID())).withRole(GuardRole.HOME));
        });
        gunner.setData(ModAttachments.MOUNT, new MountLink(Optional.of(camel.getUUID()), true, 0L, true));
        a.check(gunner.startRiding(camel, true, true), "the gunner gets on");
        driver.stopRiding();
        a.check(Seats.steersForDriver(gunner) && Seats.expectedBack(driver, camel), "the gunner steers for the driver");
        a.check(player.startRiding(camel), "the player boards");
        a.helper.startSequence().thenWaitUntil(() -> {
            a.helper.assertTrue(camel.getFirstPassenger() == player && camel.getPassengers().contains(gunner), "the player steers, the gunner is behind");
            a.helper.assertTrue(gunner.isFollowing() && gunner.getData(ModAttachments.GUARD_DUTY).leader().equals(Optional.of(player.getUUID())),
                    "the gunner follows the player");
        }).thenExecute(a::succeed);
    }

    /** A player logs out on a camel with a guard: he is put off, camel and guard stay and the guard drives on its own. */
    private static void logout(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, player);
        Guard guard = driver(a, camel, player.getUUID(), false);
        a.check(player.startRiding(camel), "the player boards");
        a.helper.startSequence().thenWaitUntil(() -> a.helper.assertTrue(Seats.isGunner(guard), "gunner first"))
                .thenExecute(() -> net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(player)))
                .thenWaitUntil(() -> {
                    a.helper.assertTrue(player.getVehicle() == null, "the player is off the camel");
                    a.helper.assertTrue(camel.isAlive() && guard.getVehicle() == camel && camel.getFirstPassenger() == guard,
                            "camel and guard stay, the guard drives");
                }).thenExecute(a::succeed);
    }

    /** The player may command the driver but not the guard behind it: he may not board. */
    private static void noMountRight(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, player);
        Guard driver = driver(a, camel, player.getUUID(), false);
        Guard back = a.spawn(GuardEntityType.GUARD.get(), a.at(3, 2), g -> {
            g.setNoAi(true);
            g.setData(ModAttachments.GUARD_DUTY, GuardDuty.UNASSIGNED.withCommander(Optional.of(UUID.randomUUID())).withRole(GuardRole.HOME));
        });
        back.setData(ModAttachments.MOUNT, new MountLink(Optional.of(camel.getUUID()), true, 0L, true));
        a.check(back.startRiding(camel, true, true), "the second guard gets on");
        a.check(!player.startRiding(camel), "no right over the guard behind: refused");
        a.check(camel.getFirstPassenger() == driver && camel.getPassengers().size() == 2, "the seats are unchanged");
        a.succeed();
    }
}
