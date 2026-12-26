package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.model.Area;
import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.rules.LevelRideGrid;
import io.github.linusx1402.garrison.rules.MountKind;
import io.github.linusx1402.garrison.rules.RideCheck;
import io.github.linusx1402.garrison.rules.Rideable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

/**
 * The mounted duty check (spec section 6): can a horse do this patrol route, area or post? Camps are checked through
 * {@link io.github.linusx1402.garrison.model.Camp#view}. Server side, loaded chunks only: nothing is ever loaded or
 * generated, an unloaded chunk gives an {@code UNLOADED} blocker. HOME and STAY are never checked.
 *
 * <p>Results without an unloaded chunk are cached for {@link GarrisonConfig#MOUNTED_CHECK_CACHE_TICKS} ticks, see
 * {@link RideCheckCache}. Results with one are never cached, since the chunk may load a tick later.
 */
public final class MountedDutyCheck {
    private static final RideCheckCache<Result> CACHE = new RideCheckCache<>();
    /** At most this many columns are sampled per check, over all areas together. */
    static final int MAX_SAMPLED_COLUMNS = 4096;

    /** A route check stops after this many failed legs: failed searches use up their whole budget. */
    private static final int MAX_FAILED_LEGS = 4;

    private MountedDutyCheck() {}

    /** @param blockers empty when the duty is rideable; capped at {@link RideCheck#MAX_BLOCKERS} */
    public record Result(List<RideCheck.Blocker> blockers) {
        public static final Result OK = new Result(List.of());

        public Result {
            blockers = List.copyOf(blockers);
        }

        public boolean ok() {
            return blockers.isEmpty();
        }

        /** A chunk of the shape is not loaded: the duty could not be judged. */
        public boolean unloaded() {
            return blockers.stream().anyMatch(b -> b.reason() == Rideable.Reason.UNLOADED);
        }

        /** The blocker the refusal message names; the unloaded one first. */
        public Optional<RideCheck.Blocker> first() {
            return blockers.stream().filter(b -> b.reason() == Rideable.Reason.UNLOADED).findFirst()
                    .or(() -> blockers.stream().findFirst());
        }
    }

    /** Whether a role is judged at all. */
    public static boolean checked(GuardRole role) {
        return switch (role) {
            case AREA, POST, PATROL, CAMP, CAMP_POST, CAMP_ROUTE -> true;
            default -> false;
        };
    }

    /**
     * Checks one duty.
     *
     * @param owner the territory id, or the owner of the camp (the cache key)
     * @param zone the territory, or the camp's {@code view}
     * @param role the duty; AREA and CAMP check the areas, POST and CAMP_POST the post, PATROL and CAMP_ROUTE the walked route
     * @param guardPos where the guard stands now (for the post's approach), or null
     * @param kind what the guard rides: its headroom and its probe
     */
    public static Result check(ServerLevel level, UUID owner, Territory zone, GuardRole role, Optional<UUID> postId,
                               Optional<UUID> routeId, @Nullable BlockPos guardPos, MountKind kind) {
        long now = level.getGameTime();
        String dim = level.dimension().toString();
        double factor = GarrisonConfig.MOUNTED_DETOUR_FACTOR.get();
        int slack = GarrisonConfig.MOUNTED_DETOUR_SLACK.get();
        switch (role) {
            case PATROL, CAMP_ROUTE -> {
                Optional<PatrolRoute> route = zone.walkedRoute(routeId);
                if (route.isEmpty()) return Result.OK;
                PatrolRoute r = route.get();
                return cached(level, new RideCheckCache.Key(dim, owner, r.id(), Objects.hash(r.points(), r.join()), kind), now,
                        () -> checkRoute(level, r, factor, slack, kind));
            }
            case AREA, CAMP -> {
                if (zone.areas().isEmpty()) return Result.OK;
                // One area alone (a request for it, or a camp) has its own key: its id.
                UUID keyId = zone.areas().size() == 1 ? zone.areas().get(0).id() : zone.id();
                return cached(level, new RideCheckCache.Key(dim, owner, keyId, areasHash(zone.areas()), kind), now,
                        () -> checkAreas(level, zone.areas(), kind.headroom()));
            }
            case POST, CAMP_POST -> {
                Optional<Post> post = postId.flatMap(id -> zone.posts().stream().filter(p -> p.id().equals(id)).findFirst());
                if (post.isEmpty()) return Result.OK;
                Post p = post.get();
                BlockPos from = guardPos == null ? null : guardPos.immutable();
                return cached(level, new RideCheckCache.Key(dim, owner, p.id(), Objects.hash(p.pos(), from), kind), now,
                        () -> checkPost(level, p.pos(), from, factor, slack, kind));
            }
            default -> {
                return Result.OK;
            }
        }
    }

    /**
     * For the request without a guard: {@code horse} is the result for a horse; true when a horse passes and only a camel
     * does not (an unloaded camel result says nothing).
     */
    public static boolean horsesOnly(ServerLevel level, UUID owner, Territory zone, GuardRole role, Optional<UUID> postId,
                                     Optional<UUID> routeId, Result horse) {
        if (!horse.ok()) return false;
        Result camel = check(level, owner, zone, role, postId, routeId, null, MountKind.CAMEL);
        return !camel.ok() && !camel.unloaded();
    }

    private static Result cached(ServerLevel level, RideCheckCache.Key key, long now, Supplier<Result> compute) {
        Optional<Result> hit = CACHE.get(key, now);
        if (hit.isPresent()) return hit.get();
        Result result = compute.get();
        if (!result.unloaded()) CACHE.put(key, result, now, GarrisonConfig.MOUNTED_CHECK_CACHE_TICKS.get());
        return result;
    }

    /** Every leg of one round, closing leg included; the blockers of the first failing legs are collected. */
    static Result checkRoute(ServerLevel level, PatrolRoute route, double factor, double slack, MountKind kind) {
        List<BlockPos> points = route.points();
        // Cheap failure before any path search: a point in an unloaded chunk is the answer (never cached).
        for (BlockPos point : points) {
            if (!LevelRideGrid.isReady(level, point)) {
                return new Result(List.of(new RideCheck.Blocker(point.immutable(), Rideable.Reason.UNLOADED)));
            }
        }
        int[] steps = route.cycle();
        Map<BlockPos, Rideable.Reason> found = new LinkedHashMap<>();
        Set<Long> done = new HashSet<>();
        int failedLegs = 0;
        for (int i = 0; i < steps.length && failedLegs < MAX_FAILED_LEGS; i++) {
            int a = steps[i];
            int b = steps[(i + 1) % steps.length];
            if (a == b || !done.add(((long) a << 32) | b)) continue;
            BlockPos from = points.get(a);
            BlockPos to = points.get(b);
            if (from.equals(to)) continue;
            RideLegCheck.LegResult leg = RideLegCheck.check(level, from, to, factor, slack, kind);
            if (!leg.rideable()) {
                failedLegs++;
                for (RideCheck.Blocker blocker : leg.blockers()) found.putIfAbsent(blocker.pos(), blocker.reason());
            }
        }
        return of(found);
    }

    /** The post spot itself, then the way there from the guard when it is near enough and loaded. */
    static Result checkPost(ServerLevel level, BlockPos post, @Nullable BlockPos guard, double factor, double slack, MountKind kind) {
        var failure = Rideable.checkDetailed(new LevelRideGrid(level), post.getX(), post.getY(), post.getZ(), kind.headroom());
        if (failure.isPresent()) {
            var f = failure.get();
            return new Result(List.of(new RideCheck.Blocker(new BlockPos(f.x(), f.y(), f.z()), f.reason())));
        }
        if (guard == null) return Result.OK;
        double limit = Math.min(GarrisonConfig.MOUNTED_CHECK_MAX_DISTANCE.get(), RideProbe.MAX_LEG - 16);
        if (guard.distSqr(post) > limit * limit || !LevelRideGrid.isReady(level, guard) || !LevelRideGrid.isReady(level, post)) return Result.OK;
        RideLegCheck.LegResult leg = RideLegCheck.check(level, guard, post, factor, slack, kind);
        return leg.rideable() ? Result.OK : new Result(leg.blockers());
    }

    /**
     * The share of the areas' standable columns the mount can stand on, and one 2 x 2 patch of them, see
     * {@link RideCheck#areaRideable}. A column is standable when any standing spot in it is, and rideable when any standing
     * spot in it is; failures are reported only for columns that end up not rideable. At most {@link #MAX_SAMPLED_COLUMNS}
     * columns are looked at over all areas together, on one common grid ({@link #sampleStep}).
     */
    static Result checkAreas(ServerLevel level, List<AreaEntry> areas, int headroom) {
        // Unloaded part: not judged, and named by its first chunk.
        for (AreaEntry entry : areas) {
            int[] b = entry.area().bounds();
            for (int cx = b[0] >> 4; cx <= b[3] >> 4; cx++) {
                for (int cz = b[2] >> 4; cz <= b[5] >> 4; cz++) {
                    BlockPos probe = new BlockPos(cx << 4, b[1], cz << 4);
                    if (!LevelRideGrid.isReady(level, probe)) {
                        return new Result(List.of(new RideCheck.Blocker(probe, Rideable.Reason.UNLOADED)));
                    }
                }
            }
        }
        long total = 0;
        for (AreaEntry entry : areas) {
            int[] b = entry.area().bounds();
            total += (long) (b[3] - b[0] + 1) * (b[5] - b[2] + 1);
        }
        int step = sampleStep(total);
        LevelRideGrid grid = new LevelRideGrid(level);
        Set<Long> standable = new HashSet<>();
        Set<Long> rideable = new HashSet<>();
        Map<Long, Map<BlockPos, Rideable.Reason>> failed = new LinkedHashMap<>();
        for (AreaEntry entry : areas) {
            Area area = entry.area();
            int[] b = area.bounds();
            int x0 = firstSample(b[0], b[3], step);
            int z0 = firstSample(b[2], b[5], step);
            for (int x = x0; x <= b[3]; x += step) {
                for (int z = z0; z <= b[5]; z += step) {
                    long column = RideCheck.pack(Math.floorDiv(x, step), Math.floorDiv(z, step));
                    if (rideable.contains(column)) continue;
                    Map<BlockPos, Rideable.Reason> here = new LinkedHashMap<>();
                    boolean any = false;
                    boolean ok = false;
                    for (int y = b[1]; y <= b[4] && !ok; y++) {
                        if (!area.contains(x, y, z) || !isStandable(grid, x, y, z)) continue;
                        any = true;
                        var failure = Rideable.checkDetailed(grid, x, y, z, headroom);
                        if (failure.isEmpty()) ok = true;
                        else here.putIfAbsent(new BlockPos(failure.get().x(), failure.get().y(), failure.get().z()), failure.get().reason());
                    }
                    if (!any) continue;
                    standable.add(column);
                    if (ok) {
                        rideable.add(column);
                        failed.remove(column);
                    } else {
                        failed.put(column, here);
                    }
                }
            }
        }
        if (standable.isEmpty()) return Result.OK; // nothing to stand on: not a riding problem
        if (RideCheck.areaRideable(rideable, standable.size(), GarrisonConfig.MOUNTED_AREA_MIN_SHARE.get())) return Result.OK;
        Map<BlockPos, Rideable.Reason> failures = new LinkedHashMap<>();
        for (var column : failed.values()) {
            for (var e : column.entrySet()) {
                if (failures.size() >= RideCheck.MAX_BLOCKERS) break;
                failures.putIfAbsent(e.getKey(), e.getValue());
            }
        }
        if (failures.isEmpty()) {
            int[] b = areas.get(0).area().bounds();
            failures.put(new BlockPos(b[0], b[1], b[2]), Rideable.Reason.UNREACHABLE);
        }
        return of(failures);
    }

    /** One step for the whole check: the smallest that brings {@code totalColumns} down to {@link #MAX_SAMPLED_COLUMNS} sampled ones. */
    static int sampleStep(long totalColumns) {
        int step = 1;
        while (totalColumns > (long) MAX_SAMPLED_COLUMNS * step * step) step++;
        return step;
    }

    /** The first sampled coordinate in {@code lo..hi} on the grid of multiples of {@code step}; the area's own edge when it holds none. */
    static int firstSample(int lo, int hi, int step) {
        int first = Math.floorDiv(lo + step - 1, step) * step;
        return first <= hi ? first : lo;
    }

    /** Hash of ids and geometry only: a rename must not change the cache key. */
    static int areasHash(List<AreaEntry> areas) {
        int h = 1;
        for (AreaEntry e : areas) h = 31 * h + Objects.hash(e.id(), e.area());
        return h;
    }

    private static boolean isStandable(Rideable.Grid g, int x, int y, int z) {
        return g.kind(x, y - 1, z) == Rideable.Kind.FLOOR && g.kind(x, y, z) == Rideable.Kind.AIR
                && g.kind(x, y + 1, z) == Rideable.Kind.AIR;
    }

    private static Result of(Map<BlockPos, Rideable.Reason> found) {
        List<RideCheck.Blocker> out = new ArrayList<>(Math.min(found.size(), RideCheck.MAX_BLOCKERS));
        for (var e : found.entrySet()) {
            if (out.size() >= RideCheck.MAX_BLOCKERS) break;
            out.add(new RideCheck.Blocker(e.getKey(), e.getValue()));
        }
        return new Result(out);
    }

    /** Forgets every cached result: when the server stops (the next world has its own game time), and in tests. */
    public static void clearCache() {
        CACHE.clear();
    }
}
