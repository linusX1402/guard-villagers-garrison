package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.ai.GuardDuties;
import io.github.linusx1402.garrison.ai.MountGoal;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.ai.Seats;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.settlement.Memberships;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Coverage;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.rules.MountKind;
import io.github.linusx1402.garrison.rules.CampHome;
import io.github.linusx1402.garrison.rules.ReleaseRule;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.land.LandShapes;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.rules.CommandPolicy.Order;
import io.github.linusx1402.garrison.settlement.Caps;
import io.github.linusx1402.garrison.ai.MountedDutyCheck;
import io.github.linusx1402.garrison.model.Camp;
import io.github.linusx1402.garrison.rules.RideCheck;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Every change to what a guard has been told to do goes through here. Each method checks {@link Authority}
 * itself; callers (payloads, mixins, items) never mutate guard duty directly.
 */
public final class GuardOrders {
    private GuardOrders() {}

    /** Success, or a translatable reason for the refusal. */
    public record Result(@Nullable Component refusal, List<RideCheck.Blocker> blockers) {
        public static final Result OK = new Result(null);

        public Result {
            blockers = List.copyOf(blockers);
        }

        public Result(@Nullable Component refusal) {
            this(refusal, List.of());
        }

        /** A refusal by the mounted duty check; {@code blockers} are the cells to highlight (for the client). */
        public static Result refuseRide(String key, List<RideCheck.Blocker> blockers, Object... args) {
            return new Result(Component.translatable("message.guardvillagersgarrison.order." + key, args), blockers);
        }

        public static Result refuse(String key) {
            return new Result(Component.translatable("message.guardvillagersgarrison.order." + key));
        }

        public static Result refuse(String key, Object... args) {
            return new Result(Component.translatable("message.guardvillagersgarrison.order." + key, args));
        }

        public boolean success() {
            return refusal == null;
        }
    }

    public static Result follow(ServerPlayer player, Guard guard) {
        Result viaDriver = viaDriver(player, guard, Order.FOLLOW, g -> follow(player, g));
        if (viaDriver != null) return viaDriver;
        Result check = check(player, guard, Order.FOLLOW);
        if (!check.success()) return check;
        guard.setFollowing(true);
        guard.setPatrolling(false);
        DutyState.of(guard).orderGiven();
        update(guard, d -> d.withLeader(Optional.of(player.getUUID())));
        return Result.OK;
    }

    /**
     * Sends the guard to a nearby saddled horse (its own linked one first) and mounts it there. Nothing is teleported and
     * no chunk is loaded; the walk is {@link MountGoal}'s. Already on its own mount: nothing to do.
     */
    public static Result mount(ServerPlayer player, Guard guard) {
        Result check = check(player, guard, Order.MOUNT);
        if (!check.success()) return check;
        if (Seats.ridesLinkedMount(guard)) return Result.OK;
        if (guard.getVehicle() != null) return Result.refuse("already_riding");
        HorseChoice.Choice choice = HorseChoice.choose(HorseChoice.candidates(guard, player), GarrisonConfig.MOUNT_SEARCH_RADIUS.get());
        if (!choice.success()) return Result.refuse(choice.refusal());
        AbstractHorse chosen = HorseChoice.find(guard, choice.horse().get());
        // The back seat: the guard gives its duty up there, so the ride check of that duty does not apply.
        Result ride = chosen != null && HorseChoice.backSeatFree(guard, chosen, player) ? null
                : rideRefusalForCurrentDuty(player, guard, kindOf(chosen));
        if (ride != null) return ride;
        walkToHorse(player, guard, choice.horse().get());
        return Result.OK;
    }

    /**
     * Sends the guard to the horse the player picked with the scroll, wherever it stands within {@code scrollOrderRange} of
     * the player; the refusal says what is wrong with that horse. A guard on another mount of its own gets off it first.
     */
    public static Result mountHorse(ServerPlayer player, Guard guard, UUID horseId) {
        Result check = check(player, guard, Order.MOUNT);
        if (!check.success()) return check;
        AbstractHorse horse = HorseChoice.find(guard, horseId);
        if (horse == null) return Result.refuse(HorseChoice.Exclusion.DEAD.refusal());
        int range = GarrisonConfig.SCROLL_ORDER_RANGE.get();
        if (player.distanceToSqr(horse) > (double) range * range) return Result.refuse("horse_too_far", range);
        if (guard.getVehicle() == horse) return Result.refuse("horse_already_ridden");
        if (guard.getVehicle() != null && !Seats.ridesLinkedMount(guard)) return Result.refuse("already_riding");
        HorseChoice.Exclusion exclusion = HorseChoice.exclusion(guard, horse, player);
        if (exclusion != null) return Result.refuse(exclusion.refusal());
        Result ride = HorseChoice.backSeatFree(guard, horse, player) ? null : rideRefusalForCurrentDuty(player, guard, kindOf(horse));
        if (ride != null) return ride;
        if (guard.getVehicle() != null) leaveMount(guard);
        // A driver on foot in its window sent to ANOTHER camel hands its duty to the gunner steering for it first.
        else if (Seats.steeringFor(guard).isPresent() && !horse.getUUID().equals(Mounts.link(guard).horse().orElse(null))) leaveMount(guard);
        walkToHorse(player, guard, horseId);
        return Result.OK;
    }

    private static void walkToHorse(ServerPlayer player, Guard guard, UUID horse) {
        DutyState state = DutyState.of(guard);
        state.orderGiven();
        // wantsMount is set by MountGoal when the guard actually gets on.
        state.setMountTarget(new MountGoal.Target(horse, guard.level().getGameTime(), player.getUUID()));
    }

    /** Wish first: the unseat detection in MountEvents treats a dismount with wantsMount still set as an unordered one. */
    private static void leaveMount(Guard guard) {
        // The guard behind a driver that leaves takes over at once, with the duty.
        // Also a driver on foot inside its remount window: the gunner steering for it takes over now.
        Optional<Guard> successor = Seats.isGunner(guard) ? Optional.<Guard>empty() : Seats.partner(guard).or(() -> Seats.steeringFor(guard));
        guard.setData(ModAttachments.MOUNT, Mounts.link(guard).withWants(false).withUnseatedAt(0L));
        if (guard.getVehicle() != null && Seats.ridesLinkedMount(guard)) guard.stopRiding();
        // After the dismount (the unseat check reads the flag before): no seat any more.
        guard.setData(ModAttachments.MOUNT, Mounts.link(guard).withGunner(false));
        successor.ifPresent(next -> PairOrders.succeed(guard, next));
    }

    /** Swap places: both riders of one camel change seats. The player must be allowed to command both. */
    public static Result swapSeats(ServerPlayer player, Guard guard) {
        Result check = check(player, guard, Order.MOUNT);
        if (!check.success()) return check;
        Optional<Guard> partner = Seats.partner(guard);
        if (partner.isEmpty() || guard.getVehicle().getPassengers().size() != 2) return Result.refuse("swap_no_partner");
        Result other = check(player, partner.get(), Order.MOUNT);
        if (!other.success()) return other;
        return PairOrders.swap(guard) ? Result.OK : Result.refuse("swap_no_partner");
    }

    /** The guard leaves its horse and stays on foot; the horse link is kept, but nothing remounts it until a Mount order. */
    public static Result dismount(ServerPlayer player, Guard guard) {
        Result check = check(player, guard, Order.MOUNT);
        if (!check.success()) return check;
        DutyState.of(guard).setMountTarget(null);
        leaveMount(guard);
        return Result.OK;
    }

    public static Result stopFollowing(ServerPlayer player, Guard guard) {
        Result viaDriver = viaDriver(player, guard, Order.FOLLOW, g -> stopFollowing(player, g));
        if (viaDriver != null) return viaDriver;
        Result check = check(player, guard, Order.FOLLOW);
        if (!check.success()) return check;
        DutyState.of(guard).orderGiven();
        endFollowing(guard);
        update(guard, d -> d.withLeader(Optional.empty()));
        return Result.OK;
    }

    public static Result stay(ServerPlayer player, Guard guard) {
        Optional<BlockPos> ground = Homes.groundSpot(guard);
        return ground.isPresent() ? stay(player, guard, ground.get()) : Result.refuse("home_no_floor");
    }

    public static Result stay(ServerPlayer player, Guard guard, BlockPos spot) {
        return placeAt(player, guard, spot, GuardRole.STAY);
    }

    public static Result setHome(ServerPlayer player, Guard guard) {
        Optional<BlockPos> ground = Homes.groundSpot(guard);
        return ground.isPresent() ? setHome(player, guard, ground.get()) : Result.refuse("home_no_floor");
    }

    /**
     * Moves only the home to the spot: duty, territory, post, route and follow stay (see {@link #moveHome}). A guard that
     * holds position changes the home it goes back to when the hold ends. Setting a home is also how a settlement member
     * leaves "roam all land": the home then lies inside its land.
     */
    public static Result setHome(ServerPlayer player, Guard guard, BlockPos spot) {
        Result viaDriver = viaDriver(player, guard, Order.HOME, g -> setHome(player, g, spot));
        if (viaDriver != null) return viaDriver;
        Result check = check(player, guard, Order.HOME);
        if (!check.success()) return check;
        if (guard.level() instanceof ServerLevel level) {
            Result memberRefusal = memberHomeRefusal(level, guard.getData(ModAttachments.GUARD_DUTY), spot);
            if (memberRefusal != null) return memberRefusal;
        }
        applyHome(guard, GlobalPos.of(guard.level().dimension(), spot.immutable()));
        return Result.OK;
    }

    /** Takes the hold position off: the guard goes back to its home (the one it had before the hold). */
    public static Result cancelStay(ServerPlayer player, Guard guard) {
        Result viaDriver = viaDriver(player, guard, Order.STAY, g -> cancelStay(player, g));
        if (viaDriver != null) return viaDriver;
        Result check = check(player, guard, Order.STAY);
        if (!check.success()) return check;
        GuardDuty before = guard.getData(ModAttachments.GUARD_DUTY);
        if (before.role() != GuardRole.STAY) return Result.refuse("not_staying");
        // The home from before the hold, else the settlement, else the spot; never one in another dimension.
        Optional<GlobalPos> back = before.heldHome()
                .or(() -> Memberships.settlementOf(GarrisonData.get(guard.level().getServer()), before).map(s -> GlobalPos.of(s.dimension(), s.center())))
                .filter(h -> h.dimension().equals(guard.level().dimension())).or(before::home);
        DutyState.of(guard).orderGiven();
        update(guard, d -> d.withRole(GuardRole.HOME).withHome(back));
        return Result.OK;
    }

    /** The home change shared by set home and move home: the duty stays, a hold changes where it ends, no duty becomes HOME. */
    private static void applyHome(Guard guard, GlobalPos home) {
        update(guard, d -> d.role() == GuardRole.STAY ? d.withHeldHome(Optional.of(home))
                : (d.role() == GuardRole.UNASSIGNED ? d.withRole(GuardRole.HOME) : d).withHome(Optional.of(home)));
    }

    /**
     * A settlement member drops the home somebody set and roams all claimed chunks of its settlement: its home becomes the
     * settlement centre, which {@code DutyZone.isAutomaticHome} reads as "roam the whole claim". Needs the permission of
     * the home order. Like a placed home it ends a follow and any territory duty. Setting a home switches back.
     */
    public static Result roamSettlement(ServerPlayer player, Guard guard) {
        Result viaDriver = viaDriver(player, guard, Order.HOME, g -> roamSettlement(player, g));
        if (viaDriver != null) return viaDriver;
        Result check = check(player, guard, Order.HOME);
        if (!check.success()) return check;
        GuardDuty before = guard.getData(ModAttachments.GUARD_DUTY);
        Optional<Settlement> member = Memberships.settlementOf(GarrisonData.get(guard.level().getServer()), before);
        if (member.isEmpty()) return Result.refuse("roam_not_member");
        if (before.role() == GuardRole.STAY) return Result.refuse("home_stay");
        GlobalPos centre = GlobalPos.of(member.get().dimension(), member.get().center());
        DutyState.of(guard).orderGiven();
        boolean following = guard.isFollowing();
        endFollowing(guard);
        // As in unassign: a guard that followed from far away must not settle where it stands on the next tick.
        if (following) DutyState.of(guard).followRevoked();
        update(guard, d -> d.withRole(GuardRole.HOME).withHome(Optional.of(centre)).withLeader(Optional.empty())
                .withTerritoryId(Optional.empty()).withPostId(Optional.empty()).withRouteId(Optional.empty()));
        return Result.OK;
    }

    public static Result assign(ServerPlayer player, Guard guard, UUID territoryId, GuardRole role,
                                Optional<UUID> postId) {
        return assign(player, guard, territoryId, role, postId, Optional.empty());
    }

    /** Puts a guard on the route of a territory; the same checks as {@link #assign}, role PATROL. */
    public static Result assignRoute(ServerPlayer player, Guard guard, UUID territoryId, UUID routeId) {
        return assign(player, guard, territoryId, GuardRole.PATROL, Optional.empty(), Optional.of(routeId));
    }

    /** {@code routeId} is only allowed with PATROL and must be a route of the territory; any other role clears it. */
    public static Result assign(ServerPlayer player, Guard guard, UUID territoryId, GuardRole role,
                                Optional<UUID> postId, Optional<UUID> routeId) {
        Result viaDriver = viaDriver(player, guard, Order.ASSIGN, g -> assign(player, g, territoryId, role, postId, routeId));
        if (viaDriver != null) return viaDriver;
        Result check = check(player, guard, Order.ASSIGN);
        if (!check.success()) return check;
        if (role != GuardRole.AREA && role != GuardRole.POST && role != GuardRole.PATROL) {
            return Result.refuse("bad_role");
        }
        GarrisonData data = GarrisonData.get(player.level().getServer());
        Optional<Territory> found = data.territory(territoryId);
        if (found.isEmpty()) return Result.refuse("no_territory");
        Territory territory = found.get();
        if (!Authority.mayEditTerritory(player, territory)) return Result.refuse("territory_denied");
        Optional<Settlement> settlement = data.settlement(territory.settlementId());
        if (settlement.isEmpty() || !settlement.get().dimension().equals(guard.level().dimension())) {
            return Result.refuse("wrong_dimension");
        }
        // A territory without posts has none to name, so that is the answer for a post order whatever post was sent.
        if (role == GuardRole.POST && (Coverage.missing(territory) & Coverage.POST) != 0) {
            return Result.refuse(Coverage.refusalKey(role));
        }
        if (role == GuardRole.POST) {
            if (postId.isEmpty() || territory.posts().stream().map(Post::id).noneMatch(postId.get()::equals)) {
                return Result.refuse("bad_post");
            }
        } else if (postId.isPresent()) {
            return Result.refuse("bad_post");
        }
        if (routeId.isPresent() && (role != GuardRole.PATROL || territory.route(routeId.get()).isEmpty())) {
            return Result.refuse("bad_route");
        }
        if (routeId.isPresent() && territory.route(routeId.get()).get().points().size() < 2) {
            return Result.refuse("route_too_short");
        }
        // Nothing to guard for this role (after the argument checks above, so malformed orders keep their own message).
        if ((Coverage.missing(territory) & Coverage.bit(role)) != 0) return Result.refuse(Coverage.refusalKey(role));
        // A member serves its own settlement only, and only a member is assigned: any other guard must be moved in at the
        // settlement's board first (spec Phase 3 "Model"). Checked last, so every other refusal keeps its own message.
        GuardDuty before = guard.getData(ModAttachments.GUARD_DUTY);
        Optional<Settlement> member = Memberships.settlementOf(data, before);
        if (member.isEmpty()) return Result.refuse("not_member");
        if (!member.get().id().equals(territory.settlementId())) return Result.refuse("other_settlement");
        // A guard that already holds this post may be ordered to it again, also on a post an older world doubled.
        boolean ownPost = postId.isPresent() && role == GuardRole.POST && before.role() == GuardRole.POST
                && before.postId().equals(postId) && before.territoryId().equals(Optional.of(territoryId));
        if (postId.isPresent() && !ownPost) {
            MinecraftServer server = player.level().getServer();
            Optional<UUID> holder = PostHolders.ofTerritory(server, territory, postId.get(), guard.getUUID());
            if (holder.isPresent()) return postTaken(server, holder.get());
        }
        // Last of the refusals and before anything changes: a refused order leaves the old duty as it is.
        if (Mounts.ridesOwnMount(guard) && guard.level() instanceof ServerLevel level) {
            Result ride = rideRefusal(level, guard, territoryId, territory, role, postId, routeId,
                    kindOf(guard.getVehicle()));
            if (ride != null) return ride;
        }
        DutyState.of(guard).orderGiven();
        endFollowing(guard);
        update(guard, d -> d.withRole(role).withTerritoryId(Optional.of(territoryId)).withPostId(postId)
                .withRouteId(routeId).withLeader(Optional.empty()));
        return Result.OK;
    }

    /**
     * Puts a personal guard on its owner's camp (spec Phase 4): the camp area, or the camp post {@code postId}. The camp is
     * the one of the guard's stored owner, wherever the guard is (its zone comes from the camp's dimension). Clears
     * territory, route, leader and follow, and sets the home to the camp centre, so a camp that is broken later sends the
     * guard home there; a guard that is on the camp already keeps its home, which a player may have moved, as long as it lies in
     * the camp's dimension within {@code maxReturnDistance} of the centre ({@link CampHome}; a home further away is a leftover
     * of a camp that is gone). A guard that holds the post already may be ordered to it again. Settlement
     * members and strays are refused ({@code camp.not_personal}).
     */
    public static Result assignCamp(ServerPlayer player, Guard guard, Optional<UUID> postId) {
        return assignCamp(player, guard, postId, false);
    }

    /** P3: puts a personal guard on its owner's camp route; the same checks as {@link #assignCamp}, role CAMP_ROUTE. */
    public static Result assignCampRoute(ServerPlayer player, Guard guard) {
        return assignCamp(player, guard, Optional.empty(), true);
    }

    private static Result assignCamp(ServerPlayer player, Guard guard, Optional<UUID> postId, boolean onRoute) {
        Result viaDriver = viaDriver(player, guard, Order.CAMP, g -> assignCamp(player, g, postId, onRoute));
        if (viaDriver != null) return viaDriver;
        if (!loaded(guard)) return Result.refuse("unavailable");
        GarrisonData data = GarrisonData.get(player.level().getServer());
        GuardDuty before = guard.getData(ModAttachments.GUARD_DUTY);
        if (Authority.kindOf(data, before) != GuardKind.PERSONAL) return campRefusal("not_personal");
        Result check = check(player, guard, Order.CAMP);
        if (!check.success()) return check;
        Optional<io.github.linusx1402.garrison.model.Camp> camp = before.owner().flatMap(data::camp);
        if (camp.isEmpty()) return campRefusal("no_camp_for_guard");
        if (postId.isPresent() && camp.get().post(postId.get()).isEmpty()) return campRefusal("unknown_post");
        Optional<UUID> routeId = Optional.empty();
        if (onRoute) {
            if (camp.get().routes().isEmpty()) return campRefusal("no_route");
            if (camp.get().routes().get(0).points().size() < 2) return Result.refuse("route_too_short");
            routeId = Optional.of(camp.get().routes().get(0).id());
        }
        // A guard that already holds this post may be ordered to it again, also on a post an older world doubled.
        boolean ownPost = postId.isPresent() && before.role() == GuardRole.CAMP_POST && before.postId().equals(postId);
        if (postId.isPresent() && !ownPost) {
            MinecraftServer server = player.level().getServer();
            Optional<UUID> holder = PostHolders.ofCamp(server, before.owner().get(), postId.get(), guard.getUUID());
            if (holder.isPresent()) return postTaken(server, holder.get());
        }
        GuardRole role = onRoute ? GuardRole.CAMP_ROUTE : postId.isPresent() ? GuardRole.CAMP_POST : GuardRole.CAMP;
        GlobalPos centre = camp.get().centre();
        GlobalPos home = before.role().isCamp()
                ? CampHome.pick(before.home(), centre, GarrisonConfig.MAX_RETURN_DISTANCE.get()) : centre;
        Optional<UUID> route = routeId;
        if (Mounts.ridesOwnMount(guard)) {
            ServerLevel campLevel = player.level().getServer().getLevel(camp.get().dimension());
            if (campLevel != null) {
                Result ride = rideRefusal(campLevel, guard, before.owner().get(), camp.get().view(before.owner().get()), role,
                        postId, routeId, kindOf(guard.getVehicle()));
                if (ride != null) return ride;
            }
        }
        DutyState.of(guard).orderGiven();
        endFollowing(guard);
        update(guard, d -> d.withRole(role).withPostId(postId).withTerritoryId(Optional.empty())
                .withRouteId(route).withLeader(Optional.empty()).withHome(Optional.of(home)));
        return Result.OK;
    }

    /** The kind of this mount; a horse when there is none to go by. */
    private static MountKind kindOf(@Nullable Entity mount) {
        return mount == null ? MountKind.HORSE : MountKind.of(mount.getType()).orElse(MountKind.HORSE);
    }

    /** Checks the duty the guard has now, for a Mount order onto a mount of {@code kind}; null when there is nothing to refuse. */
    private static @Nullable Result rideRefusalForCurrentDuty(ServerPlayer player, Guard guard, MountKind kind) {
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        if (!MountedDutyCheck.checked(duty.role())) return null;
        MinecraftServer server = player.level().getServer();
        GarrisonData data = GarrisonData.get(server);
        if (duty.role().isCamp()) {
            Optional<Camp> camp = duty.owner().flatMap(data::camp);
            ServerLevel level = camp.map(c -> server.getLevel(c.dimension())).orElse(null);
            if (level == null) return null;
            return rideRefusal(level, guard, duty.owner().get(), camp.get().view(duty.owner().get()), duty.role(), duty.postId(), duty.routeId(), kind);
        }
        Optional<Territory> territory = duty.territoryId().flatMap(data::territory);
        if (territory.isEmpty() || !(guard.level() instanceof ServerLevel level)) return null;
        Optional<Settlement> settlement = data.settlement(territory.get().settlementId());
        if (settlement.isEmpty() || !settlement.get().dimension().equals(level.dimension())) return null;
        return rideRefusal(level, guard, territory.get().id(), territory.get(), duty.role(), duty.postId(), duty.routeId(), kind);
    }

    /**
     * The mounted duty check for one duty of a guard on a mount of {@code kind}; null when it passes (or the role is never checked).
     * Refuses with {@code duty_not_rideable} (reason text and position of the first blocker) or {@code ride_check_unloaded},
     * and carries the blockers in the result.
     */
    private static @Nullable Result rideRefusal(ServerLevel level, Guard guard, UUID owner, Territory zone, GuardRole role,
                                                Optional<UUID> postId, Optional<UUID> routeId, MountKind kind) {
        if (!MountedDutyCheck.checked(role)) return null;
        // The horse's feet, not the rider at saddle height.
        var horse = guard.getRootVehicle();
        BlockPos from = guard.level() == level ? BlockPos.containing(horse.getX(), horse.getY() + 0.5, horse.getZ()) : null;
        MountedDutyCheck.Result result = MountedDutyCheck.check(level, owner, zone, role, postId, routeId, from, kind);
        if (result.ok()) return null;
        var first = result.first().get();
        if (result.unloaded()) return Result.refuseRide("ride_check_unloaded", result.blockers());
        BlockPos at = first.pos();
        return Result.refuseRide("duty_not_rideable", result.blockers(),
                Component.translatable("message.guardvillagersgarrison.ride_blocker." + first.reason().key()),
                at.getX() + ", " + at.getY() + ", " + at.getZ());
    }

    private static Result postTaken(MinecraftServer server, UUID holder) {
        return Result.refuse("post_taken", PostHolders.shownName(server, holder));
    }

    /**
     * Takes a guard off its territory or camp duty: no territory, post, route or leader any more, and it goes to its stored
     * home (without one the duty repair picks it). Owner and settlement stay, so this is no release. It needs the authority
     * the duty itself needs: ASSIGN for a territory duty, CAMP for a camp duty.
     */
    public static Result unassign(ServerPlayer player, Guard guard) {
        Result viaDriver = viaDriver(player, guard,
                guard.getData(ModAttachments.GUARD_DUTY).role().isCamp() ? Order.CAMP : Order.ASSIGN, g -> unassign(player, g));
        if (viaDriver != null) return viaDriver;
        if (!loaded(guard)) return Result.refuse("unavailable");
        GuardRole role = guard.getData(ModAttachments.GUARD_DUTY).role();
        boolean territory = role == GuardRole.AREA || role == GuardRole.POST || role == GuardRole.PATROL;
        // A player who may give this guard no order at all does not learn what it does.
        if (territory || role.isCamp() || Authority.allowed(player, guard) == 0) {
            Result check = check(player, guard, role.isCamp() ? Order.CAMP : Order.ASSIGN);
            if (!check.success()) return check;
        } else {
            return Result.refuse("no_duty");
        }
        boolean following = guard.isFollowing();
        DutyState.of(guard).orderGiven();
        endFollowing(guard);
        // Ending a follow far away would make the spot its new home (a dismissal); here the stored home must survive.
        if (following) DutyState.of(guard).followRevoked();
        update(guard, d -> d.withRole(GuardRole.HOME).withLeader(Optional.empty())
                .withTerritoryId(Optional.empty()).withPostId(Optional.empty()).withRouteId(Optional.empty()));
        return Result.OK;
    }

    /**
     * Moves only the home of a guard; its duty, follow and assignment stay. A guard without any duty gets the HOME role,
     * because the adoption by its settlement would replace the home otherwise. For a guard that holds position it changes the
     * home it goes back to. The spot needs what a post needs: near the player, loaded, standing room, for a member within its
     * settlement's shape reach.
     */
    public static Result moveHome(ServerPlayer player, Guard guard, BlockPos spot) {
        Result viaDriver = viaDriver(player, guard, Order.HOME, g -> moveHome(player, g, spot));
        if (viaDriver != null) return viaDriver;
        Result check = check(player, guard, Order.HOME);
        if (!check.success()) return check;
        if (!(player.level() instanceof ServerLevel level) || guard.level() != level) return Result.refuse("unavailable");
        GuardDuty before = guard.getData(ModAttachments.GUARD_DUTY);
        String bounds = ShapeChecks.spotBounds(level, spot);
        if (bounds != null) return spotRefusal(bounds);
        Result memberRefusal = memberHomeRefusal(level, before, spot);
        if (memberRefusal != null) return memberRefusal;
        String problem = ShapeChecks.spotProblem(player, level, spot);
        if (problem != null) return spotRefusal(problem);
        GlobalPos home = GlobalPos.of(level.dimension(), spot.immutable());
        applyHome(guard, home);
        return Result.OK;
    }

    /** The spot refusals keep their territory texts (they say nothing territory-specific). */
    private static Result spotRefusal(String key, Object... args) {
        return new Result(Component.translatable("message.guardvillagersgarrison.territory." + key, args));
    }

    private static Result campRefusal(String key) {
        return new Result(Component.translatable("message.guardvillagersgarrison.camp." + key));
    }

    public static Result rename(ServerPlayer player, Guard guard, String text) {
        return rename(player, guard, text, Optional.empty());
    }

    /** {@code gender}: the choice from the rename page; empty keeps the guard's gender. */
    public static Result rename(ServerPlayer player, Guard guard, String text, Optional<io.github.linusx1402.garrison.naming.GuardGender> gender) {
        Result check = check(player, guard, Order.RENAME);
        if (!check.success()) return check;
        String name = text == null ? "" : text.strip();
        if (name.length() > Limits.NAME_LENGTH || name.chars().anyMatch(Character::isISOControl)) {
            return Result.refuse("bad_name");
        }
        // Settle the gender first: it may be derived from the name that is about to go.
        io.github.linusx1402.garrison.naming.GuardGenders.of(guard);
        gender.ifPresent(g -> io.github.linusx1402.garrison.naming.GuardGenders.set(guard, g));
        // Literal on purpose: the text is never parsed as JSON, a selector or a translation key.
        guard.setCustomName(name.isEmpty() ? null : Component.literal(name));
        io.github.linusx1402.garrison.ai.Rosters.update(guard); // the roster shows the name of unloaded guards
        endPatrolling(guard);
        return Result.OK;
    }

    public static Result release(ServerPlayer player, Guard guard) {
        Result check = check(player, guard, Order.RELEASE);
        if (!check.success()) return check;
        Optional<Guard> partner = Seats.pairOf(guard);
        if (partner.isPresent()) {
            Result other = check(player, partner.get(), Order.RELEASE);
            if (!other.success()) return other;
            PairRelease plan = pairRelease(guard, partner.get());
            clearAll(partner.get(), plan);
            clearAll(guard, plan);
            return Result.OK;
        }
        clearAll(guard);
        return Result.OK;
    }

    /** Operator command path: no player authority, the caller has checked the command permission level. */
    public static boolean adminRelease(Guard guard) {
        if (!loaded(guard)) return false;
        Optional<Guard> partner = Seats.pairOf(guard);
        if (partner.isPresent() && loaded(partner.get())) {
            PairRelease plan = pairRelease(guard, partner.get());
            clearAll(partner.get(), plan);
            clearAll(guard, plan);
        } else clearAll(guard);
        return true;
    }

    /** Where the two guards of a released pair end up. They never end in different states. */
    private enum PairRelease { ORIGIN, STAY, STRAY }

    /**
     * ORIGIN: both have the same origin and it has room for the one or two of them that are not members yet, as for a single
     * guard. Otherwise (different origins, or no room): if the settlement both are members of is the origin of one of them
     * (or neither has an origin left), both stay in it as unowned members; in every other case both become strays.
     */
    private static PairRelease pairRelease(Guard a, Guard b) {
        GuardDuty da = a.getData(ModAttachments.GUARD_DUTY);
        GuardDuty db = b.getData(ModAttachments.GUARD_DUTY);
        GarrisonData data = GarrisonData.get(a.level().getServer());
        Optional<Settlement> originA = da.membership().origin().flatMap(data::settlement);
        Optional<Settlement> originB = db.membership().origin().flatMap(data::settlement);
        if (originA.isPresent() && originB.isPresent() && originA.get().id().equals(originB.get().id())
                && originA.get().dimension().equals(a.level().dimension())) {
            Settlement origin = originA.get();
            int joining = (Memberships.isMemberOf(da, origin.id()) ? 0 : 1) + (Memberships.isMemberOf(db, origin.id()) ? 0 : 1);
            if (Caps.members(data, origin) + joining <= io.github.linusx1402.garrison.rules.SettlementCaps.capFor(data, origin)) return PairRelease.ORIGIN;
        }
        Optional<java.util.UUID> common = da.membership().settlement().filter(id -> db.membership().settlement().equals(Optional.of(id)))
                .filter(id -> Memberships.isMemberOf(da, id) && Memberships.isMemberOf(db, id));
        if (common.isPresent()) {
            boolean isOrigin = originA.filter(o -> o.id().equals(common.get())).isPresent() || originB.filter(o -> o.id().equals(common.get())).isPresent();
            if (isOrigin || originA.isEmpty() && originB.isEmpty()) return PairRelease.STAY;
        }
        return PairRelease.STRAY;
    }

    /** The leader lost the commander's trust: stop at once, without any order from a player. */
    public static void endUntrustedFollow(Guard guard) {
        endFollowing(guard);
        // Not a dismissal: the commander did not send the guard away, so its stored home must survive.
        DutyState.of(guard).followRevoked();
        clearLeader(guard);
    }

    static void clearLeader(Guard guard) {
        update(guard, d -> d.withLeader(Optional.empty()));
    }

    static boolean loaded(Guard guard) {
        return guard.isAlive() && !guard.isRemoved() && guard.level() instanceof ServerLevel level
                && level.isLoaded(guard.blockPosition());
    }

    /**
     * A village guard cannot follow anyone (a legacy follow, or one started through the base route before the ownership
     * rules): it stops without a message. Like a revoked follow this is no dismissal, so its stored home survives.
     */
    public static void endVillageFollow(Guard guard) {
        endUntrustedFollow(guard);
    }

    /** A settlement member's home must lie in its claimed land, in its dimension. Null when the spot is fine or the guard has no settlement. */
    private static Result memberHomeRefusal(ServerLevel level, GuardDuty duty, BlockPos spot) {
        GarrisonData data = GarrisonData.get(level.getServer());
        Optional<Settlement> member = Memberships.settlementOf(data, duty);
        if (member.isEmpty()) return null;
        if (!member.get().dimension().equals(level.dimension())) return Result.refuse("home_dimension");
        boolean inside = data.land(member.get().id()).map(l -> LandShapes.inside(spot, l.chunks())).orElse(false);
        return inside ? null : spotRefusal("spot_outside_land");
    }

    private static Result placeAt(ServerPlayer player, Guard guard, BlockPos spot, GuardRole role) {
        Result viaDriver = viaDriver(player, guard, role == GuardRole.STAY ? Order.STAY : Order.HOME,
                g -> placeAt(player, g, spot, role));
        if (viaDriver != null) return viaDriver;
        Result check = check(player, guard, role == GuardRole.STAY ? Order.STAY : Order.HOME);
        if (!check.success()) return check;
        if (role == GuardRole.HOME && guard.level() instanceof ServerLevel level) {
            Result memberRefusal = memberHomeRefusal(level, guard.getData(ModAttachments.GUARD_DUTY), spot);
            if (memberRefusal != null) return memberRefusal;
        }
        GlobalPos home = GlobalPos.of(guard.level().dimension(), spot.immutable());
        DutyState.of(guard).orderGiven();
        endFollowing(guard);
        update(guard, d -> d.withRole(role).withHome(Optional.of(home))
                .withHeldHome(role == GuardRole.STAY ? (d.role() == GuardRole.STAY ? d.heldHome() : d.home()) : Optional.empty())
                .withLeader(Optional.empty())
                .withTerritoryId(Optional.empty()).withPostId(Optional.empty()).withRouteId(Optional.empty()));
        return Result.OK;
    }

    /**
     * Each order checks itself; no order claims a guard (ownership only comes from recruiting, converting and old saves).
     * The refusal names why: a stray takes no orders, a village guard does not follow, an unowned guard has nobody to be
     * released from; anything else is {@code denied}.
     */
    private static Result check(ServerPlayer player, Guard guard, Order order) {
        if (!loaded(guard)) return Result.refuse("unavailable");
        if (Authority.mayOrder(player, guard, order)) return Result.OK;
        if (!Authority.isActing(player)) return Result.refuse("denied");
        GuardKind kind = Authority.kindOf(guard);
        if (kind == GuardKind.STRAY) return Result.refuse("stray");
        if (order == Order.FOLLOW && kind == GuardKind.VILLAGE) return Result.refuse("village_no_follow");
        if (order == Order.MOUNT && kind == GuardKind.VILLAGE) return Result.refuse("village_no_mount");
        if (order == Order.RELEASE && !kind.isOwned()) return Result.refuse("not_owned");
        return Result.refuse("denied");
    }

    /**
     * A pair acts as one: an order given to either rider goes to the driver, and the player needs the permission for both.
     * Null when the guard is alone or already the driver and the order carries on as for any guard; a refusal or the
     * driver's result otherwise.
     */
    private static @Nullable Result viaDriver(ServerPlayer player, Guard guard, Order order,
                                              java.util.function.Function<Guard, Result> again) {
        Optional<Guard> partner = Seats.pairOf(guard);
        if (partner.isEmpty()) {
            // Steering for a driver that cannot be found: nobody is coming back, so it drives and takes the order itself.
            if (Seats.steersForDriver(guard)) PairOrders.promote(guard);
            return null;
        }
        Result mine = check(player, guard, order);
        if (!mine.success()) return mine;
        Result other = check(player, partner.get(), order);
        if (!other.success()) return other;
        Guard driver = Seats.driverOf(guard);
        return driver == guard ? null : again.apply(driver);
    }

    private static void endFollowing(Guard guard) {
        guard.setFollowing(false);
        endPatrolling(guard);
    }

    private static void endPatrolling(Guard guard) {
        guard.setPatrolling(false);
    }

    /**
     * Clears owner, leader, role, territory, post, route and home, and sends the guard where {@link ReleaseRule} says: back
     * to its origin as an unowned member while that settlement exists, is in the guard's dimension and has room (it then
     * settles HOME at the centre through the usual adoption); a member of its origin stays there, and so does a member of any
     * settlement that has no origin to go to; anything else becomes a stray that keeps its origin. No refund.
     */
    private static void clearAll(Guard guard) {
        clearAll(guard, null);
    }

    /** {@code plan}: the answer of {@link #pairRelease} for a pair released together, null for a single guard. */
    private static void clearAll(Guard guard, @Nullable PairRelease plan) {
        // A release never dismounts: a guard on its own horse keeps it and still wants it, so an unseat later is
        // remounted. A guard on foot stops wanting a mount (a pending remount or Mount order ends here).
        DutyState.of(guard).setMountTarget(null);
        MountLink link = Mounts.link(guard);
        if (!Seats.ridesLinkedMount(guard)) link = link.withWants(false);
        guard.setData(ModAttachments.MOUNT, link.withUnseatedAt(0L));
        endFollowing(guard);
        GuardDuty before = guard.getData(ModAttachments.GUARD_DUTY);
        Membership membership = before.membership();
        MinecraftServer server = guard.level().getServer();
        GarrisonData data = GarrisonData.get(server);
        Optional<Settlement> origin = membership.origin().flatMap(data::settlement);
        boolean memberOfOrigin = origin.isPresent() && Memberships.isMemberOf(before, origin.get().id());
        ReleaseRule.Target target = ReleaseRule.target(origin.isPresent(),
                origin.isPresent() && origin.get().dimension().equals(guard.level().dimension()),
                origin.isPresent() && (plan != null ? plan == PairRelease.ORIGIN : Caps.settlementRoom(data, origin.get())), memberOfOrigin, Memberships.isMember(data, before));
        if (plan == PairRelease.STAY) target = ReleaseRule.Target.STAY_MEMBER;
        else if (plan == PairRelease.STRAY) target = ReleaseRule.Target.STRAY;
        Membership next = switch (target) {
            case ORIGIN -> membership.left().joined(origin.get().id(), Rosters.now(server));
            case STAY_MEMBER -> membership;
            case STRAY -> membership.left();
        };
        // Only /garrison release reaches an unowned guard: a village guard has no owner to leave, so it stays in its village.
        if (before.owner().isEmpty() && Memberships.isMember(data, before)) next = membership;
        GuardDuties.set(guard, GuardDuty.UNASSIGNED.withMembership(next));
    }

    private static void update(Guard guard, java.util.function.UnaryOperator<GuardDuty> change) {
        GuardDuties.set(guard, change.apply(guard.getData(ModAttachments.GUARD_DUTY)));
    }
}
