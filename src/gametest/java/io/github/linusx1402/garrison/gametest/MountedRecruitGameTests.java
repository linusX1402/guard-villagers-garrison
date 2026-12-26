package io.github.linusx1402.garrison.gametest;

import static io.github.linusx1402.garrison.gametest.M3aArena.duty;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.ai.StrayDriftGoal;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.command.Recruiting;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.Objects;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Recruiting and releasing a guard on its own horse (B5-1): the surcharge, and the guard keeps the horse. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class MountedRecruitGameTests {
    private static final int Z = -180_000;

    private MountedRecruitGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "mounted_recruit_village_surcharge", 100, -90_000, Z, MountedRecruitGameTests::village);
        M3aArena.register(event, "mounted_recruit_stray_surcharge", 100, -92_000, Z, MountedRecruitGameTests::stray);
        M3aArena.register(event, "mounted_release_on_foot_drops_wish", 100, -94_000, Z, MountedRecruitGameTests::footRelease);
        M3aArena.register(event, "mounted_stray_drifts", 600, -96_000, Z, MountedRecruitGameTests::strayDrifts);
        M3aArena.register(event, "mounted_roster_written_on_change", 100, -99_000, Z, MountedRecruitGameTests::rosterFollowsMount);
    }

    private static Settlement settlement(M3aArena a, SettlementKind kind, BlockPos centre) {
        Settlement s = a.data().registerSettlement(kind, a.level.dimension(), centre, 1);
        a.onRelease(() -> a.data().removeSettlement(s.id()));
        return s;
    }

    private static GuardDuty memberOf(Settlement s) {
        return GuardDuty.UNASSIGNED.withMembership(Membership.NONE.joined(s.id(), 1L));
    }

    private static ServerPlayer survivor(M3aArena a, BlockPos pos, int emeralds) {
        ServerPlayer player = (ServerPlayer) a.helper.makeMockServerPlayer(GameType.SURVIVAL);
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        a.data().updateStanding(player.getUUID(), s -> s.withReputation(200));
        player.getInventory().add(new ItemStack(Items.EMERALD, emeralds));
        return player;
    }

    private static Guard guard(M3aArena a, BlockPos pos, GuardDuty duty, boolean noAi) {
        Guard guard = a.guard(pos, duty, noAi);
        Rosters.update(guard);
        return guard;
    }

    /** Puts the guard on a new tamed, saddled horse of its own. */
    private static Horse mount(M3aArena a, Guard guard, boolean horseAi) {
        Horse horse = EntityTypes.HORSE.create(a.level, EntitySpawnReason.COMMAND);
        horse.setPos(guard.getX(), guard.getY(), guard.getZ());
        horse.setNoAi(!horseAi);
        horse.setTamed(true);
        horse.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        a.level.addFreshEntity(horse);
        a.track(horse);
        guard.setData(ModAttachments.MOUNT, MountLink.EMPTY.withHorse(Optional.of(horse.getUUID())).withWants(true));
        guard.startRiding(horse, true, false);
        Mounts.ensureModifiers(guard);
        a.check(Mounts.ridesOwnMount(guard), "setup: the guard rides its horse");
        return horse;
    }

    private static boolean keptMount(Guard guard, Horse horse) {
        return guard.getVehicle() == horse && Mounts.ridesOwnMount(guard) && Mounts.link(guard).wantsMount();
    }

    private static int emeralds(ServerPlayer player) {
        return player.getInventory().countItem(Items.EMERALD);
    }

    private static void village(M3aArena a) {
        Settlement s = settlement(a, SettlementKind.BOARD, a.ground(0, 0));
        ServerPlayer player = survivor(a, a.ground(1, 1), 60);
        Guard rider = guard(a, a.ground(3, 2), memberOf(s), true);
        Guard walker = guard(a, a.ground(6, 2), memberOf(s), true);
        Horse horse = mount(a, rider, false);
        var owner = horse.getOwnerReference();

        int surcharge = GarrisonConfig.RECRUIT_MOUNTED_SURCHARGE.get();
        int base = Recruiting.offer(player, walker).cost();
        int offered = Recruiting.offer(player, rider).cost();
        a.check(base > 0 && offered == base + surcharge, "offer: foot " + base + ", mounted " + offered);

        Recruiting.Outcome outcome = Recruiting.recruit(player, rider);
        a.check(outcome.success() && outcome.paid() == offered && emeralds(player) == 60 - offered,
                "charged the offered price: " + outcome + ", left " + emeralds(player));
        a.check(keptMount(rider, horse), "recruited: still on its horse");
        a.check(Objects.equals(owner, horse.getOwnerReference()), "the horse's owner is unchanged");

        a.check(GuardOrders.release(player, rider).success() && duty(rider).owner().isEmpty(), "released");
        a.check(keptMount(rider, horse), "released: keeps the horse, got " + Mounts.link(rider));
        a.check(Objects.equals(owner, horse.getOwnerReference()), "the horse's owner is still unchanged");
        a.finish();
    }

    private static void stray(M3aArena a) {
        ServerPlayer player = survivor(a, a.ground(1, 1), 60);
        Guard rider = guard(a, a.ground(3, 2), GuardDuty.UNASSIGNED, true);
        Horse horse = mount(a, rider, false);
        int price = GarrisonConfig.STRAY_RECRUIT_COST.get() + GarrisonConfig.RECRUIT_MOUNTED_SURCHARGE.get();

        Recruiting.Outcome outcome = Recruiting.recruit(player, rider);
        a.check(outcome.success() && outcome.paid() == price, "stray price plus surcharge " + price + ": " + outcome);
        a.check(keptMount(rider, horse), "recruited: still on its horse");

        a.check(GuardOrders.adminRelease(rider) && duty(rider).owner().isEmpty(), "released by command");
        a.check(keptMount(rider, horse), "a mounted stray keeps the horse, got " + Mounts.link(rider));
        a.finish();
    }

    /** A guard released while unseated and still on foot stops wanting the horse. */
    private static void footRelease(M3aArena a) {
        Guard guard = guard(a, a.ground(3, 2), GuardDuty.UNASSIGNED, true);
        mount(a, guard, false);
        guard.stopRiding();
        a.check(Mounts.link(guard).wantsMount() && Mounts.link(guard).unseatedAt() > 0, "setup: unseated");
        a.check(GuardOrders.adminRelease(guard), "released");
        a.check(!Mounts.link(guard).wantsMount() && Mounts.link(guard).unseatedAt() == 0L, "got " + Mounts.link(guard));
        a.finish();
    }

    /** A mounted stray drifts toward a village in range like one on foot. */
    private static void strayDrifts(M3aArena a) {
        int scan = GarrisonConfig.STRAY_SCAN_TICKS.get();
        int range = GarrisonConfig.STRAY_VILLAGE_RANGE.get();
        a.onRelease(() -> {
            GarrisonConfig.STRAY_SCAN_TICKS.set(scan);
            GarrisonConfig.STRAY_VILLAGE_RANGE.set(range);
        });
        GarrisonConfig.STRAY_SCAN_TICKS.set(20);
        GarrisonConfig.STRAY_VILLAGE_RANGE.set(512);
        settlement(a, SettlementKind.VILLAGE, a.ground(GarrisonConfig.SETTLEMENT_RADIUS.get() + 40, 0));
        Guard guard = guard(a, a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        Horse horse = mount(a, guard, true);
        StrayDriftGoal drift = StrayDriftGoal.of(guard).orElseThrow();
        Horse holder = EntityTypes.HORSE.create(a.level, EntitySpawnReason.COMMAND);
        holder.setPos(guard.getX() + 2, guard.getY(), guard.getZ());
        holder.setNoAi(true);
        a.level.addFreshEntity(holder);
        a.track(holder);
        horse.setLeashedTo(holder, true);
        BlockPos start = horse.blockPosition();
        a.helper.startSequence()
                .thenExecuteFor(60, () -> a.check(drift.waypoints().isEmpty(), "no drift while the horse is on a lead"))
                .thenExecute(horse::removeLeash)
                .thenWaitUntil(() -> a.check(!drift.waypoints().isEmpty(), "no drift waypoint yet"))
                .thenWaitUntil(() -> a.check(horse.blockPosition().distManhattan(start) >= 4, "the horse has not moved yet"))
                .thenExecute(() -> a.guarded(() -> {
                    a.check(Mounts.ridesOwnMount(guard) && guard.getVehicle() == horse, "drifts on its horse");
                    a.finish();
                }));
    }

    /** Mounting and dismounting reach the roster entry without waiting for the periodic write. */
    private static void rosterFollowsMount(M3aArena a) {
        int every = GarrisonConfig.ROSTER_UPDATE_TICKS.get();
        a.onRelease(() -> GarrisonConfig.ROSTER_UPDATE_TICKS.set(every));
        GarrisonConfig.ROSTER_UPDATE_TICKS.set(6000);
        Settlement s = settlement(a, SettlementKind.VILLAGE, a.ground(0, 0));
        Guard guard = guard(a, a.ground(2, 0), memberOf(s), true);
        a.check(!a.data().rosterEntry(guard.getUUID()).orElseThrow().mounted(), "written on foot");
        mount(a, guard, false);
        a.helper.startSequence()
                .thenWaitUntil(() -> a.check(a.data().rosterEntry(guard.getUUID()).orElseThrow().mounted(), "mounting is not in the entry yet"))
                .thenExecute(guard::stopRiding)
                .thenWaitUntil(() -> a.check(!a.data().rosterEntry(guard.getUUID()).orElseThrow().mounted(), "dismounting is not in the entry yet"))
                .thenExecute(() -> a.guarded(a::finish));
    }
}
