package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.ai.Seats;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import io.github.linusx1402.garrison.network.SnapshotFactory;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** The second guard on a camel: the order, the seats, what the boarding guard gives up. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class CamelBoardingGameTests {
    private CamelBoardingGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        GameTestArena.register(event, "second_guard_takes_back_seat", 300, CamelBoardingGameTests::backSeat);
        GameTestArena.register(event, "back_seat_boarder_loses_post", 300, CamelBoardingGameTests::losesPost);
        GameTestArena.register(event, "mount_order_shown_until_seated", 300, CamelBoardingGameTests::orderShown);
        GameTestArena.register(event, "cancel_mounting_leaves_duty_and_driver", 200, CamelBoardingGameTests::cancelHarmless);
        GameTestArena.register(event, "third_guard_refused", 100, CamelBoardingGameTests::thirdRefused);
        GameTestArena.register(event, "other_owners_camel_refused", 100, CamelBoardingGameTests::otherOwner);
        GameTestArena.register(event, "mount_card_prefers_free_mount", 100, CamelBoardingGameTests::cardPrefersFree);
        GameTestArena.register(event, "melee_guard_may_drive_or_ride_back", 400, CamelBoardingGameTests::meleeEitherSeat);
        GameTestArena.register(event, "gunner_dismount_gets_off", 100, CamelBoardingGameTests::gunnerDismount);
    }

    @SuppressWarnings("deprecation")
    private static ServerPlayer player(GameTestArena a) {
        ServerPlayer player = a.helper.makeMockServerPlayerInLevel();
        player.setPos(a.centre.getX() + 1.5, a.centre.getY(), a.centre.getZ() + 1.5);
        return player;
    }

    private static Guard guard(GameTestArena a, int x, int z, UUID owner, boolean ai) {
        return a.spawn(GuardEntityType.GUARD.get(), a.at(x, z), g -> {
            g.setData(ModAttachments.GUARD_DUTY, GuardDuty.UNASSIGNED.withCommander(Optional.of(owner)));
            if (!ai) g.setNoAi(true);
        });
    }

    /** A still, tamed, saddled camel of the player's. */
    private static Camel camel(GameTestArena a, int x, int z, ServerPlayer owner) {
        return a.spawn(EntityTypes.CAMEL, a.at(x, z), c -> {
            c.setNoAi(true);
            c.setTamed(true);
            c.setOwner(owner);
            c.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        });
    }

    /** Puts a guard in the front seat the way MountGoal leaves it. */
    private static void drive(GameTestArena a, Guard guard, Camel camel) {
        guard.setData(ModAttachments.MOUNT, new MountLink(Optional.of(camel.getUUID()), true, 0L));
        a.check(guard.startRiding(camel, true, true), "the driver should get on");
    }

    private static String refusal(GuardOrders.Result result) {
        return result.refusal() == null ? "" : ((TranslatableContents) result.refusal().getContents()).getKey();
    }

    private static boolean shows(ServerPlayer player, Guard guard) {
        return SnapshotFactory.orders(player, guard).guard().status().mountOrdered();
    }

    private static void orderShown(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, 6, 2, player);
        Guard front = guard(a, 2, 4, player.getUUID(), false);
        drive(a, front, camel);
        Guard second = guard(a, 2, 2, player.getUUID(), true);
        a.check(!shows(player, second), "no order yet");
        a.check(GuardOrders.mountHorse(player, second, camel.getUUID()).success(), "the back seat should be offered");
        a.check(shows(player, second), "the status shows the standing order");
        a.helper.startSequence().thenWaitUntil(() -> a.helper.assertTrue(Seats.gunner(camel).orElse(null) == second, "second guard sits behind"))
                .thenExecute(() -> {
                    a.check(!shows(player, second), "the order is done once it sits");
                    a.check(Seats.driver(camel).orElse(null) == front, "the first one still drives");
                }).thenExecute(a::succeed);
    }

    private static void cancelHarmless(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, 14, 2, player);
        Guard front = guard(a, 12, 4, player.getUUID(), false);
        drive(a, front, camel);
        Guard second = guard(a, 2, 2, player.getUUID(), true);
        var duty = second.getData(ModAttachments.GUARD_DUTY);
        var frontLink = Mounts.link(front);
        a.check(GuardOrders.mountHorse(player, second, camel.getUUID()).success(), "the back seat should be offered");
        a.check(shows(player, second), "the status shows the standing order");
        a.check(GuardOrders.dismount(player, second).success(), "cancelling is allowed");
        a.check(!shows(player, second), "the status clears after the cancel");
        a.check(duty.equals(second.getData(ModAttachments.GUARD_DUTY)), "the duty is untouched");
        a.check(Seats.driver(camel).orElse(null) == front && frontLink.equals(Mounts.link(front)), "the driver and its link are untouched");
        a.helper.startSequence().thenIdle(60).thenExecute(() -> {
            a.check(second.getVehicle() == null, "the cancelled guard stays on foot");
            a.check(Seats.driver(camel).orElse(null) == front && Seats.gunner(camel).isEmpty(), "nobody else boarded");
            a.check(!shows(player, second), "still no order");
        }).thenExecute(a::succeed);
    }

    private static void backSeat(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, 6, 2, player);
        Guard front = guard(a, 2, 4, player.getUUID(), false);
        drive(a, front, camel);
        Guard second = guard(a, 2, 2, player.getUUID(), true);
        a.check(GuardOrders.mountHorse(player, second, camel.getUUID()).success(), "the back seat should be offered");
        a.helper.startSequence().thenWaitUntil(() -> {
            a.helper.assertTrue(Seats.gunner(camel).orElse(null) == second, "the second guard should sit behind");
            a.helper.assertTrue(Seats.driver(camel).orElse(null) == front, "the first one still drives");
            MountLink link = Mounts.link(second);
            a.helper.assertTrue(link.gunner() && link.wantsMount() && link.horse().equals(Optional.of(camel.getUUID())),
                    "the back guard is linked as gunner, got " + link);
            a.helper.assertTrue(!Mounts.link(front).gunner(), "the driver is no gunner");
        }).thenExecute(a::succeed);
    }

    private static void losesPost(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, 6, 2, player);
        Guard front = guard(a, 2, 4, player.getUUID(), false);
        drive(a, front, camel);
        Guard second = guard(a, 2, 2, player.getUUID(), true);
        UUID territory = UUID.randomUUID();
        second.setData(ModAttachments.GUARD_DUTY, second.getData(ModAttachments.GUARD_DUTY).withRole(GuardRole.POST)
                .withTerritoryId(Optional.of(territory)).withPostId(Optional.of(UUID.randomUUID())));
        a.check(GuardOrders.mountHorse(player, second, camel.getUUID()).success(), "the back seat should be offered");
        a.helper.startSequence().thenWaitUntil(() -> {
            a.helper.assertTrue(Seats.gunner(camel).orElse(null) == second, "the second guard should sit behind");
            GuardDuty duty = second.getData(ModAttachments.GUARD_DUTY);
            a.helper.assertTrue(duty.role() == GuardRole.HOME && duty.postId().isEmpty() && duty.territoryId().isEmpty(),
                    "its post is given up, got " + duty);
        }).thenExecute(() -> {
            a.check(GuardOrders.dismount(player, second).success(), "dismount accepted");
            a.check(second.getVehicle() == null, "it gets off");
            GuardDuty duty = second.getData(ModAttachments.GUARD_DUTY);
            a.check(duty.postId().isEmpty() && duty.territoryId().isEmpty(), "no duty after dismounting, got " + duty);
            a.succeed();
        });
    }

    private static void thirdRefused(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, 6, 2, player);
        drive(a, guard(a, 2, 4, player.getUUID(), false), camel);
        Guard back = guard(a, 3, 4, player.getUUID(), false);
        back.setData(ModAttachments.MOUNT, new MountLink(Optional.of(camel.getUUID()), true, 0L, true));
        a.check(back.startRiding(camel, true, true), "the second guard gets on");
        Guard third = guard(a, 2, 2, player.getUUID(), false);
        String result = refusal(GuardOrders.mountHorse(player, third, camel.getUUID()));
        a.check(result.endsWith("order.horse_ridden"), "a full camel stays ridden, got " + result);
        a.check(DutyState.of(third).mountTarget() == null, "no walk was ordered");
        a.succeed();
    }

    private static void otherOwner(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, 6, 2, player);
        drive(a, guard(a, 2, 4, UUID.randomUUID(), false), camel);
        Guard second = guard(a, 2, 2, player.getUUID(), false);
        String result = refusal(GuardOrders.mountHorse(player, second, camel.getUUID()));
        a.check(result.endsWith("order.horse_ridden"), "a guard the player cannot command keeps its camel, got " + result);
        a.check(DutyState.of(second).mountTarget() == null, "no walk was ordered");
        a.succeed();
    }

    private static void cardPrefersFree(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel ridden = camel(a, 4, 2, player);
        drive(a, guard(a, 2, 4, player.getUUID(), false), ridden);
        Camel free = camel(a, 10, 2, player);
        Guard second = guard(a, 2, 2, player.getUUID(), false);
        a.check(GuardOrders.mount(player, second).success(), "the card is accepted");
        a.check(DutyState.of(second).mountTarget() != null && DutyState.of(second).mountTarget().horse().equals(free.getUUID()),
                "a free camel comes before the nearer back seat");
        DutyState.of(second).setMountTarget(null);
        free.discard();
        a.check(GuardOrders.mount(player, second).success(), "the card is accepted with only a back seat left");
        a.check(DutyState.of(second).mountTarget() != null && DutyState.of(second).mountTarget().horse().equals(ridden.getUUID()),
                "the back seat is the fallback");
        a.succeed();
    }

    private static void meleeEitherSeat(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, 6, 2, player);
        Guard first = guard(a, 2, 2, player.getUUID(), true);
        Guard second = guard(a, 2, 4, player.getUUID(), true);
        first.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        second.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        a.check(GuardOrders.mountHorse(player, first, camel.getUUID()).success(), "a sword guard may take the front");
        a.helper.startSequence().thenWaitUntil(() ->
                a.helper.assertTrue(Seats.driver(camel).orElse(null) == first, "the sword guard drives")
        ).thenExecute(() -> a.check(GuardOrders.mountHorse(player, second, camel.getUUID()).success(), "a sword guard may take the back"))
        .thenWaitUntil(() ->
                a.helper.assertTrue(Seats.gunner(camel).orElse(null) == second && Mounts.link(second).gunner(), "the second sword guard sits behind")
        ).thenExecute(a::succeed);
    }

    private static void gunnerDismount(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, 6, 2, player);
        Guard front = guard(a, 2, 4, player.getUUID(), false);
        drive(a, front, camel);
        Guard back = guard(a, 3, 4, player.getUUID(), false);
        back.setData(ModAttachments.MOUNT, new MountLink(Optional.of(camel.getUUID()), true, 0L, true));
        a.check(back.startRiding(camel, true, true), "the gunner gets on");
        a.check(GuardOrders.mount(player, back).success() && DutyState.of(back).mountTarget() == null && back.getVehicle() == camel,
                "Mount on a gunner does nothing");
        a.check(GuardOrders.dismount(player, back).success(), "dismount accepted");
        a.check(back.getVehicle() == null, "the gunner gets off");
        a.check(front.getVehicle() == camel, "the driver stays");
        MountLink link = Mounts.link(back);
        a.check(!link.wantsMount() && !link.gunner(), "no wish and no seat left, got " + link);
        a.succeed();
    }
}
