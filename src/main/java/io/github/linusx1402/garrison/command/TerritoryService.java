package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.ai.GuardDuties;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Area;
import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.model.Names;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.ShapeReach;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.network.NetLimits;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.registry.ModDataComponents;
import io.github.linusx1402.garrison.registry.ModItems;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.settlement.Memberships;
import io.github.linusx1402.garrison.settlement.RosterLookup;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * All changes to territories. Each method checks the authority and the limits itself, so a handler that forgets
 * a check still cannot change anything it should not. A refused call changes nothing.
 *
 * <p>Distances use the player's position: the nearest point of a shape, or the spot itself, must be within
 * {@link NetLimits#ORDERS_REACH} blocks. Every point of a shape must lie within
 * {@link ShapeReach#of} horizontal blocks of the settlement centre (villages: settlement radius plus margin; boards: the
 * board reach). Shapes that already lie beyond it stay, but a route with a far point cannot be extended.
 */
public final class TerritoryService {
    private TerritoryService() {}

    /** Outcome of {@link #create}: the new territory's ID on success. */
    public record Created(GuardOrders.Result result, @Nullable UUID id) {}

    public static Created create(ServerPlayer player, Settlement settlement, String rawName) {
        if (!Authority.manages(player, settlement.id())) {
            boolean owned = GarrisonData.get(player.level().getServer()).access(settlement.id()).owner().isPresent();
            return new Created(refuse(owned ? "denied" : "no_rank"), null);
        }
        if (!sameDimension(player, settlement)) return new Created(refuse("wrong_dimension"), null);
        String name = cleanName(rawName);
        if (name == null) return new Created(refuse("bad_name"), null);
        GarrisonData data = GarrisonData.get(player.level().getServer());
        if (data.territoriesOf(settlement.id()).size() >= Limits.TERRITORIES_PER_SETTLEMENT) {
            return new Created(refuse("limit_territories"), null);
        }
        Territory territory = Territory.create(UUID.randomUUID(), name, settlement.id());
        data.putTerritory(territory);
        return new Created(GuardOrders.Result.OK, territory.id());
    }

    public static GuardOrders.Result rename(ServerPlayer player, UUID territoryId, String rawName) {
        return edit(player, territoryId, (level, settlement, territory) -> {
            String name = cleanName(rawName);
            if (name == null) return refuse("bad_name");
            GarrisonData.get(level.getServer()).putTerritory(territory.withName(name));
            return GuardOrders.Result.OK;
        });
    }

    public static GuardOrders.Result delete(ServerPlayer player, UUID territoryId) {
        return edit(player, territoryId, (level, settlement, territory) -> {
            remove(level, settlement, territoryId);
            return GuardOrders.Result.OK;
        });
    }

    /** Operator command path: no player authority, the caller has checked the command permission level. */
    public static boolean adminDelete(MinecraftServer server, UUID territoryId) {
        GarrisonData data = GarrisonData.get(server);
        Optional<Settlement> settlement = data.territory(territoryId).flatMap(t -> data.settlement(t.settlementId()));
        ServerLevel level = settlement.map(s -> server.getLevel(s.dimension())).orElse(null);
        if (level == null) return false;
        remove(level, settlement.get(), territoryId);
        return true;
    }

    /** Deletes the territory and sends its guards home. {@code level} is the settlement's level. */
    private static void remove(ServerLevel level, Settlement settlement, UUID territoryId) {
        remove(level.getServer(), level, settlement, territoryId);
    }

    /**
     * The one removal path (player delete, operator delete, dissolve). {@code level} is the settlement's level, or null
     * when that dimension is not loaded: then only the tombstone is written and guards are repaired when they load.
     */
    static void remove(MinecraftServer server, @Nullable ServerLevel level, Settlement settlement, UUID territoryId) {
        GlobalPos centre = GlobalPos.of(settlement.dimension(), settlement.center());
        GarrisonData data = GarrisonData.get(server);
        data.removeTerritory(territoryId);
        // Guards that are unloaded now are sent home by DutyState.repair when they load, using this record.
        data.addTombstone(territoryId, settlement.id(), centre,
                level != null ? level.getGameTime() : server.overworld().getGameTime());
        if (level == null) return;
        // Loaded guards are repaired now; unloaded ones by the duty validation when they load.
        forGuards(level, settlement, g -> {
            GuardDuty d = g.getData(ModAttachments.GUARD_DUTY);
            if (d.territoryId().filter(territoryId::equals).isEmpty()) return d;
            return d.withRole(GuardRole.HOME).withHome(Optional.of(centre))
                    .withTerritoryId(Optional.empty()).withPostId(Optional.empty()).withRouteId(Optional.empty());
        });
    }

    public static GuardOrders.Result addArea(ServerPlayer player, UUID territoryId, Area area) {
        return edit(player, territoryId, (level, settlement, territory) -> {
            if (territory.areas().size() >= Limits.AREAS_PER_TERRITORY) return refuse("limit_areas");
            GuardOrders.Result shape = checkShape(player, level, settlement, area);
            if (!shape.success()) return shape;
            List<AreaEntry> areas = new ArrayList<>(territory.areas());
            areas.add(new AreaEntry(UUID.randomUUID(), area, territory.defaultName(Territory.AREA_PREFIX)));
            GarrisonData.get(level.getServer()).putTerritory(territory.withAreas(areas));
            return GuardOrders.Result.OK;
        });
    }

    public static GuardOrders.Result removeArea(ServerPlayer player, UUID territoryId, UUID areaId) {
        return edit(player, territoryId, (level, settlement, territory) -> {
            List<AreaEntry> areas = new ArrayList<>(territory.areas());
            if (!areas.removeIf(a -> a.id().equals(areaId))) return refuse("unknown_area");
            GarrisonData.get(level.getServer()).putTerritory(territory.withAreas(areas));
            return GuardOrders.Result.OK;
        });
    }

    /** Same rules as post and route names: cleaned, 1 to 32 characters, unique among the territory's areas, posts and routes. */
    public static GuardOrders.Result renameArea(ServerPlayer player, UUID territoryId, UUID areaId, String rawName) {
        return edit(player, territoryId, (level, settlement, territory) -> {
            String name = cleanName(rawName);
            if (name == null) return refuse("bad_name");
            if (territory.nameTaken(name, areaId)) return refuse("duplicate_name");
            List<AreaEntry> areas = new ArrayList<>(territory.areas());
            for (int i = 0; i < areas.size(); i++) {
                if (areas.get(i).id().equals(areaId)) {
                    areas.set(i, areas.get(i).withName(name));
                    GarrisonData.get(level.getServer()).putTerritory(territory.withAreas(areas));
                    return GuardOrders.Result.OK;
                }
            }
            return refuse("unknown_area");
        });
    }

    /** A blank name becomes the stored default, the lowest "Post n" this territory does not use; the default is data, not a translation. */
    public static GuardOrders.Result addPost(ServerPlayer player, UUID territoryId, BlockPos pos, String rawName) {
        return edit(player, territoryId, (level, settlement, territory) -> {
            if (territory.posts().size() >= Limits.POSTS_PER_TERRITORY) return refuse("limit_posts");
            String name = isBlank(rawName) ? territory.defaultName(Territory.POST_PREFIX) : cleanName(rawName);
            if (name == null) return refuse("bad_name");
            if (territory.nameTaken(name, null)) return refuse("duplicate_name");
            GuardOrders.Result spot = checkSpot(player, level, settlement, pos);
            if (!spot.success()) return spot;
            if (territory.posts().stream().anyMatch(p -> p.pos().equals(pos))) return refuse("duplicate_spot");
            List<Post> posts = new ArrayList<>(territory.posts());
            posts.add(new Post(UUID.randomUUID(), pos.immutable(), name));
            GarrisonData.get(level.getServer()).putTerritory(territory.withPosts(posts));
            return GuardOrders.Result.OK;
        });
    }

    public static GuardOrders.Result renamePost(ServerPlayer player, UUID territoryId, UUID postId, String rawName) {
        return edit(player, territoryId, (level, settlement, territory) -> {
            String name = cleanName(rawName);
            if (name == null) return refuse("bad_name");
            if (territory.nameTaken(name, postId)) return refuse("duplicate_name");
            List<Post> posts = new ArrayList<>(territory.posts());
            for (int i = 0; i < posts.size(); i++) {
                if (posts.get(i).id().equals(postId)) {
                    posts.set(i, posts.get(i).withName(name));
                    GarrisonData.get(level.getServer()).putTerritory(territory.withPosts(posts));
                    return GuardOrders.Result.OK;
                }
            }
            return refuse("unknown_post");
        });
    }

    public static GuardOrders.Result removePost(ServerPlayer player, UUID territoryId, UUID postId) {
        return edit(player, territoryId, (level, settlement, territory) -> {
            List<Post> posts = new ArrayList<>(territory.posts());
            if (!posts.removeIf(p -> p.id().equals(postId))) return refuse("unknown_post");
            GarrisonData.get(level.getServer()).putTerritory(territory.withPosts(posts));
            // Post guards keep the territory and fall back to its areas.
            forGuards(level, settlement, g -> {
                GuardDuty d = g.getData(ModAttachments.GUARD_DUTY);
                if (d.postId().filter(postId::equals).isEmpty()) return d;
                GuardDuty cleared = d.withPostId(Optional.empty());
                return d.role() == GuardRole.POST ? cleared.withRole(GuardRole.AREA) : cleared;
            });
            return GuardOrders.Result.OK;
        });
    }

    private static boolean isBlank(@Nullable String raw) {
        return raw == null || raw.isBlank();
    }

    /** Blank = the smallest "Route n" no other route of the territory uses; else the cleaned name, null when invalid. */
    private static @Nullable String routeName(Territory territory, @Nullable String raw) {
        if (!isBlank(raw)) return cleanName(raw);
        return territory.defaultName(Territory.ROUTE_PREFIX);
    }

    private interface RouteEdit {
        GuardOrders.Result apply(ServerLevel level, Settlement settlement, Territory territory, PatrolRoute route, int index);
    }

    private static GuardOrders.Result editRoute(ServerPlayer player, UUID territoryId, UUID routeId, RouteEdit change) {
        return edit(player, territoryId, (level, settlement, territory) -> {
            for (int i = 0; i < territory.routes().size(); i++) {
                if (territory.routes().get(i).id().equals(routeId)) {
                    return change.apply(level, settlement, territory, territory.routes().get(i), i);
                }
            }
            return refuse("unknown_route");
        });
    }

    private static GuardOrders.Result putRoute(ServerLevel level, Territory territory, int index, PatrolRoute route) {
        List<PatrolRoute> routes = new ArrayList<>(territory.routes());
        routes.set(index, route);
        GarrisonData.get(level.getServer()).putTerritory(territory.withRoutes(routes));
        return GuardOrders.Result.OK;
    }

    /** Drops the route; guards walking it fall back to the first route (like removed posts). */
    private static GuardOrders.Result dropRoute(ServerLevel level, Settlement settlement, Territory territory, int index) {
        UUID routeId = territory.routes().get(index).id();
        List<PatrolRoute> routes = new ArrayList<>(territory.routes());
        routes.remove(index);
        GarrisonData.get(level.getServer()).putTerritory(territory.withRoutes(routes));
        forGuards(level, settlement, g -> {
            GuardDuty d = g.getData(ModAttachments.GUARD_DUTY);
            return d.routeId().filter(routeId::equals).isEmpty() ? d : d.withRouteId(Optional.empty());
        });
        return GuardOrders.Result.OK;
    }

    /** Starts a route with one point. A blank name becomes the stored default "Route n". */
    public static GuardOrders.Result startRoute(ServerPlayer player, UUID territoryId, String rawName, BlockPos pos) {
        return edit(player, territoryId, (level, settlement, territory) -> {
            if (territory.routes().size() >= Limits.ROUTES_PER_TERRITORY) return refuse("limit_routes");
            String name = routeName(territory, rawName);
            if (name == null) return refuse("bad_name");
            if (territory.nameTaken(name, null)) return refuse("duplicate_name");
            GuardOrders.Result spot = checkSpot(player, level, settlement, pos);
            if (!spot.success()) return spot;
            List<PatrolRoute> routes = new ArrayList<>(territory.routes());
            routes.add(new PatrolRoute(UUID.randomUUID(), name, List.of(pos.immutable())));
            GarrisonData.get(level.getServer()).putTerritory(territory.withRoutes(routes));
            return GuardOrders.Result.OK;
        });
    }

    /** {@code at} must equal the point at {@code index}, else the client worked from an outdated route. */
    private static boolean stale(PatrolRoute route, int index, BlockPos at) {
        return !route.points().get(index).equals(at);
    }

    public static GuardOrders.Result insertRoutePoint(ServerPlayer player, UUID territoryId, UUID routeId, int after,
                                                      BlockPos at, BlockPos pos) {
        return editRoute(player, territoryId, routeId, (level, settlement, territory, route, idx) -> {
            if (after < 0 || after >= route.points().size()) return refuse("bad_index");
            if (stale(route, after, at)) return refuse("stale_patrol");
            if (route.points().size() >= Limits.PATROL_POINTS) return refuse("limit_patrol");
            if (route.points().contains(pos)) return refuse("duplicate_spot");
            GuardOrders.Result beyond = routeBeyondReach(settlement, route);
            if (!beyond.success()) return beyond;
            int max = io.github.linusx1402.garrison.GarrisonConfig.MAX_PATROL_SPACING.get();
            BlockPos next = after + 1 < route.points().size() ? route.points().get(after + 1) : null;
            if (io.github.linusx1402.garrison.model.PatrolSpacing.violates(pos, route.points().get(after), next, max)) {
                return new GuardOrders.Result(Component.translatable("message.guardvillagersgarrison.territory.patrol_spacing", max));
            }
            PatrolRoute grown = route.insertAfter(after, pos.immutable());
            // A new last point of a closed route (with a join) makes a new closing link: that is limited too. Open routes are not (closingTooFar is false without a join).
            if (after == route.points().size() - 1
                    && io.github.linusx1402.garrison.model.PatrolSpacing.closingTooFar(grown.points(), grown.join(), max)) {
                return new GuardOrders.Result(Component.translatable("message.guardvillagersgarrison.territory.patrol_spacing", max));
            }
            GuardOrders.Result spot = checkSpot(player, level, settlement, pos);
            if (!spot.success()) return spot;
            return putRoute(level, territory, idx, grown);
        });
    }

    /** Removes one point; the join rules are {@link io.github.linusx1402.garrison.model.RouteMath#remove}. The last point takes the route with it. */
    public static GuardOrders.Result removeRoutePoint(ServerPlayer player, UUID territoryId, UUID routeId, int index,
                                                      BlockPos at) {
        return editRoute(player, territoryId, routeId, (level, settlement, territory, route, idx) -> {
            if (index < 0 || index >= route.points().size()) return refuse("bad_index");
            if (stale(route, index, at)) return refuse("stale_patrol");
            // The re-appended copy of a removed join point needs no new spot check: its block was valid already.
            PatrolRoute shrunk = route.removePoint(index);
            if (shrunk.points().isEmpty()) return dropRoute(level, settlement, territory, idx);
            return putRoute(level, territory, idx, shrunk);
        });
    }

    /** Links the last point back to the point at {@code index}. */
    public static GuardOrders.Result finishRoute(ServerPlayer player, UUID territoryId, UUID routeId, int index, BlockPos at) {
        return editRoute(player, territoryId, routeId, (level, settlement, territory, route, idx) -> {
            if (route.points().size() < 2) return refuse("patrol_too_short");
            if (index < 0 || index >= route.points().size()) return refuse("bad_index");
            if (stale(route, index, at)) return refuse("stale_patrol");
            GuardOrders.Result beyond = routeBeyondReach(settlement, route);
            if (!beyond.success()) return beyond;
            PatrolRoute finished = route.finish(index);
            int max = io.github.linusx1402.garrison.GarrisonConfig.MAX_PATROL_SPACING.get();
            if (io.github.linusx1402.garrison.model.PatrolSpacing.closingTooFar(finished.points(), finished.join(), max)) {
                return new GuardOrders.Result(Component.translatable("message.guardvillagersgarrison.territory.patrol_spacing", max));
            }
            return putRoute(level, territory, idx, finished);
        });
    }

    public static GuardOrders.Result removeRoute(ServerPlayer player, UUID territoryId, UUID routeId) {
        return editRoute(player, territoryId, routeId, (level, settlement, territory, route, idx) -> dropRoute(level, settlement, territory, idx));
    }

    public static GuardOrders.Result renameRoute(ServerPlayer player, UUID territoryId, UUID routeId, String rawName) {
        return editRoute(player, territoryId, routeId, (level, settlement, territory, route, idx) -> {
            String name = cleanName(rawName);
            if (name == null) return refuse("bad_name");
            if (territory.nameTaken(name, routeId)) return refuse("duplicate_name");
            return putRoute(level, territory, idx, route.withName(name));
        });
    }

    /** Writes the territory to the orders scroll in the player's hands or inventory; refuses when there is none. */
    public static GuardOrders.Result select(ServerPlayer player, UUID territoryId) {
        return edit(player, territoryId, (level, settlement, territory) -> {
            ItemStack orders = findOrders(player);
            if (orders.isEmpty()) return refuse("no_scroll");
            orders.remove(ModDataComponents.ACTIVE_CAMP.get()); // never both: a territory replaces the camp selection
            orders.set(ModDataComponents.ACTIVE_TERRITORY.get(), territoryId);
            return GuardOrders.Result.OK;
        });
    }

    /** Main hand, then off hand, then the first orders scroll anywhere in the inventory; empty when there is none. */
    public static ItemStack findOrders(ServerPlayer player) {
        if (player.getMainHandItem().is(ModItems.ORDERS_SCROLL.get())) return player.getMainHandItem();
        if (player.getOffhandItem().is(ModItems.ORDERS_SCROLL.get())) return player.getOffhandItem();
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(ModItems.ORDERS_SCROLL.get())) return stack;
        }
        return ItemStack.EMPTY;
    }

    /** The orders scroll in a hand (main first), else empty. */
    public static ItemStack heldOrders(ServerPlayer player) {
        if (player.getMainHandItem().is(ModItems.ORDERS_SCROLL.get())) return player.getMainHandItem();
        return player.getOffhandItem().is(ModItems.ORDERS_SCROLL.get()) ? player.getOffhandItem() : ItemStack.EMPTY;
    }

    /** An orders scroll in either hand: what the orders scroll actions require. */
    public static boolean holdsOrders(ServerPlayer player) {
        return player.getMainHandItem().is(ModItems.ORDERS_SCROLL.get()) || player.getOffhandItem().is(ModItems.ORDERS_SCROLL.get());
    }

    // ---- internals ------------------------------------------------------------------------------------------

    private interface Edit {
        GuardOrders.Result apply(ServerLevel level, Settlement settlement, Territory territory);
    }

    /** The checks every change shares: live player, known territory and settlement, authority, same dimension. */
    private static GuardOrders.Result edit(ServerPlayer player, UUID territoryId, Edit edit) {
        if (!Authority.isActing(player) || !(player.level() instanceof ServerLevel level)) return refuse("denied");
        GarrisonData data = GarrisonData.get(level.getServer());
        Optional<Territory> territory = data.territory(territoryId);
        if (territory.isEmpty()) return refuse("unknown_territory");
        if (!Authority.mayEditTerritory(player, territory.get())) return refuse("denied");
        Optional<Settlement> settlement = data.settlement(territory.get().settlementId());
        if (settlement.isEmpty() || !sameDimension(player, settlement.get())) return refuse("wrong_dimension");
        return edit.apply(level, settlement.get(), territory.get());
    }

    private static boolean sameDimension(ServerPlayer player, Settlement settlement) {
        return player.level().dimension().equals(settlement.dimension());
    }

    /** Without hidden characters (see {@link Names#clean}), 1 to 32 characters; null for control characters or section signs. */
    public static @Nullable String cleanName(@Nullable String raw) {
        if (raw == null) return null;
        if (raw.chars().anyMatch(c -> Character.isISOControl(c) || c == '\u00a7')) return null;
        String name = Names.clean(raw);
        return name.isEmpty() || name.length() > Limits.NAME_LENGTH ? null : name;
    }

    private static GuardOrders.Result checkShape(ServerPlayer player, ServerLevel level, Settlement settlement, Area area) {
        String problem = ShapeChecks.shapeProblem(level, area);
        if (problem != null) return refuse(problem);
        int reach = ShapeReach.of(settlement);
        if (ShapeReach.farthest(area, settlement.center().getX(), settlement.center().getZ()) > reach) return tooFar(reach);
        if (ShapeChecks.farFromPlayer(player, area)) return refuse("shape_far_player");
        return GuardOrders.Result.OK;
    }

    /** Posts and patrol points: inside the world and the settlement, near the player, standing room in a loaded chunk. */
    private static GuardOrders.Result checkSpot(ServerPlayer player, ServerLevel level, Settlement settlement, BlockPos pos) {
        String bounds = ShapeChecks.spotBounds(level, pos);
        if (bounds != null) return refuse(bounds);
        int reach = ShapeReach.of(settlement);
        if (settlement.horizontalDistance(pos) > reach) return tooFar(reach);
        String problem = ShapeChecks.spotProblem(player, level, pos);
        return problem != null ? refuse(problem) : GuardOrders.Result.OK;
    }

    /**
     * Applies {@code change} to the settlement's loaded members, found through the saved roster wherever they are (no box
     * scan). Every guard with a territory role is a member of that territory's settlement (invariant I1, DutyState.repair),
     * so no assigned guard is missed; an unloaded one is fixed by DutyState.repair when it loads (tombstone, missing post or
     * route). Each change only touches guards of one territory, post or route.
     */
    private static void forGuards(ServerLevel level, Settlement settlement, Function<Guard, GuardDuty> change) {
        GarrisonData data = GarrisonData.get(level.getServer());
        for (RosterEntry entry : List.copyOf(data.members(settlement.id()))) {
            Guard guard = RosterLookup.loaded(level.getServer(), entry).orElse(null);
            if (guard == null || !Memberships.isMemberOf(guard.getData(ModAttachments.GUARD_DUTY), settlement.id())) continue;
            GuardDuty before = guard.getData(ModAttachments.GUARD_DUTY);
            GuardDuty after = change.apply(guard);
            if (!after.equals(before)) GuardDuties.set(guard, after);
        }
    }

    private static GuardOrders.Result tooFar(int reach) {
        return new GuardOrders.Result(Component.translatable("message.guardvillagersgarrison.territory.shape_far_centre", reach));
    }

    /** A route that has a point beyond the settlement's reach cannot get new points; removing the far points lifts this. */
    private static GuardOrders.Result routeBeyondReach(Settlement settlement, PatrolRoute route) {
        int reach = ShapeReach.of(settlement);
        if (!ShapeReach.routeBeyond(route, settlement.center(), reach)) return GuardOrders.Result.OK;
        return new GuardOrders.Result(Component.translatable("message.guardvillagersgarrison.territory.route_beyond_reach", reach));
    }

    private static GuardOrders.Result refuse(String key) {
        return new GuardOrders.Result(Component.translatable("message.guardvillagersgarrison.territory." + key));
    }
}
