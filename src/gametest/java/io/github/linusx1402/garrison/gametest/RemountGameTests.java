package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** Unseat detection, the self-remount window and horse death (B1-4). */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class RemountGameTests {
    private RemountGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        GameTestArena.register(event, "remount_after_unseat", 200, RemountGameTests::remounts);
        GameTestArena.register(event, "remount_with_post_duty", 300, RemountGameTests::withPostDuty);
        GameTestArena.register(event, "remount_horse_too_far", 100, RemountGameTests::horseTooFar);
        GameTestArena.register(event, "remount_window_passed", 100, RemountGameTests::windowPassed);
        register(event, "remount_horse_killed", 100, RemountGameTests::horseKilled);
        register(event, "remount_dismount_order_stays_off", 100, RemountGameTests::dismountOrder);
        GameTestArena.register(event, "remount_after_fight", 300, RemountGameTests::afterFight);
        GameTestArena.register(event, "remount_unloaded_horse", 100, RemountGameTests::unloadedHorse);
        register(event, "remount_rider_death_keeps_link", 100, RemountGameTests::riderDeath);
    }

    private static void register(RegisterGameTestsEvent event, String name, int ticks, Consumer<GameTestHelper> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(event.registerEnvironment(id), Identifier.withDefaultNamespace("empty"), ticks, 1, true), body));
    }

    @SuppressWarnings("deprecation")
    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        player.setPos(at.x, at.y, at.z);
        return player;
    }

    /** A guard sitting on its own saddled horse, wanting to stay there. */
    private static Guard[] rider(GameTestHelper helper, ServerPlayer owner, Horse[] horseOut) {
        Guard guard = helper.spawn(GuardEntityType.GUARD.get(), new BlockPos(2, 1, 2));
        guard.setPersistenceRequired();
        guard.setData(ModAttachments.GUARD_DUTY, GuardDuty.UNASSIGNED.withCommander(Optional.of(owner.getUUID())));
        Horse horse = helper.spawn(EntityTypes.HORSE, new BlockPos(2, 1, 2));
        horse.setNoAi(true);
        horse.setTamed(true);
        horse.setOwner(owner);
        horse.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        guard.setData(ModAttachments.MOUNT, MountLink.EMPTY.withHorse(Optional.of(horse.getUUID())).withWants(true));
        guard.startRiding(horse, true, false);
        Mounts.ensureModifiers(guard);
        horseOut[0] = horse;
        return new Guard[] {guard};
    }

    private static ServerPlayer player(GameTestArena a) {
        ServerPlayer player = a.helper.makeMockServerPlayerInLevel();
        player.setPos(a.centre.getX() + 1.5, a.centre.getY(), a.centre.getZ() + 1.5);
        return player;
    }

    /** Arena version of {@link #rider}: the guard sits on its own saddled horse, wanting to stay there. */
    private static Guard rider(GameTestArena a, ServerPlayer owner, Horse[] horseOut) {
        Guard guard = a.spawn(GuardEntityType.GUARD.get(), a.at(2, 2),
                g -> g.setData(ModAttachments.GUARD_DUTY, GuardDuty.UNASSIGNED.withCommander(Optional.of(owner.getUUID()))));
        Horse horse = a.spawn(EntityTypes.HORSE, a.at(2, 2), h -> {
            h.setNoAi(true);
            h.setTamed(true);
            h.setOwner(owner);
            h.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        });
        guard.setData(ModAttachments.MOUNT, MountLink.EMPTY.withHorse(Optional.of(horse.getUUID())).withWants(true));
        guard.startRiding(horse, true, false);
        Mounts.ensureModifiers(guard);
        horseOut[0] = horse;
        return guard;
    }

    private static void remounts(GameTestArena a) {
        GameTestHelper helper = a.helper;
        ServerPlayer player = player(a);
        Horse[] h = new Horse[1];
        Guard guard = rider(a, player, h);
        Horse horse = h[0];
        helper.assertTrue(Mounts.ridesOwnMount(guard), "setup");
        // Programmatic stopRiding must reach the EntityMountEvent handler; if this assert fails the hook is not on this path.
        guard.stopRiding();
        MountLink link = Mounts.link(guard);
        helper.assertTrue(link.wantsMount() && link.unseatedAt() > 0, "the unordered dismount should be noticed, got " + link);
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(guard.getVehicle() == horse && Mounts.ridesOwnMount(guard), "the guard should be back on its horse");
            MountLink now = Mounts.link(guard);
            helper.assertTrue(now.wantsMount() && now.unseatedAt() == 0L, "still wants the mount, window closed: " + now);
        }).thenExecute(a::succeed);
    }

    /** R4 blocker: a guard with a post (DutyGoal, priority 3) still gets back on its horse inside the window. */
    private static void withPostDuty(GameTestArena a) {
        GameTestHelper helper = a.helper;
        ServerPlayer player = player(a);
        Horse[] h = new Horse[1];
        Guard guard = rider(a, player, h);
        Horse horse = h[0];
        var t = a.territory(java.util.List.of(), java.util.List.of(a.at(14, 5)), java.util.List.of());
        guard.setData(ModAttachments.GUARD_DUTY, GuardDuty.UNASSIGNED.withRole(io.github.linusx1402.garrison.model.GuardRole.POST)
                .withTerritoryId(Optional.of(t.id())).withPostId(t.posts().stream().findFirst().map(io.github.linusx1402.garrison.model.Post::id))
                .withCommander(Optional.of(player.getUUID())));
        guard.stopRiding();
        helper.assertTrue(Mounts.link(guard).unseatedAt() > 0, "the unseat is noticed");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(guard.getVehicle() == horse && Mounts.ridesOwnMount(guard),
                "a guard with a post remounts too, link " + Mounts.link(guard))).thenExecute(a::succeed);
    }

    private static void horseTooFar(GameTestArena a) {
        GameTestHelper helper = a.helper;
        ServerPlayer player = player(a);
        Horse[] h = new Horse[1];
        Guard guard = rider(a, player, h);
        Horse horse = h[0];
        guard.stopRiding();
        horse.setPos(a.centre.getX() + 2.5 + GarrisonConfig.REMOUNT_RADIUS.get() + 6, a.centre.getY(), a.centre.getZ() + 2.5);
        helper.startSequence().thenWaitUntil(() -> {
            MountLink link = Mounts.link(guard);
            helper.assertTrue(!link.wantsMount() && link.unseatedAt() == 0L, "out of reach: the wish ends, got " + link);
            helper.assertTrue(guard.getVehicle() == null, "the guard stays on foot");
        }).thenExecute(a::succeed);
    }

    private static void windowPassed(GameTestArena a) {
        GameTestHelper helper = a.helper;
        ServerPlayer player = player(a);
        Horse[] h = new Horse[1];
        Guard guard = rider(a, player, h);
        guard.stopRiding();
        long expired = Math.max(1L, guard.level().getGameTime() - GarrisonConfig.REMOUNT_TIMEOUT_TICKS.get() - 5);
        guard.setData(ModAttachments.MOUNT, Mounts.link(guard).withUnseatedAt(expired));
        helper.startSequence().thenWaitUntil(() -> {
            MountLink link = Mounts.link(guard);
            helper.assertTrue(!link.wantsMount() && link.unseatedAt() == 0L, "window passed: no remount, got " + link);
            helper.assertTrue(guard.getVehicle() == null, "the guard stays on foot");
        }).thenExecute(a::succeed);
    }

    private static void horseKilled(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        Horse[] h = new Horse[1];
        Guard guard = rider(helper, player, h)[0];
        h[0].kill(helper.getLevel());
        helper.succeedWhen(() -> {
            MountLink link = Mounts.link(guard);
            helper.assertTrue(link.horse().isEmpty() && !link.wantsMount() && link.unseatedAt() == 0L, "the link should be cleared, got " + link);
            helper.assertTrue(guard.getVehicle() == null && guard.isAlive(), "the guard is alive and on foot");
        });
    }

    private static void dismountOrder(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        Horse[] h = new Horse[1];
        Guard guard = rider(helper, player, h)[0];
        helper.assertTrue(GuardOrders.dismount(player, guard).success(), "dismount accepted");
        helper.assertTrue(Mounts.link(guard).unseatedAt() == 0L, "an ordered dismount is no unseat: " + Mounts.link(guard));
        helper.runAfterDelay(40, () -> {
            helper.assertTrue(guard.getVehicle() == null, "never remounts after the order");
            helper.assertTrue(Mounts.link(guard).horse().equals(Optional.of(h[0].getUUID())), "the horse stays linked");
            helper.succeed();
        });
    }

    private static void afterFight(GameTestArena a) {
        GameTestHelper helper = a.helper;
        ServerPlayer player = player(a);
        Horse[] h = new Horse[1];
        Guard guard = rider(a, player, h);
        Horse horse = h[0];
        Zombie zombie = a.spawn(EntityTypes.ZOMBIE, a.at(8, 2), z -> z.setNoAi(true));
        guard.stopRiding();
        guard.setTarget(zombie);
        helper.startSequence().thenIdle(30).thenExecute(() -> {
            helper.assertTrue(guard.getVehicle() == null, "no remount while it has a target");
            zombie.discard();
            guard.setTarget(null);
        }).thenWaitUntil(() -> helper.assertTrue(zombie.isRemoved() && guard.getVehicle() == horse,
                "after the fight, inside the window, it remounts; distance " + guard.distanceTo(horse) + ", link " + Mounts.link(guard)))
                .thenExecute(a::succeed);
    }

    private static void unloadedHorse(GameTestArena a) {
        GameTestHelper helper = a.helper;
        ServerPlayer player = player(a);
        Guard guard = a.spawn(GuardEntityType.GUARD.get(), a.at(2, 2), g -> {
            g.setPersistenceRequired();
            g.setData(ModAttachments.GUARD_DUTY, GuardDuty.UNASSIGNED.withCommander(Optional.of(player.getUUID())));
        });
        // A UUID no loaded entity has: the same as a horse in an unloaded chunk.
        guard.setData(ModAttachments.MOUNT, new MountLink(Optional.of(UUID.randomUUID()), true, Math.max(1L, guard.level().getGameTime())));
        helper.startSequence().thenWaitUntil(() -> {
            MountLink link = Mounts.link(guard);
            helper.assertTrue(!link.wantsMount() && link.unseatedAt() == 0L, "nothing to walk to: the wish ends, got " + link);
            helper.assertTrue(link.horse().isPresent(), "a horse that is merely not loaded stays linked");
        }).thenExecute(a::succeed);
    }

    private static void riderDeath(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        Horse[] h = new Horse[1];
        Guard guard = rider(helper, player, h)[0];
        MountLink before = Mounts.link(guard);
        guard.kill(helper.getLevel());
        helper.runAfterDelay(5, () -> {
            helper.assertTrue(h[0].isAlive(), "the horse lives");
            helper.assertTrue(Mounts.link(guard).horse().equals(before.horse()), "the guard's death leaves the link alone: " + Mounts.link(guard));
            helper.succeed();
        });
    }
}
