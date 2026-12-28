package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.ai.RetreatState;
import io.github.linusx1402.garrison.ai.Seats;
import io.github.linusx1402.garrison.command.Gates;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.command.Moving;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.settlement.Memberships;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Findings of review R4: an old camel link never hands over a duty, nobody sits down behind a stranger, the bell moves the
 * pair as one, release and move reach both guards in the remount window, a hurt steering gunner heals, and a released pair
 * never ends in two different states. Every duty a test waits on is a STAY, which lasts.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class CamelReviewFixGameTests {
    private CamelReviewFixGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        GameTestArena.register(event, "old_link_death_keeps_pair", 400, CamelReviewFixGameTests::oldLinkDeath);
        GameTestArena.register(event, "gunner_not_behind_stranger", 400, CamelReviewFixGameTests::notBehindStranger);
        GameTestArena.register(event, "gunner_not_behind_other_owner", 400, CamelReviewFixGameTests::notBehindOtherOwner);
        GameTestArena.register(event, "bell_on_pair_twice", 200, CamelReviewFixGameTests::bellTwice);
        GameTestArena.register(event, "release_driver_in_window_releases_both", 100, CamelReviewFixGameTests::releaseDriverInWindow);
        GameTestArena.register(event, "move_gunner_in_window_counts_both", 100, CamelReviewFixGameTests::moveGunnerInWindow);
        GameTestArena.register(event, "hurt_steering_gunner_heals", 300, CamelReviewFixGameTests::hurtSteeringGunner);
        GameTestArena.register(event, "release_pair_different_origins", 100, CamelReviewFixGameTests::releaseDifferentOrigins);
    }

    @SuppressWarnings("deprecation")
    private static ServerPlayer player(GameTestArena a) {
        ServerPlayer player = a.helper.makeMockServerPlayerInLevel();
        player.tickCount = 1; // 0 means the login is still running
        player.setPos(a.centre.getX() + 1.5, a.centre.getY(), a.centre.getZ() + 1.5);
        return player;
    }

    private static Camel camel(GameTestArena a, int x, int z, ServerPlayer owner) {
        return a.spawn(EntityTypes.CAMEL, a.at(x, z), c -> {
            c.setNoAi(true);
            c.setTamed(true);
            c.setOwner(owner);
            c.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        });
    }

    private static GuardDuty stayDuty(GameTestArena a, UUID owner) {
        return GuardDuty.UNASSIGNED.withCommander(Optional.of(owner)).withRole(GuardRole.STAY)
                .withHome(Optional.of(GlobalPos.of(a.level.dimension(), a.at(6, 2))));
    }

    private static Guard guard(GameTestArena a, int x, int z, GuardDuty duty, boolean ai) {
        return a.spawn(GuardEntityType.GUARD.get(), a.at(x, z), g -> {
            g.setData(ModAttachments.GUARD_DUTY, duty);
            if (!ai) g.setNoAi(true);
        });
    }

    private static void seat(GameTestArena a, Guard guard, Camel camel, boolean gunner) {
        guard.setData(ModAttachments.MOUNT, new MountLink(Optional.of(camel.getUUID()), true, 0L, gunner));
        a.check(guard.startRiding(camel, true, true), "the guard should get on");
    }

    private static GuardDuty duty(Guard guard) {
        return guard.getData(ModAttachments.GUARD_DUTY);
    }

    private static boolean stays(Guard guard) {
        return duty(guard).role() == GuardRole.STAY;
    }

    /** Driver (STAY) and gunner (HOME) of one owner on a camel; the driver is then unseated and the gunner steers. */
    private static Guard[] unseatedDriver(GameTestArena a, ServerPlayer player, Camel camel, boolean driverAi, GuardDuty driverDuty, GuardDuty gunnerDuty) {
        Guard driver = guard(a, 2, 3, driverDuty, driverAi);
        Guard gunner = guard(a, 3, 3, gunnerDuty, false);
        seat(a, driver, camel, false);
        seat(a, gunner, camel, true);
        driver.stopRiding();
        a.check(camel.getFirstPassenger() == gunner && Seats.steersForDriver(gunner), "the gunner steers for the driver");
        a.check(Seats.expectedBack(driver, camel), "the driver is expected back");
        return new Guard[] {driver, gunner};
    }

    private static GuardDuty home(UUID owner) {
        return GuardDuty.UNASSIGNED.withCommander(Optional.of(owner)).withRole(GuardRole.HOME);
    }

    /** S1: a former driver on foot (old link, no wish) that dies hands nothing to the gunner steering for the real driver. */
    private static void oldLinkDeath(GameTestArena a) {
        ServerPlayer player = player(a);
        UUID owner = player.getUUID();
        Camel camel = camel(a, 6, 2, player);
        Guard[] g = unseatedDriver(a, player, camel, true, stayDuty(a, owner), home(owner));
        Guard former = guard(a, 2, 5, stayDuty(a, owner), false);
        former.setData(ModAttachments.MOUNT, new MountLink(Optional.of(camel.getUUID()), false, 0L, false));
        Seats.steeringFor(former).ifPresent(x -> a.check(false, "an old link is no driver of the camel"));
        former.kill(a.level);
        a.check(Seats.steersForDriver(g[1]) && camel.getFirstPassenger() == g[1], "the gunner still only steers");
        a.check(!stays(g[1]), "it took no duty from the dead guard");
        a.check(Mounts.link(g[0]).wantsMount() && stays(g[0]), "the real driver keeps its wish and its duty");
        a.helper.startSequence().thenWaitUntil(() -> {
            a.helper.assertTrue(camel.getFirstPassenger() == g[0], "the driver is not back yet");
        }).thenExecute(() -> {
            a.check(stays(g[0]) && !stays(g[1]), "the driver has the front seat and its duty");
            a.check(Mounts.link(g[1]).gunner() && camel.getPassengers().get(1) == g[1], "the gunner sits behind again");
            a.succeed();
        });
    }

    /** A gunner on foot in its window, a camel with nobody of its own on it. */
    private static Guard waitingGunner(GameTestArena a, Camel camel, UUID owner) {
        Guard gunner = guard(a, 3, 3, stayDuty(a, owner), true);
        gunner.setData(ModAttachments.MOUNT, new MountLink(Optional.of(camel.getUUID()), true, a.level.getGameTime(), true));
        return gunner;
    }

    /** S2a: a player without rights on the camel: the gunner does not sit down behind him; behind the owner it does. */
    private static void notBehindStranger(GameTestArena a) {
        ServerPlayer owner = player(a);
        ServerPlayer stranger = player(a);
        Camel camel = camel(a, 6, 2, owner);
        Guard gunner = waitingGunner(a, camel, owner.getUUID());
        a.check(stranger.startRiding(camel, true, true), "the stranger sits on the camel");
        a.helper.startSequence().thenExecuteAfter(40, () -> {
            a.check(gunner.getVehicle() == null, "the gunner did not sit behind the stranger");
            a.check(!Mounts.link(gunner).wantsMount(), "its wish ended");
            stranger.stopRiding();
            a.check(owner.startRiding(camel, true, true), "the owner sits on the camel");
            gunner.setData(ModAttachments.MOUNT, Mounts.link(gunner).withWants(true).withUnseatedAt(a.level.getGameTime()));
        }).thenWaitUntil(() -> a.helper.assertTrue(gunner.getVehicle() == camel, "behind the owner it sits down"))
                .thenExecute(a::succeed);
    }

    /** S2b: another owner's personal guard took the empty camel: the gunner stays off (rule B); behind a guard of its owner it sits. */
    private static void notBehindOtherOwner(GameTestArena a) {
        ServerPlayer owner = player(a);
        Camel camel = camel(a, 6, 2, owner);
        Guard stranger = guard(a, 2, 4, stayDuty(a, UUID.randomUUID()), false);
        seat(a, stranger, camel, false);
        Guard gunner = waitingGunner(a, camel, owner.getUUID());
        Guard friend = guard(a, 2, 5, stayDuty(a, owner.getUUID()), false);
        a.helper.startSequence().thenExecuteAfter(40, () -> {
            a.check(gunner.getVehicle() == null, "the gunner did not sit behind another owner's guard");
            a.check(!Mounts.link(gunner).wantsMount(), "its wish ended");
            stranger.stopRiding();
            stranger.discard();
            seat(a, friend, camel, false);
            gunner.setData(ModAttachments.MOUNT, Mounts.link(gunner).withWants(true).withUnseatedAt(a.level.getGameTime()));
        }).thenWaitUntil(() -> a.helper.assertTrue(gunner.getVehicle() == camel, "behind a guard of its own owner it sits down"))
                .thenExecute(a::succeed);
    }

    /** S3: the bell rings every guard near the player one by one; the pair follows and stops as one, the gunner has no state. */
    private static void bellTwice(GameTestArena a) {
        ServerPlayer player = player(a);
        UUID owner = player.getUUID();
        Camel camel = camel(a, 6, 2, player);
        Guard driver = guard(a, 2, 3, home(owner), false);
        Guard gunner = guard(a, 3, 3, home(owner), false);
        seat(a, driver, camel, false);
        seat(a, gunner, camel, true);
        for (int ring = 1; ring <= 2; ring++) {
            // The base loop asks the gunner first, then the driver, and toggles after a true answer.
            for (Guard g : new Guard[] {gunner, driver}) {
                if (Gates.bellMayFollow(player, g, true)) g.setFollowing(!g.isFollowing());
            }
            boolean on = ring % 2 == 1;
            a.check(driver.isFollowing() == on, "ring " + ring + ": the driver " + (on ? "follows" : "has stopped"));
            a.check(!gunner.isFollowing() && duty(gunner).leader().isEmpty(), "ring " + ring + ": the gunner has no follow state");
        }
        // Ringing the other way round makes no difference.
        for (Guard g : new Guard[] {driver, gunner}) {
            if (Gates.bellMayFollow(player, g, true)) g.setFollowing(!g.isFollowing());
        }
        a.check(driver.isFollowing() && !gunner.isFollowing(), "ring 3 (driver first): the pair follows as one");
        // A follow state on the steering gunner (older saves) does not promote it while the driver can come back.
        gunner.setFollowing(true);
        gunner.setData(ModAttachments.GUARD_DUTY, duty(gunner).withLeader(Optional.of(owner)));
        driver.stopRiding();
        a.check(Seats.steersForDriver(gunner), "the driver is off, the gunner steers");
        a.helper.startSequence().thenExecuteAfter(45, () -> {
            a.check(Seats.steersForDriver(gunner) && Mounts.link(gunner).gunner(), "it still waits for the driver, not promoted");
            a.succeed();
        });
    }

    /** S4: release on the driver on foot inside its window takes the gunner too. */
    private static void releaseDriverInWindow(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, 6, 2, player);
        Guard[] g = unseatedDriver(a, player, camel, false, stayDuty(a, player.getUUID()), home(player.getUUID()));
        a.check(GuardOrders.release(player, g[0]).success(), "release is accepted");
        a.check(duty(g[0]).owner().isEmpty() && duty(g[1]).owner().isEmpty(), "both are released");
        a.succeed();
    }

    /** S4: a move of the steering gunner counts a place for the driver on foot, and moves both. */
    private static void moveGunnerInWindow(GameTestArena a) {
        ServerPlayer player = player(a);
        UUID owner = player.getUUID();
        Settlement s = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.at(0, 0), 1);
        int before = GarrisonConfig.PERSONAL_GUARD_CAP.get();
        try {
            long now = Rosters.now(a.level.getServer());
            Camel camel = camel(a, 6, 2, player);
            Guard[] g = unseatedDriver(a, player, camel, false, Memberships.joined(stayDuty(a, owner), s.id(), now),
                    Memberships.joined(home(owner), s.id(), now));
            GarrisonConfig.PERSONAL_GUARD_CAP.set(1);
            a.check(!Moving.moveOut(player, g[1], a.level, s).success(), "one free place is not enough for the pair");
            a.check(Memberships.isMemberOf(duty(g[0]), s.id()) && Memberships.isMemberOf(duty(g[1]), s.id()), "nobody moved");
            GarrisonConfig.PERSONAL_GUARD_CAP.set(2);
            a.check(Moving.moveOut(player, g[1], a.level, s).success(), "two places are enough");
            a.check(!Memberships.isMemberOf(duty(g[0]), s.id()) && !Memberships.isMemberOf(duty(g[1]), s.id()), "both moved out");
        } finally {
            GarrisonConfig.PERSONAL_GUARD_CAP.set(before);
            a.data().removeSettlement(s.id());
        }
        a.succeed();
    }

    /** N1: a badly hurt gunner that steers inside the window sits out its wounds (the gate holds it), as a back seat one does. */
    private static void hurtSteeringGunner(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a, 6, 2, player);
        Guard[] g = unseatedDriver(a, player, camel, false, stayDuty(a, player.getUUID()), home(player.getUUID()));
        g[1].setHealth(g[1].getMaxHealth() * 0.2F);
        Zombie zombie = a.spawn(EntityTypes.ZOMBIE, a.at(6, 8), z -> {
            z.setNoAi(true);
            z.setTarget(g[1]);
        });
        a.helper.startSequence().thenExecuteAfter(2, () -> g[1].setTarget(zombie)).thenExecuteAfter(10, () -> {
            a.check(RetreatState.isSeatedHealing(g[1]), "the hurt steering gunner sits out its wounds");
            a.check(g[1].getTarget() == null, "it dropped its target");
            a.check(!RetreatState.isRetreating(g[1]), "it is no runner");
            a.check(g[1].getVehicle() == camel, "it stayed on the camel");
            a.succeed();
        });
    }

    private static GuardDuty member(Settlement s, UUID owner, Settlement origin, long now) {
        GuardDuty joined = Memberships.joined(home(owner), s.id(), now);
        return joined.withMembership(joined.membership().withOrigin(Optional.of(origin.id())));
    }

    private static Guard[] seatedPair(GameTestArena a, Camel camel, GuardDuty driverDuty, GuardDuty gunnerDuty) {
        Guard driver = guard(a, 2, 3, driverDuty, false);
        Guard gunner = guard(a, 3, 3, gunnerDuty, false);
        seat(a, driver, camel, false);
        seat(a, gunner, camel, true);
        return new Guard[] {driver, gunner};
    }

    /**
     * N3: two members of one settlement with different origins. If the settlement is the origin of one of them both stay in
     * it as unowned members; if it is the origin of neither both become strays. Never one of each.
     */
    private static void releaseDifferentOrigins(GameTestArena a) {
        ServerPlayer player = player(a);
        UUID owner = player.getUUID();
        a.data().updateStanding(owner, st -> st.withCommander(true)); // releasing a member needs the rank
        Settlement s = a.data().registerSettlement(SettlementKind.VILLAGE, a.level.dimension(), a.at(0, 0), 1);
        Settlement t = a.data().registerSettlement(SettlementKind.VILLAGE, a.level.dimension(), a.at(40, 40), 1);
        Settlement u = a.data().registerSettlement(SettlementKind.VILLAGE, a.level.dimension(), a.at(80, 80), 1);
        try {
            long now = Rosters.now(a.level.getServer());
            // Both are members of S; S is the origin of the driver only.
            Guard[] one = seatedPair(a, camel(a, 6, 2, player), member(s, owner, s, now), member(s, owner, t, now));
            a.check(GuardOrders.release(player, one[1]).success(), "release is accepted (origin of one)");
            a.check(Memberships.isMemberOf(duty(one[0]), s.id()) && Memberships.isMemberOf(duty(one[1]), s.id()), "both stay members of S");
            a.check(duty(one[0]).owner().isEmpty() && duty(one[1]).owner().isEmpty(), "both are unowned");
            // Both are members of S, but S is the origin of neither.
            Guard[] none = seatedPair(a, camel(a, 6, 6, player), member(s, owner, t, now), member(s, owner, u, now));
            a.check(GuardOrders.release(player, none[0]).success(), "release is accepted (origin of none)");
            a.check(!Memberships.isMemberOf(duty(none[0]), s.id()) && !Memberships.isMemberOf(duty(none[1]), s.id()), "both are strays");
            a.check(duty(none[0]).owner().isEmpty() && duty(none[1]).owner().isEmpty(), "both are unowned");
        } finally {
            a.data().removeSettlement(s.id());
            a.data().removeSettlement(t.id());
            a.data().removeSettlement(u.id());
        }
        a.succeed();
    }
}
