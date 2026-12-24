package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.ai.GuardDuties;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Area;
import io.github.linusx1402.garrison.model.Camp;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Names;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.registry.ModDataComponents;
import io.github.linusx1402.garrison.rules.CampHome;
import io.github.linusx1402.garrison.rules.CampRules;
import io.github.linusx1402.garrison.settlement.RosterLookup;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Unit;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Every change to a player's camp (spec Phase 4). The camp is always the sender's own, looked up by the player's UUID;
 * each method re-checks the live player, the camp, the level, the reach and the config limits itself, and a refused call
 * changes nothing. No rank is needed, and a camp may stand anywhere, in any dimension, inside or outside settlements.
 *
 * <p>Shape checks are the territory ones ({@link ShapeChecks}); the reach from the centre is the camp's own,
 * {@code campMaxRadius} horizontal blocks ({@link CampRules}). The camp stays when its owner dies, logs off or changes
 * dimension.
 */
public final class CampService {
    private static final String KEY = "message.guardvillagersgarrison.camp.";
    /** The stored default name of a camp post, numbered: "Camp post 1", "Camp post 2". Data, not a translation. */
    public static final String POST_NAME = "Camp post";

    private CampService() {}

    /** The player's camp, if any. */
    public static Optional<Camp> campOf(MinecraftServer server, UUID owner) {
        return GarrisonData.get(server).camp(owner);
    }

    /**
     * Sets up the player's camp at their feet, in their level, with a circle of {@code min(12, campMaxRadius)} around the
     * centre. Refused while the player already has a camp ({@code camp_exists}) or is not standing on the ground.
     */
    public static GuardOrders.Result setUp(ServerPlayer player) {
        if (!Authority.isActing(player) || !(player.level() instanceof ServerLevel level)) return GuardOrders.Result.refuse("denied");
        GarrisonData data = GarrisonData.get(level.getServer());
        if (data.camp(player.getUUID()).isPresent()) return refuse("camp_exists");
        if (!player.onGround()) return refuse("not_on_ground");
        BlockPos centre = player.blockPosition().immutable();
        Area area = CampRules.initialArea(centre, GarrisonConfig.CAMP_MAX_RADIUS.get());
        String problem = ShapeChecks.shapeProblem(level, area);
        if (problem != null) return territory(problem);
        data.putCamp(player.getUUID(), new Camp(UUID.randomUUID(), GlobalPos.of(level.dimension(), centre), area, List.of()));
        return GuardOrders.Result.OK;
    }

    /**
     * Deletes the player's camp. Their loaded camp guards go HOME at once; unloaded ones are sent there by the duty repair
     * when they load. Their home is where a player moved it, if that is in the camp's dimension within
     * {@code maxReturnDistance} of the centre; otherwise (also a leftover of an older camp) the camp centre ({@link CampHome}).
     */
    public static GuardOrders.Result breakCamp(ServerPlayer player) {
        if (!Authority.isActing(player)) return GuardOrders.Result.refuse("denied");
        MinecraftServer server = player.level().getServer();
        Optional<Camp> removed = GarrisonData.get(server).removeCamp(player.getUUID());
        if (removed.isEmpty()) return refuse("no_camp");
        GlobalPos centre = removed.get().centre();
        forCampGuards(server, player.getUUID(), d -> d.withRole(GuardRole.HOME).withHome(Optional.of(CampHome.pick(d.home(), centre, GarrisonConfig.MAX_RETURN_DISTANCE.get())))
                .withPostId(Optional.empty()).withTerritoryId(Optional.empty()).withRouteId(Optional.empty()));
        return GuardOrders.Result.OK;
    }

    /**
     * Replaces the camp's area. Re-validated here, never trusted from the client: world bounds and size as for territories,
     * every point within {@code campMaxRadius} of the centre, the nearest point within reach of the player.
     */
    public static GuardOrders.Result setArea(ServerPlayer player, Area area) {
        return edit(player, (level, data, camp) -> {
            String problem = ShapeChecks.shapeProblem(level, area);
            if (problem != null) return territory(problem);
            int max = GarrisonConfig.CAMP_MAX_RADIUS.get();
            if (!CampRules.areaFits(area, camp.centre().pos(), max)) return tooFar(max);
            if (ShapeChecks.farFromPlayer(player, area)) return territory("shape_far_player");
            data.putCamp(player.getUUID(), camp.withArea(area));
            return GuardOrders.Result.OK;
        });
    }

    /**
     * Adds a post: at most {@code campMaxPosts}, within {@code campMaxRadius} of the centre (not necessarily inside the
     * area), near the player, on a standable spot in a loaded chunk, not where a post already is. A blank name becomes the
     * lowest free "Camp post n".
     */
    public static GuardOrders.Result addPost(ServerPlayer player, BlockPos pos, String rawName) {
        return edit(player, (level, data, camp) -> {
            int maxPosts = GarrisonConfig.CAMP_MAX_POSTS.get();
            if (!CampRules.roomForPost(camp.posts().size(), maxPosts)) {
                return new GuardOrders.Result(Component.translatable(KEY + "limit_posts", maxPosts));
            }
            String name = rawName == null || rawName.isBlank()
                    ? Names.lowestFreeShown(POST_NAME, camp.posts().stream().map(Post::name).toList())
                    : TerritoryService.cleanName(rawName);
            if (name == null) return territory("bad_name");
            String bounds = ShapeChecks.spotBounds(level, pos);
            if (bounds != null) return territory(bounds);
            int max = GarrisonConfig.CAMP_MAX_RADIUS.get();
            if (!CampRules.postFits(pos, camp.centre().pos(), max)) return tooFar(max);
            if (camp.posts().stream().anyMatch(p -> p.pos().equals(pos))) return refuse("duplicate_spot");
            String problem = ShapeChecks.spotProblem(player, level, pos);
            if (problem != null) return territory(problem);
            List<Post> posts = new ArrayList<>(camp.posts());
            posts.add(new Post(UUID.randomUUID(), pos.immutable(), name));
            data.putCamp(player.getUUID(), camp.withPosts(posts));
            return GuardOrders.Result.OK;
        });
    }

    /** Removes a post; loaded guards on it guard the camp area instead (unloaded ones are repaired when they load). */
    public static GuardOrders.Result removePost(ServerPlayer player, UUID postId) {
        return edit(player, (level, data, camp) -> {
            List<Post> posts = new ArrayList<>(camp.posts());
            if (!posts.removeIf(p -> p.id().equals(postId))) return refuse("unknown_post");
            data.putCamp(player.getUUID(), camp.withPosts(posts));
            forCampGuards(level.getServer(), player.getUUID(), d -> d.role() == GuardRole.CAMP_POST
                    && d.postId().filter(postId::equals).isPresent() ? d.withRole(GuardRole.CAMP).withPostId(Optional.empty()) : d);
            return GuardOrders.Result.OK;
        });
    }

    /**
     * Puts a guard on its owner's camp: the area ({@code post} empty) or a post of the camp. The owner's own personal guard
     * (or one of a player who trusts the sender, with the rank, as for every order); see {@link GuardOrders#assignCamp}.
     */
    public static GuardOrders.Result assign(ServerPlayer player, Guard guard, Optional<UUID> post) {
        return GuardOrders.assignCamp(player, guard, post);
    }

    /**
     * The scroll order: like {@link #assign}, but only for the player's own guards. The player clicked their own camp, and
     * a trusted player's order would send the guard to its owner's camp instead.
     */
    public static GuardOrders.Result assignOwn(ServerPlayer player, Guard guard, Optional<UUID> post) {
        Optional<UUID> owner = guard.getData(ModAttachments.GUARD_DUTY).owner();
        if (owner.isPresent() && !owner.get().equals(player.getUUID()) && Authority.allowed(player, guard) != 0) return refuse("other_owner");
        return assign(player, guard, post);
    }

    /** Renames a post of the player's camp (M4-S3, the orders scroll's rename key); the name is cleaned as for territory posts. */
    public static GuardOrders.Result renamePost(ServerPlayer player, UUID postId, String rawName) {
        return edit(player, (level, data, camp) -> {
            List<Post> posts = new ArrayList<>(camp.posts());
            int index = -1;
            for (int i = 0; i < posts.size(); i++) if (posts.get(i).id().equals(postId)) index = i;
            if (index < 0) return refuse("unknown_post");
            String name = TerritoryService.cleanName(rawName);
            if (name == null) return territory("bad_name");
            posts.set(index, posts.get(index).withName(name));
            data.putCamp(player.getUUID(), camp.withPosts(posts));
            return GuardOrders.Result.OK;
        });
    }

    // ---- orders scroll selection (M4-S3) ------------------------------------------------------------------------

    /**
     * Selects the player's camp on their orders scroll ({@code on}; the scroll in a hand, else the first one in the
     * inventory), which deselects any territory, or deselects it. Selecting needs a camp; it may be in another dimension
     * (the scroll then draws nothing). No rank is needed.
     */
    public static GuardOrders.Result select(ServerPlayer player, boolean on) {
        if (!Authority.isActing(player)) return GuardOrders.Result.refuse("denied");
        ItemStack orders = TerritoryService.findOrders(player);
        if (orders.isEmpty()) return territory("no_scroll");
        if (!on) {
            orders.remove(ModDataComponents.ACTIVE_CAMP.get());
            return GuardOrders.Result.OK;
        }
        if (campOf(player.level().getServer(), player.getUUID()).isEmpty()) return refuse("no_camp");
        selectCamp(orders);
        return GuardOrders.Result.OK;
    }

    /** Puts the camp marker on the scroll and drops the territory: the two are never on one scroll together. */
    public static void selectCamp(ItemStack orders) {
        orders.remove(ModDataComponents.ACTIVE_TERRITORY.get());
        orders.set(ModDataComponents.ACTIVE_CAMP.get(), Unit.INSTANCE);
    }

    /**
     * Drops a stale camp marker from the scroll in the player's hand and from the first one in the inventory: the player
     * has no camp, or the scroll also names a territory (the territory wins). True when something changed.
     */
    public static boolean clearStaleSelection(ServerPlayer player) {
        boolean noCamp = campOf(player.level().getServer(), player.getUUID()).isEmpty();
        boolean changed = clearStale(TerritoryService.heldOrders(player), noCamp);
        return clearStale(TerritoryService.findOrders(player), noCamp) || changed;
    }

    private static boolean clearStale(ItemStack orders, boolean noCamp) {
        if (orders.isEmpty() || !orders.has(ModDataComponents.ACTIVE_CAMP.get())) return false;
        if (!noCamp && !orders.has(ModDataComponents.ACTIVE_TERRITORY.get())) return false;
        orders.remove(ModDataComponents.ACTIVE_CAMP.get());
        return true;
    }

    // ---- internals ------------------------------------------------------------------------------------------

    private interface Edit {
        GuardOrders.Result apply(ServerLevel level, GarrisonData data, Camp camp);
    }

    /** The checks every edit shares: live player, the player's own camp, the player in the camp's level. */
    private static GuardOrders.Result edit(ServerPlayer player, Edit edit) {
        if (!Authority.isActing(player) || !(player.level() instanceof ServerLevel level)) return GuardOrders.Result.refuse("denied");
        GarrisonData data = GarrisonData.get(level.getServer());
        Optional<Camp> camp = data.camp(player.getUUID());
        if (camp.isEmpty()) return refuse("no_camp");
        if (!camp.get().dimension().equals(level.dimension())) return refuse("wrong_dimension");
        return edit.apply(level, data, camp.get());
    }

    /**
     * Applies {@code change} to the owner's loaded guards with a camp role, found through the saved roster wherever they
     * are (no box scan, nothing loaded).
     */
    private static void forCampGuards(MinecraftServer server, UUID owner, UnaryOperator<GuardDuty> change) {
        for (RosterEntry entry : List.copyOf(GarrisonData.get(server).ownedGuards(owner))) {
            Guard guard = RosterLookup.loaded(server, entry).orElse(null);
            if (guard == null) continue;
            GuardDuty before = guard.getData(ModAttachments.GUARD_DUTY);
            if (!before.role().isCamp() || before.owner().filter(owner::equals).isEmpty()) continue;
            GuardDuty after = change.apply(before);
            if (!after.equals(before)) GuardDuties.set(guard, after);
        }
    }

    private static GuardOrders.Result tooFar(int max) {
        return new GuardOrders.Result(Component.translatable(KEY + "too_far", max));
    }

    private static GuardOrders.Result refuse(String key) {
        return new GuardOrders.Result(Component.translatable(KEY + key));
    }

    /** The shared shape refusals keep their territory texts (they say nothing territory-specific). */
    private static GuardOrders.Result territory(@Nullable String key) {
        return new GuardOrders.Result(Component.translatable("message.guardvillagersgarrison.territory." + key));
    }
}
