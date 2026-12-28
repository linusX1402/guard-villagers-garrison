package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.ai.Seats;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.settlement.Memberships;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.GlobalPos;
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
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** Swapping places on a camel and what happens to the duty when the driver goes. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class CamelSuccessionGameTests {
    private CamelSuccessionGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        GameTestArena.register(event, "swap_moves_duty_and_seats", 100, CamelSuccessionGameTests::swap);
        GameTestArena.register(event, "driver_death_gunner_takes_post", 100, CamelSuccessionGameTests::driverDies);
        GameTestArena.register(event, "driver_dismount_gunner_takes_over", 100, CamelSuccessionGameTests::driverDismounts);
        GameTestArena.register(event, "driver_returns_in_window_gets_front", 400, CamelSuccessionGameTests::driverReturns);
        GameTestArena.register(event, "window_expired_gunner_keeps_camel", 300, CamelSuccessionGameTests::windowExpired);
        GameTestArena.register(event, "post_has_exactly_one_holder", 100, CamelSuccessionGameTests::oneHolder);
        GameTestArena.register(event, "post_passes_to_fellow_member_other_owner", 100, CamelSuccessionGameTests::postToFellowMember);
        GameTestArena.register(event, "camp_duty_not_passed_to_other_owner", 100, CamelSuccessionGameTests::campNotPassed);
        GameTestArena.register(event, "swap_action_refused_without_permission", 100, CamelSuccessionGameTests::refused);
    }

    /** The post both tests give to the driver. */
    private static final UUID POST = new UUID(7, 7);

    @SuppressWarnings("deprecation")
    private static ServerPlayer player(GameTestArena a) {
        ServerPlayer player = a.helper.makeMockServerPlayerInLevel();
        player.setPos(a.centre.getX() + 1.5, a.centre.getY(), a.centre.getZ() + 1.5);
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

    private static GuardDuty post(GameTestArena a, UUID owner) {
        return GuardDuty.UNASSIGNED.withCommander(Optional.of(owner)).withRole(GuardRole.POST).withPostId(Optional.of(POST))
                .withHome(Optional.of(GlobalPos.of(a.level.dimension(), a.at(6, 2))));
    }

    private static Guard guard(GameTestArena a, int x, UUID owner, GuardDuty duty, boolean ai) {
        return a.spawn(GuardEntityType.GUARD.get(), a.at(x, 3), g -> {
            g.setData(ModAttachments.GUARD_DUTY, duty);
            if (!ai) g.setNoAi(true);
        });
    }

    private static void seat(GameTestArena a, Guard guard, Camel camel, boolean gunner) {
        guard.setData(ModAttachments.MOUNT, new MountLink(Optional.of(camel.getUUID()), true, 0L, gunner));
        a.check(guard.startRiding(camel, true, true), "the guard should get on");
    }

    /** The driver holds the post, the gunner has none, both sit on the camel. */
    private static Guard[] pair(GameTestArena a, ServerPlayer player, Camel camel, boolean driverAi) {
        UUID owner = player.getUUID();
        Guard driver = guard(a, 2, owner, post(a, owner), driverAi);
        Guard gunner = guard(a, 3, owner, GuardDuty.UNASSIGNED.withCommander(Optional.of(owner)).withRole(GuardRole.HOME), false);
        seat(a, driver, camel, false);
        seat(a, gunner, camel, true);
        return new Guard[] {driver, gunner};
    }

    private static boolean holds(Guard guard) {
        return guard.getData(ModAttachments.GUARD_DUTY).postId().equals(Optional.of(POST));
    }

    /**
     * A duty that lasts over time, for the tests that wait: the made-up post would be dropped at the first duty check, because
     * there is no such place.
     */
    private static void stay(GameTestArena a, Guard guard) {
        guard.setData(ModAttachments.GUARD_DUTY, guard.getData(ModAttachments.GUARD_DUTY).withPostId(Optional.empty()).withRole(GuardRole.STAY));
    }

    private static boolean stays(Guard guard) {
        return guard.getData(ModAttachments.GUARD_DUTY).role() == GuardRole.STAY;
    }

    private static void swap(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, player);
        Guard[] g = pair(a, player, camel, false);
        g[0].setFollowing(true);
        a.check(GuardOrders.swapSeats(player, g[1]).success(), "the swap is accepted for the guard behind");
        a.check(camel.getPassengers().equals(List.of(g[1], g[0])), "the seats are exchanged");
        a.check(g[0].getVehicle() == camel && g[1].getVehicle() == camel, "nobody got off");
        a.check(holds(g[1]) && !holds(g[0]), "the post moved to the new driver");
        a.check(g[1].getData(ModAttachments.GUARD_DUTY).role() == GuardRole.POST && g[1].isFollowing() && !g[0].isFollowing(),
                "role and follow state moved");
        a.check(!Mounts.link(g[1]).gunner() && Mounts.link(g[0]).gunner(), "the gunner flags swapped");
        a.check(a.data().rosterEntry(g[1].getUUID()).map(e -> e.post().isPresent() && e.mounted()).orElse(false)
                && a.data().rosterEntry(g[0].getUUID()).map(e -> e.post().isEmpty() && e.mounted()).orElse(false),
                "roster entries follow, both still mounted");
        a.check(GuardOrders.swapSeats(player, g[0]).success() && holds(g[0]) && !holds(g[1]), "swapping back returns the post");
        a.succeed();
    }

    private static void driverDies(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, player);
        Guard[] g = pair(a, player, camel, false);
        g[0].kill(a.level);
        a.check(camel.getFirstPassenger() == g[1], "the gunner moved to the front");
        a.check(holds(g[1]), "and holds the post");
        MountLink link = Mounts.link(g[1]);
        a.check(!link.gunner() && link.wantsMount() && Mounts.ridesOwnMount(g[1]), "it is the driver now, got " + link);
        a.check(a.data().rosterEntry(g[0].getUUID()).isEmpty(), "the dead guard has no roster entry");
        a.check(a.data().rosterEntry(g[1].getUUID()).map(e -> e.post().equals(Optional.of(POST))).orElse(false), "the post is on the new roster entry");
        a.succeed();
    }

    private static void driverDismounts(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, player);
        Guard[] g = pair(a, player, camel, false);
        a.check(GuardOrders.dismount(player, g[0]).success(), "dismount accepted");
        a.check(g[0].getVehicle() == null && camel.getFirstPassenger() == g[1], "the driver is off, the gunner in front");
        a.check(holds(g[1]) && !holds(g[0]), "the post moved, the one on foot has none");
        a.check(!Mounts.link(g[1]).gunner() && Mounts.ridesOwnMount(g[1]), "the gunner is the driver now");
        a.check(!Mounts.link(g[0]).wantsMount(), "the one that got off does not want back on");
        a.succeed();
    }

    private static void driverReturns(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, player);
        Guard[] g = pair(a, player, camel, true);
        stay(a, g[0]);
        g[0].stopRiding();
        a.check(camel.getFirstPassenger() == g[1] && Seats.steersForDriver(g[1]), "the gunner steers during the window");
        a.check(stays(g[0]) && !stays(g[1]), "the driver keeps the duty, the steering gunner takes none");
        a.helper.startSequence().thenWaitUntil(() -> {
            a.helper.assertTrue(g[0].getVehicle() == camel, "the driver is not back yet");
            a.helper.assertTrue(camel.getFirstPassenger() == g[0], "it should get the front seat");
        }).thenExecute(() -> {
            a.check(camel.getPassengers().get(1) == g[1] && Mounts.link(g[1]).gunner(), "the gunner sits behind again");
            a.check(!Mounts.link(g[0]).gunner() && stays(g[0]) && !stays(g[1]), "the duty never left the driver");
            a.succeed();
        });
    }

    private static void windowExpired(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, player);
        // No AI: the driver cannot walk back.
        Guard[] g = pair(a, player, camel, false);
        stay(a, g[0]);
        g[0].stopRiding();
        // The unseat happened almost a whole window ago.
        g[0].setData(ModAttachments.MOUNT, Mounts.link(g[0]).withUnseatedAt(a.level.getGameTime() - GarrisonConfig.REMOUNT_TIMEOUT_TICKS.get() + 10));
        a.helper.startSequence().thenWaitUntil(() -> {
            a.helper.assertTrue(stays(g[1]), "the window is not over yet");
        }).thenExecute(() -> {
            a.check(!stays(g[0]), "the one on foot lost it");
            MountLink link = Mounts.link(g[1]);
            a.check(camel.getFirstPassenger() == g[1] && !link.gunner() && link.wantsMount(), "the gunner has the camel for good, got " + link);
            a.check(!Mounts.link(g[0]).wantsMount(), "the driver's wish ended");
            a.succeed();
        });
    }

    private static void oneHolder(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, player);
        Guard[] g = pair(a, player, camel, false);
        for (int i = 0; i < 3; i++) {
            a.check(GuardOrders.swapSeats(player, g[0]).success(), "swap " + i);
            a.check((holds(g[0]) ? 1 : 0) + (holds(g[1]) ? 1 : 0) == 1, "exactly one holder after swap " + i);
            long inRoster = java.util.stream.Stream.of(g).filter(x -> a.data().rosterEntry(x.getUUID()).map(e -> e.post().isPresent()).orElse(false)).count();
            a.check(inRoster == 1, "exactly one roster entry holds it after swap " + i);
        }
        Guard driver = Seats.driver(camel).orElseThrow();
        Guard other = Seats.gunner(camel).orElseThrow();
        a.check(GuardOrders.dismount(player, driver).success(), "dismount");
        a.check((holds(driver) ? 1 : 0) + (holds(other) ? 1 : 0) == 1 && holds(other), "one holder after the hand-over");
        a.succeed();
    }

    private static void refused(GameTestArena a) {
        ServerPlayer player = player(a);
        ServerPlayer stranger = player(a);
        Camel camel = camel(a, player);
        Guard[] g = pair(a, player, camel, false);
        List<net.minecraft.world.entity.Entity> before = camel.getPassengers();
        a.check(!GuardOrders.swapSeats(stranger, g[0]).success() && !GuardOrders.swapSeats(stranger, g[1]).success(), "a stranger is refused");
        a.check(camel.getPassengers().equals(before) && holds(g[0]), "nothing changed");
        a.check(GuardOrders.swapSeats(player, g[0]).success(), "the owner may");
        a.succeed();
    }

    /** Both guards are members of {@code s}, with different owners; the driver has {@code duty}. */
    private static Guard[] fellows(GameTestArena a, Camel camel, Settlement s, GuardDuty driverDuty, UUID otherOwner) {
        long now = Rosters.now(a.level.getServer());
        Guard driver = guard(a, 2, null, Memberships.joined(driverDuty, s.id(), now), false);
        Guard gunner = guard(a, 3, null, Memberships.joined(GuardDuty.UNASSIGNED.withCommander(Optional.of(otherOwner)).withRole(GuardRole.HOME), s.id(), now), false);
        seat(a, driver, camel, false);
        seat(a, gunner, camel, true);
        return new Guard[] {driver, gunner};
    }

    /** Rule B2: a post is a settlement duty, so it passes to a fellow member whose owner is someone else. */
    private static void postToFellowMember(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, player);
        Settlement s = a.data().registerSettlement(SettlementKind.VILLAGE, a.level.dimension(), a.at(0, 0), 1);
        try {
            UUID ownerA = player.getUUID();
            UUID ownerB = UUID.randomUUID();
            Guard[] g = fellows(a, camel, s, post(a, ownerA), ownerB);
            g[0].kill(a.level);
            a.check(camel.getFirstPassenger() == g[1], "the gunner moved to the front");
            a.check(holds(g[1]) && !holds(g[0]), "exactly one holder of the post: the fellow member");
            a.check(g[1].getData(ModAttachments.GUARD_DUTY).owner().equals(Optional.of(ownerB)), "its owner did not change");
            a.check(Memberships.isMemberOf(g[1].getData(ModAttachments.GUARD_DUTY), s.id()), "its settlement did not change");
        } finally {
            a.data().removeSettlement(s.id());
        }
        a.succeed();
    }

    /** Rule B2: a camp duty needs the same owner; the other owner's guard stays where it sits and the old duty ends. */
    private static void campNotPassed(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, player);
        Settlement s = a.data().registerSettlement(SettlementKind.VILLAGE, a.level.dimension(), a.at(0, 0), 1);
        try {
            UUID ownerA = player.getUUID();
            GuardDuty camp = GuardDuty.UNASSIGNED.withCommander(Optional.of(ownerA)).withRole(GuardRole.CAMP)
                    .withHome(Optional.of(GlobalPos.of(a.level.dimension(), a.at(6, 2))));
            Guard[] g = fellows(a, camel, s, camp, UUID.randomUUID());
            g[0].kill(a.level);
            GuardDuty received = g[1].getData(ModAttachments.GUARD_DUTY);
            a.check(received.role() == GuardRole.STAY, "the receiver stays, got " + received.role());
            a.check(!received.role().isCamp() && received.territoryId().isEmpty() && received.postId().isEmpty(), "no camp duty reached it");
            a.check(g[0].getData(ModAttachments.GUARD_DUTY).role() != GuardRole.CAMP, "the old duty ended");
        } finally {
            a.data().removeSettlement(s.id());
        }
        a.succeed();
    }
}
