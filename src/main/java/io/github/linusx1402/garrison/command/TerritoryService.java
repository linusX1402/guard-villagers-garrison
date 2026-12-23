package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Area;
import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.model.Names;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.RectArea;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.rules.Footing;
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
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * All changes to territories. Each method checks the authority and the limits itself, so a handler that forgets
 * a check still cannot change anything it should not. A refused call changes nothing.
 *
 * <p>Distances use the player's position: the nearest point of a shape, or the spot itself, must be within
 * {@link NetLimits#ORDERS_REACH} blocks. Every point of a shape must lie within
 * {@link Limits#SHAPE_DISTANCE_FROM_CENTRE} horizontal blocks of the settlement centre.
 */
public final class TerritoryService {
    /** Coordinates beyond this are never valid in a world; it keeps the arithmetic below far from overflow. */
    private static final int COORD_LIMIT = 30_000_000;

    private TerritoryService() {}

    /** Outcome of {@link #create}: the new territory's ID on success. */
    public record Created(GuardOrders.Result result, @Nullable UUID id) {}

    public static Created create(ServerPlayer player, Settlement settlement, String rawName) {
        if (!Authority.mayCreateTerritory(player)) return new Created(refuse("no_rank"), null);
        if (!sameDimension(player, settlement)) return new Created(refuse("wrong_dimension"), null);
        String name = cleanName(rawName);
        if (name == null) return new Created(refuse("bad_name"), null);
        GarrisonData data = GarrisonData.get(player.level().getServer());
        if (data.territoriesOf(settlement.id()).size() >= Limits.TERRITORIES_PER_SETTLEMENT) {
            return new Created(refuse("limit_territories"), null);
        }
        Territory territory = Territory.create(UUID.randomUUID(), name, settlement.id(), player.getUUID());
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
    static boolean adminDelete(MinecraftServer server, UUID territoryId) {
        GarrisonData data = GarrisonData.get(server);
        Optional<Settlement> settlement = data.territory(territoryId).flatMap(t -> data.settlement(t.settlementId()));
        ServerLevel level = settlement.map(s -> server.getLevel(s.dimension())).orElse(null);
        if (level == null) return false;
        remove(level, settlement.get(), territoryId);
        return true;
    }

    /** Deletes the territory and sends its guards home. {@code level} is the settlement's level. */
    private static void remove(ServerLevel level, Settlement settlement, UUID territoryId) {
        GarrisonData.get(level.getServer()).removeTerritory(territoryId);
        GlobalPos centre = GlobalPos.of(settlement.dimension(), settlement.center());
        // Loaded guards are repaired now; unloaded ones by the duty validation when they load.
        forGuards(level, g -> {
            GuardDuty d = g.getData(ModAttachments.GUARD_DUTY);
            if (d.territoryId().filter(territoryId::equals).isEmpty()) return d;
            return d.withRole(GuardRole.HOME).withHome(Optional.of(centre))
                    .withTerritoryId(Optional.empty()).withPostId(Optional.empty());
        });
    }

    public static GuardOrders.Result addArea(ServerPlayer player, UUID territoryId, Area area) {
        return edit(player, territoryId, (level, settlement, territory) -> {
            if (territory.areas().size() >= Limits.AREAS_PER_TERRITORY) return refuse("limit_areas");
            GuardOrders.Result shape = checkShape(player, level, settlement, area);
            if (!shape.success()) return shape;
            List<AreaEntry> areas = new ArrayList<>(territory.areas());
            areas.add(new AreaEntry(UUID.randomUUID(), area));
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

    public static GuardOrders.Result addPost(ServerPlayer player, UUID territoryId, BlockPos pos) {
        return edit(player, territoryId, (level, settlement, territory) -> {
            if (territory.posts().size() >= Limits.POSTS_PER_TERRITORY) return refuse("limit_posts");
            GuardOrders.Result spot = checkSpot(player, level, settlement, pos);
            if (!spot.success()) return spot;
            if (territory.posts().stream().anyMatch(p -> p.pos().equals(pos))) return refuse("duplicate_spot");
            List<Post> posts = new ArrayList<>(territory.posts());
            posts.add(new Post(UUID.randomUUID(), pos.immutable()));
            GarrisonData.get(level.getServer()).putTerritory(territory.withPosts(posts));
            return GuardOrders.Result.OK;
        });
    }

    public static GuardOrders.Result removePost(ServerPlayer player, UUID territoryId, UUID postId) {
        return edit(player, territoryId, (level, settlement, territory) -> {
            List<Post> posts = new ArrayList<>(territory.posts());
            if (!posts.removeIf(p -> p.id().equals(postId))) return refuse("unknown_post");
            GarrisonData.get(level.getServer()).putTerritory(territory.withPosts(posts));
            // Post guards keep the territory and fall back to its areas.
            forGuards(level, g -> {
                GuardDuty d = g.getData(ModAttachments.GUARD_DUTY);
                if (d.postId().filter(postId::equals).isEmpty()) return d;
                GuardDuty cleared = d.withPostId(Optional.empty());
                return d.role() == GuardRole.POST ? cleared.withRole(GuardRole.AREA) : cleared;
            });
            return GuardOrders.Result.OK;
        });
    }

    private static List<PatrolRoute> replaceFirst(List<PatrolRoute> routes, PatrolRoute first) {
        List<PatrolRoute> next = new ArrayList<>(routes);
        if (next.isEmpty()) next.add(first);
        else next.set(0, first);
        return next;
    }

    public static GuardOrders.Result addPatrolPoint(ServerPlayer player, UUID territoryId, BlockPos pos) {
        return edit(player, territoryId, (level, settlement, territory) -> {
            // Until the route actions arrive, the old single-patrol actions work on the first route.
            PatrolRoute first = territory.routes().isEmpty() ? new PatrolRoute(UUID.randomUUID(), Territory.LEGACY_ROUTE_NAME, List.of())
                    : territory.routes().getFirst();
            if (first.points().size() >= Limits.PATROL_POINTS) return refuse("limit_patrol");
            GuardOrders.Result spot = checkSpot(player, level, settlement, pos);
            if (!spot.success()) return spot;
            PatrolRoute grown = first.insertAfter(first.points().size() - 1, pos.immutable());
            GarrisonData.get(level.getServer()).putTerritory(territory.withRoutes(replaceFirst(territory.routes(), grown)));
            return GuardOrders.Result.OK;
        });
    }

    public static GuardOrders.Result removePatrolPoint(ServerPlayer player, UUID territoryId, int index) {
        return edit(player, territoryId, (level, settlement, territory) -> {
            if (territory.routes().isEmpty() || index < 0 || index >= territory.routes().getFirst().points().size()) {
                return refuse("bad_index");
            }
            PatrolRoute shrunk = territory.routes().getFirst().removePoint(index);
            List<PatrolRoute> routes = shrunk.points().isEmpty() ? territory.routes().subList(1, territory.routes().size())
                    : replaceFirst(territory.routes(), shrunk);
            GarrisonData.get(level.getServer()).putTerritory(territory.withRoutes(routes));
            return GuardOrders.Result.OK;
        });
    }

    public static GuardOrders.Result clearPatrol(ServerPlayer player, UUID territoryId) {
        return edit(player, territoryId, (level, settlement, territory) -> {
            GarrisonData.get(level.getServer()).putTerritory(territory.withRoutes(List.of()));
            return GuardOrders.Result.OK;
        });
    }

    /** Writes the territory to the orders scroll in the player's hands or inventory; refuses when there is none. */
    public static GuardOrders.Result select(ServerPlayer player, UUID territoryId) {
        return edit(player, territoryId, (level, settlement, territory) -> {
            ItemStack orders = findOrders(player);
            if (orders.isEmpty()) return refuse("no_orders");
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
        long minX;
        long minZ;
        long maxX;
        long maxZ;
        long minY;
        long maxY;
        double farthest;
        long cx = settlement.center().getX();
        long cz = settlement.center().getZ();
        switch (area) {
            case RectArea r -> {
                minX = r.minX(); maxX = r.maxX(); minY = r.minY(); maxY = r.maxY(); minZ = r.minZ(); maxZ = r.maxZ();
                if (!inCoordRange(minX, maxX, minZ, maxZ)) return refuse("shape_bounds");
                if (maxX - minX + 1 > Limits.RECT_SIDE || maxZ - minZ + 1 > Limits.RECT_SIDE
                        || maxY - minY + 1 > Limits.SHAPE_HEIGHT) return refuse("shape_size");
                farthest = Math.hypot(Math.max(Math.abs(minX - cx), Math.abs(maxX - cx)),
                        Math.max(Math.abs(minZ - cz), Math.abs(maxZ - cz)));
            }
            case CircleArea c -> {
                minX = (long) c.centerX() - c.radius(); maxX = (long) c.centerX() + c.radius();
                minZ = (long) c.centerZ() - c.radius(); maxZ = (long) c.centerZ() + c.radius();
                minY = c.minY(); maxY = c.maxY();
                if (!inCoordRange(minX, maxX, minZ, maxZ)) return refuse("shape_bounds");
                if (c.radius() < 1 || c.radius() > Limits.CIRCLE_RADIUS || maxY - minY + 1 > Limits.SHAPE_HEIGHT) {
                    return refuse("shape_size");
                }
                farthest = Math.hypot(c.centerX() - cx, c.centerZ() - cz) + c.radius();
            }
        }
        if (minY < level.getMinY() || maxY > level.getMaxY()) return refuse("shape_bounds");
        if (farthest > Limits.SHAPE_DISTANCE_FROM_CENTRE) return refuse("shape_far_centre");
        BlockPos at = player.blockPosition();
        if (area.distance(at.getX(), at.getY(), at.getZ()) > NetLimits.ORDERS_REACH) return refuse("shape_far_player");
        return GuardOrders.Result.OK;
    }

    private static boolean inCoordRange(long minX, long maxX, long minZ, long maxZ) {
        return Math.min(minX, minZ) >= -COORD_LIMIT && Math.max(maxX, maxZ) <= COORD_LIMIT;
    }

    /** Posts and patrol points: inside the world and the settlement, near the player, standing room in a loaded chunk. */
    private static GuardOrders.Result checkSpot(ServerPlayer player, ServerLevel level, Settlement settlement, BlockPos pos) {
        if (Math.abs(pos.getX()) > COORD_LIMIT || Math.abs(pos.getZ()) > COORD_LIMIT
                || pos.getY() < level.getMinY() || pos.getY() > level.getMaxY()) return refuse("shape_bounds");
        if (settlement.horizontalDistance(pos) > Limits.SHAPE_DISTANCE_FROM_CENTRE) return refuse("shape_far_centre");
        if (player.distanceToSqr(Vec3.atCenterOf(pos)) > NetLimits.ORDERS_REACH * NetLimits.ORDERS_REACH) return refuse("shape_far_player");
        // Checked before any block read: reading an unloaded chunk would load it.
        if (!level.isLoaded(pos)) return refuse("unloaded");
        if (pos.getY() <= level.getMinY()) return refuse("no_floor");
        Optional<String> footing = Footing.check(level, pos);
        if (footing.isPresent()) return refuse(footing.get());
        return GuardOrders.Result.OK;
    }

    private static void forGuards(ServerLevel level, Function<Guard, GuardDuty> change) {
        for (Guard guard : level.getEntities(EntityTypeTest.forClass(Guard.class), g -> g.isAlive())) {
            GuardDuty before = guard.getData(ModAttachments.GUARD_DUTY);
            GuardDuty after = change.apply(guard);
            if (!after.equals(before)) guard.setData(ModAttachments.GUARD_DUTY, after);
        }
    }

    private static GuardOrders.Result refuse(String key) {
        return new GuardOrders.Result(Component.translatable("message.guardvillagersgarrison.territory." + key));
    }
}
