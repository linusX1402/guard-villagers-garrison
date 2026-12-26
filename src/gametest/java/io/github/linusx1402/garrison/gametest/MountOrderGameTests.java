package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.ai.MountGoal;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.network.GuardAction;
import io.github.linusx1402.garrison.network.GuardActionPayload;
import io.github.linusx1402.garrison.network.ServerHandlers;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** The Mount and Dismount orders and {@link MountGoal} (B1-3). */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class MountOrderGameTests {
    private MountOrderGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        GameTestArena.register(event, "mount_order_walks_and_mounts", 200, MountOrderGameTests::walksAndMounts);
        // Its own arena: a horse of a neighbouring test within the search radius would count.
        GameTestArena.register(event, "mount_order_refuses_unusable", 100, MountOrderGameTests::refusesUnusable);
        GameTestArena.register(event, "mount_order_prefers_own_horse", 200, MountOrderGameTests::prefersOwnHorse);
        GameTestArena.register(event, "mount_order_leashed_to_orderer", 200, MountOrderGameTests::leashedToOrderer);
        register(event, "mount_order_already_riding", 100, MountOrderGameTests::alreadyRiding);
        GameTestArena.register(event, "mount_order_stale_target_cleared", 100, MountOrderGameTests::staleTarget);
        GameTestArena.register(event, "mount_order_dismount", 100, MountOrderGameTests::dismounts);
        GameTestArena.register(event, "mount_order_gives_up", 100, MountOrderGameTests::givesUp);
        register(event, "mount_order_village_refused", 100, MountOrderGameTests::villageRefused);
        GameTestArena.register(event, "mount_order_picked_horse", 400, MountOrderGameTests::pickedHorse);
        GameTestArena.register(event, "mount_order_picked_refusals", 100, MountOrderGameTests::pickedRefusals);
        register(event, "mount_order_packets", 100, MountOrderGameTests::packets);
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

    private static Guard guard(GameTestHelper helper, ServerPlayer owner, BlockPos at) {
        Guard guard = helper.spawn(GuardEntityType.GUARD.get(), at);
        guard.setPersistenceRequired();
        guard.setData(ModAttachments.GUARD_DUTY, GuardDuty.UNASSIGNED.withCommander(Optional.of(owner.getUUID())));
        return guard;
    }

    /** A still horse; tamed and saddled unless the test spoils one of them. */
    private static Horse horse(GameTestHelper helper, BlockPos at, ServerPlayer owner) {
        Horse horse = helper.spawn(EntityTypes.HORSE, at);
        horse.setNoAi(true);
        horse.setTamed(true);
        if (owner != null) horse.setOwner(owner);
        horse.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        return horse;
    }

    private static boolean pending(Guard guard) {
        return DutyState.of(guard).mountTarget() != null;
    }

    /** The mock player stands in the arena, next to the guard. */
    @SuppressWarnings("deprecation")
    private static ServerPlayer player(GameTestArena a) {
        ServerPlayer player = a.helper.makeMockServerPlayerInLevel();
        player.setPos(a.centre.getX() + 1.5, a.centre.getY(), a.centre.getZ() + 1.5);
        return player;
    }

    private static Guard guard(GameTestArena a, ServerPlayer owner, BlockPos at) {
        return a.spawn(GuardEntityType.GUARD.get(), at,
                g -> g.setData(ModAttachments.GUARD_DUTY, GuardDuty.UNASSIGNED.withCommander(Optional.of(owner.getUUID()))));
    }

    private static Horse horse(GameTestArena a, BlockPos at, ServerPlayer owner) {
        return a.spawn(EntityTypes.HORSE, at, horse -> {
            horse.setNoAi(true);
            horse.setTamed(true);
            horse.setOwner(owner);
            horse.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        });
    }

    private static void walksAndMounts(GameTestArena a) {
        GameTestHelper helper = a.helper;
        ServerPlayer player = player(a);
        Guard guard = guard(a, player, a.at(2, 2));
        Horse horse = horse(a, a.at(8, 2), player);
        helper.assertTrue(GuardOrders.mount(player, guard).success(), "the order should be accepted");
        helper.assertTrue(pending(guard) && !Mounts.link(guard).wantsMount(), "the order should be pending, the want is set only on mounting");
        helper.assertTrue(guard.getVehicle() == null, "no teleport: the guard still stands on the ground");
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(guard.getVehicle() == horse, "the guard should ride the horse");
            helper.assertTrue(Mounts.ridesOwnMount(guard), "the horse should be its own mount");
            helper.assertTrue(Mounts.link(guard).equals(new MountLink(Optional.of(horse.getUUID()), true, 0L)),
                    "the link should name the horse, got " + Mounts.link(guard));
            helper.assertTrue(horse.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED)
                    .getModifier(Mounts.SPEED_ID) != null, "the speed modifier should be present");
            helper.assertTrue(!pending(guard), "the target should be cleared");
        }).thenExecute(a::succeed);
    }

    private static void prefersOwnHorse(GameTestArena a) {
        GameTestHelper helper = a.helper;
        ServerPlayer player = player(a);
        Guard guard = guard(a, player, a.at(2, 2));
        Horse near = horse(a, a.at(4, 2), player);
        Horse own = horse(a, a.at(9, 2), player);
        guard.setData(ModAttachments.MOUNT, MountLink.EMPTY.withHorse(Optional.of(own.getUUID())));
        helper.assertTrue(GuardOrders.mount(player, guard).success(), "accepted");
        helper.assertTrue(DutyState.of(guard).mountTarget().horse().equals(own.getUUID()), "the own linked horse is the target, not the nearer one");
        helper.assertTrue(near.isAlive(), "setup");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(guard.getVehicle() == own, "the guard should ride its own horse"))
                .thenExecute(a::succeed);
    }


    /** The horse the player clicked, not the nearest; picking another one later makes the guard change horses. */
    private static void pickedHorse(GameTestArena a) {
        GameTestHelper helper = a.helper;
        ServerPlayer player = player(a);
        Guard guard = guard(a, player, a.at(2, 2));
        Horse near = horse(a, a.at(4, 2), player);
        Horse picked = horse(a, a.at(9, 2), player);
        helper.assertTrue(GuardOrders.mountHorse(player, guard, picked.getUUID()).success(), "accepted");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(guard.getVehicle() == picked && Mounts.ridesOwnMount(guard), "the guard should ride the picked horse"))
                .thenExecute(() -> {
                    String again = refusal(GuardOrders.mountHorse(player, guard, picked.getUUID()));
                    helper.assertTrue(again.endsWith("horse_already_ridden"), "the horse it rides, got " + again);
                    helper.assertTrue(guard.getVehicle() == picked, "a refused order leaves it in the saddle");
                    helper.assertTrue(GuardOrders.mountHorse(player, guard, near.getUUID()).success(), "another horse is accepted");
                    helper.assertTrue(guard.getVehicle() == null, "it gets off the first horse");
                })
                .thenWaitUntil(() -> helper.assertTrue(guard.getVehicle() == near && Mounts.ridesOwnMount(guard), "the guard should have changed horses"))
                .thenExecute(a::succeed);
    }

    /** Each problem has its own message, and a refused order leaves nothing behind. */
    private static void pickedRefusals(GameTestArena a) {
        ServerPlayer player = player(a);
        ServerPlayer stranger = player(a);
        Guard guard = guard(a, player, a.at(2, 2));
        Horse horse = horse(a, a.at(5, 4), player);

        horse.setTamed(false);
        refusesPicked(a, player, guard, horse.getUUID(), "horse_not_tame");
        horse.setTamed(true);
        horse.setItemSlot(EquipmentSlot.SADDLE, ItemStack.EMPTY);
        refusesPicked(a, player, guard, horse.getUUID(), "horse_not_saddled");
        horse.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        horse.setBaby(true);
        refusesPicked(a, player, guard, horse.getUUID(), "horse_baby");
        horse.setBaby(false);
        horse.setOwner(stranger);
        refusesPicked(a, player, guard, horse.getUUID(), "horse_not_yours");
        horse.setOwner(player);
        horse.setLeashedTo(stranger, true);
        refusesPicked(a, player, guard, horse.getUUID(), "horse_leashed");
        horse.removeLeash();
        Guard rider = guard(a, player, a.at(5, 4));
        a.check(rider.startRiding(horse, true, false), "setup: another passenger on the horse");
        refusesPicked(a, player, guard, horse.getUUID(), "horse_ridden");
        rider.stopRiding();
        rider.setData(ModAttachments.MOUNT, new MountLink(Optional.of(horse.getUUID()), true, 0L));
        refusesPicked(a, player, guard, horse.getUUID(), "horse_taken");
        rider.discard();
        var donkey = a.spawn(EntityTypes.DONKEY, a.at(7, 4), d -> d.setNoAi(true));
        refusesPicked(a, player, guard, donkey.getUUID(), "horse_wrong_kind");
        refusesPicked(a, player, guard, java.util.UUID.randomUUID(), "horse_gone");
        a.check(GuardOrders.mountHorse(player, guard, horse.getUUID()).success(), "with nothing wrong the same horse is accepted");
        a.succeed();
    }

    private static void refusesPicked(GameTestArena a, ServerPlayer player, Guard guard, java.util.UUID horse, String key) {
        String got = refusal(GuardOrders.mountHorse(player, guard, horse));
        a.check(got.endsWith("order." + key), "expected " + key + ", got " + got);
        a.check(!pending(guard) && !Mounts.link(guard).wantsMount(), "a refused order leaves no state: " + key);
    }

    private static void leashedToOrderer(GameTestArena a) {
        GameTestHelper helper = a.helper;
        ServerPlayer player = player(a);
        Guard guard = guard(a, player, a.at(2, 2));
        Horse horse = horse(a, a.at(8, 2), player);
        horse.setLeashedTo(player, true);
        helper.assertTrue(GuardOrders.mount(player, guard).success(), "a horse leashed to the orderer is accepted");
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(guard.getVehicle() == horse, "the guard should still mount it on the walk"))
                .thenExecute(a::succeed);
    }

    private static void alreadyRiding(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        Guard guard = guard(helper, player, new BlockPos(2, 1, 2));
        Horse other = horse(helper, new BlockPos(2, 1, 2), player);
        Horse near = horse(helper, new BlockPos(6, 1, 2), player);
        guard.startRiding(other, true, false);
        helper.assertTrue(!Mounts.ridesOwnMount(guard), "setup: not its linked horse");
        GuardOrders.Result result = GuardOrders.mount(player, guard);
        helper.assertTrue(!result.success() && refusal(result).endsWith("already_riding"), "refused with already_riding, got " + refusal(result));
        helper.assertTrue(!pending(guard) && near.isAlive(), "no order is left behind");
        helper.succeed();
    }

    private static void staleTarget(GameTestArena a) {
        ServerPlayer player = player(a);
        Guard guard = guard(a, player, a.at(2, 2));
        Horse target = horse(a, a.at(9, 2), player);
        Horse other = horse(a, a.at(2, 2), player);
        long old = a.level.getGameTime() - GarrisonConfig.MOUNT_WALK_TIMEOUT_TICKS.get() - 5;
        DutyState.of(guard).setMountTarget(new MountGoal.Target(target.getUUID(), old, player.getUUID()));
        guard.startRiding(other, true, false);
        a.helper.startSequence().thenIdle(5).thenExecute(() -> {
            a.check(!pending(guard), "a target the guard can no longer act on (it rides something else) is cleared");
            a.succeed();
        });
    }

    private static void refusesUnusable(GameTestArena a) {
        ServerPlayer player = player(a);
        ServerPlayer stranger = player(a);
        Guard guard = guard(a, player, a.at(2, 2));
        a.check(refusal(GuardOrders.mount(player, guard)).endsWith("no_horse_nearby"), "no horse at all");

        Horse untamed = horse(a, a.at(4, 4), null);
        untamed.setTamed(false);
        Horse unsaddled = horse(a, a.at(5, 4), player);
        unsaddled.setItemSlot(EquipmentSlot.SADDLE, ItemStack.EMPTY);
        Horse ridden = horse(a, a.at(6, 4), player);
        ridden.setNoAi(true);
        Horse foreign = horse(a, a.at(7, 4), stranger);
        a.check(guard.getUUID() != null && ridden.getPassengers().isEmpty(), "setup");
        Guard rider = guard(a, player, a.at(6, 4));
        a.check(rider.startRiding(ridden, true, false), "setup: another passenger on the horse");
        a.check(untamed.isAlive() && unsaddled.isAlive() && foreign.isAlive(), "setup");

        var result = GuardOrders.mount(player, guard);
        a.check(!result.success() && refusal(result).endsWith("horse_not_usable"),
                "untamed, unsaddled, ridden and foreign horses are all unusable, got " + refusal(result));
        a.check(!pending(guard) && !Mounts.link(guard).wantsMount(), "a refused order leaves no state");

        Horse far = horse(a, a.at(2 + GarrisonConfig.MOUNT_SEARCH_RADIUS.get() + 4, 2), player);
        a.check(far.isAlive() && refusal(GuardOrders.mount(player, guard)).endsWith("horse_not_usable"),
                "a usable horse beyond the radius does not count");
        a.succeed();
    }


    private static void dismounts(GameTestArena a) {
        ServerPlayer player = player(a);
        Guard guard = guard(a, player, a.at(2, 2));
        Horse horse = horse(a, a.at(2, 2), player);
        guard.setData(ModAttachments.MOUNT, MountLink.EMPTY.withHorse(Optional.of(horse.getUUID())).withWants(true));
        guard.startRiding(horse, true, false);
        Mounts.ensureModifiers(guard);
        a.check(Mounts.ridesOwnMount(guard), "setup");
        a.check(GuardOrders.mount(player, guard).success() && guard.getVehicle() == horse, "mounting again is a no-op");
        a.check(GuardOrders.dismount(player, guard).success(), "dismount accepted");
        a.check(guard.getVehicle() == null && horse.isAlive(), "the guard is on foot, the horse stays");
        MountLink link = Mounts.link(guard);
        a.check(link.horse().equals(Optional.of(horse.getUUID())) && !link.wantsMount(), "the horse stays linked, the want is gone: " + link);
        a.helper.startSequence().thenIdle(2).thenExecute(() -> {
            a.check(horse.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED)
                    .getModifier(Mounts.SPEED_ID) == null, "the speed modifier is gone");
            a.check(guard.getVehicle() == null, "no remount");
            a.check(GuardOrders.dismount(player, guard).success(), "dismounting on foot is a no-op");
            a.succeed();
        });
    }

    private static void givesUp(GameTestArena a) {
        GameTestHelper helper = a.helper;
        ServerPlayer player = player(a);
        Guard guard = guard(a, player, a.at(2, 2));
        Horse horse = horse(a, a.at(9, 2), player);
        helper.assertTrue(GuardOrders.mount(player, guard).success(), "accepted");
        long old = helper.getLevel().getGameTime() - GarrisonConfig.MOUNT_WALK_TIMEOUT_TICKS.get() - 5;
        DutyState.of(guard).setMountTarget(new MountGoal.Target(horse.getUUID(), old, null));
        helper.startSequence().thenWaitUntil(() -> {
            helper.assertTrue(!pending(guard), "the target should be given up after the timeout");
            helper.assertTrue(!Mounts.link(guard).wantsMount() && guard.getVehicle() == null, "the want is cleared, the guard is on foot");
        }).thenExecute(() -> {
            // An ineligible horse also ends the order.
            helper.assertTrue(GuardOrders.mount(player, guard).success(), "a new order is accepted again");
            horse.setItemSlot(EquipmentSlot.SADDLE, ItemStack.EMPTY);
        }).thenWaitUntil(() -> helper.assertTrue(!pending(guard) && !Mounts.link(guard).wantsMount(), "an unsaddled horse ends the order"))
                .thenExecute(a::succeed);
    }
    private static void villageRefused(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        GarrisonData data = GarrisonData.get(helper.getLevel().getServer());
        Settlement s = data.registerSettlement(SettlementKind.VILLAGE, helper.getLevel().dimension(), helper.absolutePos(new BlockPos(2, 1, 2)), 1);
        Guard guard = helper.spawn(GuardEntityType.GUARD.get(), new BlockPos(2, 1, 2));
        guard.setPersistenceRequired();
        guard.setData(ModAttachments.GUARD_DUTY, GuardDuty.UNASSIGNED.withMembership(Membership.NONE.joined(s.id(), 1L)));
        Horse horse = horse(helper, new BlockPos(4, 1, 2), player);
        helper.assertTrue(horse.isAlive(), "setup");
        var result = GuardOrders.mount(player, guard);
        var undo = GuardOrders.dismount(player, guard);
        data.removeSettlement(s.id());
        helper.assertTrue(!result.success() && refusal(result).endsWith("village_no_mount"), "a village guard is refused, got " + refusal(result));
        helper.assertTrue(!undo.success(), "dismount is refused too");
        helper.assertTrue(!pending(guard), "no state");
        helper.succeed();
    }

    private static void packets(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        Guard guard = guard(helper, player, new BlockPos(2, 1, 2));
        Horse horse = horse(helper, new BlockPos(5, 1, 2), player);
        helper.assertTrue(horse.isAlive(), "setup");
        ServerHandlers.onGuardAction(player, new GuardActionPayload(guard.getId(), Optional.empty(), new GuardAction.Mount()));
        helper.assertTrue(pending(guard), "the Mount packet starts the order");
        ServerHandlers.onGuardAction(player, new GuardActionPayload(guard.getId(), Optional.empty(), new GuardAction.Dismount()));
        helper.assertTrue(!pending(guard) && !Mounts.link(guard).wantsMount(), "the Dismount packet ends it");
        // Out of reach: refused by the shared reach check, nothing changes.
        Vec3 far = helper.absoluteVec(new Vec3(1.5, 1, 1.5)).add(100, 0, 0);
        player.setPos(far.x, far.y, far.z);
        ServerHandlers.onGuardAction(player, new GuardActionPayload(guard.getId(), Optional.empty(), new GuardAction.Mount()));
        helper.assertTrue(!pending(guard), "a sender out of reach cannot give the order");
        // A stranger without authority is refused.
        ServerPlayer stranger = player(helper);
        ServerHandlers.onGuardAction(stranger, new GuardActionPayload(guard.getId(), Optional.empty(), new GuardAction.Mount()));
        helper.assertTrue(!pending(guard), "a stranger cannot give the order");
        helper.succeed();
    }

    private static String refusal(GuardOrders.Result result) {
        return result.refusal() == null ? "" : ((net.minecraft.network.chat.contents.TranslatableContents) result.refusal().getContents()).getKey();
    }
}
