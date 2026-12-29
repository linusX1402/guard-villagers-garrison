package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.land.ClaimWalk;
import io.github.linusx1402.garrison.land.SettlementLand;
import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.Camp;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.settlement.Memberships;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.util.RandomSource;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

/**
 * Where a guard belongs while on duty. {@code role} is the role actually performed, after falling back from
 * roles whose territory lacks what they need. {@code anchor} is the spot or home centre; null for AREA and PATROL.
 * {@code route} is the route a PATROL guard walks; null otherwise. {@code claim} is the claimed chunks of the settlement
 * for a HOME guard with an automatic home (see {@link #isAutomaticHome}); null for a circle around the anchor.
 */
public record DutyZone(GuardRole role, ResourceKey<Level> dimension, @Nullable BlockPos anchor, @Nullable Territory territory,
                       @Nullable PatrolRoute route, @Nullable Set<ChunkPos> claim) {
    private static final int PATROL_POINT_RADIUS = 8;
    /** Covers the neighbouring blocks, so a guard nudged off an occupied spot still counts as being there. */
    private static final double SPOT_TOLERANCE = 1.5;
    /** Spots marked in the ground or on a slab resolve to a slightly different standing height. */
    static final int HEIGHT_TOLERANCE = 2;

    public DutyZone(GuardRole role, ResourceKey<Level> dimension, @Nullable BlockPos anchor, @Nullable Territory territory,
                    @Nullable PatrolRoute route) {
        this(role, dimension, anchor, territory, route, null);
    }

    static DutyZone spot(ResourceKey<Level> dimension, BlockPos pos) {
        return new DutyZone(GuardRole.STAY, dimension, pos, null, null);
    }

    /** Empty for unassigned guards and for a home that has not been determined yet. */
    public static Optional<DutyZone> of(GuardDuty duty, GarrisonData data) {
        GuardRole role = duty.role();
        if (role == GuardRole.UNASSIGNED) return Optional.empty();
        if (role.isCamp()) {
            Optional<DutyZone> camp = camp(duty, data);
            if (camp.isPresent()) return camp;
            role = GuardRole.HOME;
        } else if (role != GuardRole.HOME && role != GuardRole.STAY) {
            Territory territory = duty.territoryId().flatMap(data::territory).orElse(null);
            Settlement settlement = territory == null ? null : data.settlement(territory.settlementId()).orElse(null);
            if (settlement != null) {
                ResourceKey<Level> dimension = settlement.dimension();
                if (role == GuardRole.POST) {
                    Optional<Post> post = duty.postId().flatMap(id -> post(territory, id));
                    if (post.isPresent()) return Optional.of(new DutyZone(role, dimension, post.get().pos(), territory, null));
                }
                if (role == GuardRole.PATROL) {
                    PatrolRoute route = route(territory, duty.routeId());
                    if (route != null) return Optional.of(new DutyZone(role, dimension, null, territory, route));
                }
                if (!territory.areas().isEmpty()) {
                    return Optional.of(new DutyZone(GuardRole.AREA, dimension, null, territory, null));
                }
            }
            role = GuardRole.HOME;
        }
        GuardRole performed = role;
        Settlement member = performed == GuardRole.HOME ? Memberships.settlementOf(data, duty).orElse(null) : null;
        return duty.home().map(home -> {
            Set<ChunkPos> claim = member != null && isAutomaticHome(duty, member)
                    ? data.land(member.id()).map(SettlementLand::chunks).filter(c -> !c.isEmpty()).orElse(null) : null;
            return new DutyZone(performed, home.dimension(), home.pos(), null, null, claim);
        });
    }

    /** A home guard whose home is the centre of its settlement, as set by joining; a home chosen by a player is not. */
    public static boolean isAutomaticHome(GuardDuty duty, Settlement settlement) {
        return duty.role() == GuardRole.HOME
                && duty.home().filter(h -> h.equals(GlobalPos.of(settlement.dimension(), settlement.center()))).isPresent();
    }

    /** A random block column in a random loaded claimed chunk, at the anchor's height; empty without a claim or when no draw hit a loaded chunk. Never loads. */
    public Optional<BlockPos> randomClaimColumn(RandomSource random, Predicate<ChunkPos> loaded) {
        if (claim == null || anchor == null) return Optional.empty();
        return ClaimWalk.pickChunk(claim, random, loaded).map(c -> ClaimWalk.randomColumn(c, random, anchor.getY()));
    }

    /** The block of the claimed chunk nearest to {@code from}, at the anchor's height; empty without a claim. */
    public Optional<BlockPos> nearestClaimColumn(BlockPos from) {
        if (claim == null || anchor == null) return Optional.empty();
        return ClaimWalk.nearestChunk(from, claim).map(c -> ClaimWalk.clampInto(new BlockPos(from.getX(), anchor.getY(), from.getZ()), c));
    }

    /**
     * The zone of a camp guard, from its stored owner's camp: the camp's area (performed as AREA), its post (performed as
     * POST) or its route (performed as PATROL), in the camp's dimension, over the camp's in-memory territory view. Saved data only, so the zone stays while
     * the owner is offline. Empty when the guard has no owner or the camp (or, for an area guard, nothing) is gone: the
     * caller falls back to HOME at the stored home, which the camp order set to the camp centre.
     */
    private static Optional<DutyZone> camp(GuardDuty duty, GarrisonData data) {
        if (duty.owner().isEmpty()) return Optional.empty();
        Optional<Camp> camp = data.camp(duty.owner().get());
        Optional<Territory> view = data.campView(duty.owner().get());
        if (camp.isEmpty() || view.isEmpty()) return Optional.empty();
        ResourceKey<Level> dimension = camp.get().dimension();
        if (duty.role() == GuardRole.CAMP_ROUTE) {
            PatrolRoute route = route(view.get(), duty.routeId());
            if (route != null) return Optional.of(new DutyZone(GuardRole.PATROL, dimension, null, view.get(), route));
        }
        if (duty.role() == GuardRole.CAMP_POST) {
            Optional<Post> post = duty.postId().flatMap(camp.get()::post);
            if (post.isPresent()) return Optional.of(new DutyZone(GuardRole.POST, dimension, post.get().pos(), view.get(), null));
        }
        return Optional.of(new DutyZone(GuardRole.AREA, dimension, null, view.get(), null));
    }

    /** The guard's own route when it has at least two points, else the first such route; null when there is none. */
    static @Nullable PatrolRoute route(Territory territory, Optional<UUID> routeId) {
        return territory.walkedRoute(routeId).orElse(null);
    }

    static Optional<Post> post(Territory territory, UUID id) {
        return territory.posts().stream().filter(p -> p.id().equals(id)).findFirst();
    }

    public boolean contains(BlockPos pos) {
        return distance(pos) <= 0;
    }

    /** Blocks between the position and the zone; 0 inside. */
    public double distance(BlockPos pos) {
        return switch (role) {
            case HOME -> claim != null ? ClaimWalk.distanceToClaim(pos, claim)
                    : Math.max(0, horizontal(pos, anchor) - GarrisonConfig.HOME_RADIUS.get());
            case AREA -> areaDistance(pos);
            case PATROL -> {
                double best = areaDistance(pos);
                for (BlockPos point : route.points()) {
                    best = Math.min(best, Math.max(0, Math.sqrt(point.distSqr(pos)) - PATROL_POINT_RADIUS));
                }
                yield best;
            }
            default -> {
                double dy = Math.max(0, Math.abs(pos.getY() - anchor.getY()) - HEIGHT_TOLERANCE);
                double d = Math.hypot(horizontal(pos, anchor), dy);
                yield d <= SPOT_TOLERANCE ? 0 : d;
            }
        };
    }

    /** Distance that decides whether a dismissed guard is too far away to walk back. */
    public double returnDistance(BlockPos pos) {
        if (role != GuardRole.HOME) return distance(pos);
        return claim != null ? ClaimWalk.distanceToClaim(pos, claim) : horizontal(pos, anchor);
    }

    double chaseLimit() {
        return switch (role) {
            case AREA -> GarrisonConfig.CHASE_AREA.get();
            case PATROL -> GarrisonConfig.CHASE_PATROL.get();
            case HOME -> GarrisonConfig.CHASE_HOME.get();
            default -> GarrisonConfig.CHASE_POST.get();
        };
    }

    private double areaDistance(BlockPos pos) {
        double best = Double.POSITIVE_INFINITY;
        for (AreaEntry entry : territory.areas()) best = Math.min(best, distance(entry, pos));
        return best;
    }

    /** An area drawn on the ground blocks also holds whoever stands on top of them. */
    static double distance(AreaEntry entry, BlockPos pos) {
        return Math.min(entry.area().distance(pos.getX(), pos.getY(), pos.getZ()),
                entry.area().distance(pos.getX(), pos.getY() - 1, pos.getZ()));
    }

    static double horizontal(BlockPos a, BlockPos b) {
        return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ());
    }

    /** Cheap comparison; territories are immutable, so an edited one is a different object. */
    boolean sameAs(@Nullable DutyZone other) {
        return other != null && role == other.role && territory == other.territory
                && route == other.route && claim == other.claim && dimension.equals(other.dimension) && Objects.equals(anchor, other.anchor);
    }
}
