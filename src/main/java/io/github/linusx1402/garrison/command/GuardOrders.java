package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.ai.GuardDuties;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.settlement.Memberships;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Coverage;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.CommandKind;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Every change to what a guard has been told to do goes through here. Each method checks {@link Authority}
 * itself; callers (payloads, mixins, items) never mutate guard duty directly.
 */
public final class GuardOrders {
    private GuardOrders() {}

    /** Success, or a translatable reason for the refusal. */
    public record Result(@Nullable Component refusal) {
        public static final Result OK = new Result(null);

        public static Result refuse(String key) {
            return new Result(Component.translatable("message.guardvillagersgarrison.order." + key));
        }

        public boolean success() {
            return refusal == null;
        }
    }

    public static Result follow(ServerPlayer player, Guard guard) {
        Result check = check(player, guard, CommandKind.SIMPLE);
        if (!check.success()) return check;
        guard.setFollowing(true);
        guard.setPatrolling(false);
        DutyState.of(guard).orderGiven();
        update(guard, d -> d.withLeader(Optional.of(player.getUUID())));
        return Result.OK;
    }

    public static Result stopFollowing(ServerPlayer player, Guard guard) {
        Result check = check(player, guard, CommandKind.SIMPLE);
        if (!check.success()) return check;
        DutyState.of(guard).orderGiven();
        endFollowing(guard);
        update(guard, d -> d.withLeader(Optional.empty()));
        return Result.OK;
    }

    public static Result stay(ServerPlayer player, Guard guard) {
        return stay(player, guard, guard.blockPosition());
    }

    public static Result stay(ServerPlayer player, Guard guard, BlockPos spot) {
        return placeAt(player, guard, spot, GuardRole.STAY);
    }

    public static Result setHome(ServerPlayer player, Guard guard) {
        return setHome(player, guard, guard.blockPosition());
    }

    public static Result setHome(ServerPlayer player, Guard guard, BlockPos spot) {
        return placeAt(player, guard, spot, GuardRole.HOME);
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
        Result check = check(player, guard, CommandKind.FULL);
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
        // A member serves its own settlement only; a non-member joins the territory's settlement (interim until M3b-S3,
        // which adds explicit move in/out and caps). Checked last, so every other refusal keeps its own message.
        GuardDuty before = guard.getData(ModAttachments.GUARD_DUTY);
        Optional<Settlement> member = Memberships.settlementOf(data, before);
        if (member.isPresent() && !member.get().id().equals(territory.settlementId())) return Result.refuse("other_settlement");
        boolean joins = member.isEmpty();
        long now = Rosters.now(player.level().getServer());
        DutyState.of(guard).orderGiven();
        Optional<UUID> claimant = claimant(player, guard);
        endFollowing(guard);
        update(guard, d -> {
            GuardDuty next = d.withRole(role).withTerritoryId(Optional.of(territoryId)).withPostId(postId)
                    .withRouteId(routeId).withLeader(Optional.empty());
            if (joins) next = Memberships.joined(next, territory.settlementId(), now);
            return claimant.isPresent() ? next.withCommander(claimant) : next;
        });
        return Result.OK;
    }

    public static Result rename(ServerPlayer player, Guard guard, String text) {
        Result check = check(player, guard, CommandKind.FULL);
        if (!check.success()) return check;
        String name = text == null ? "" : text.strip();
        if (name.length() > Limits.NAME_LENGTH || name.chars().anyMatch(Character::isISOControl)) {
            return Result.refuse("bad_name");
        }
        // Literal on purpose: the text is never parsed as JSON, a selector or a translation key.
        guard.setCustomName(name.isEmpty() ? null : Component.literal(name));
        io.github.linusx1402.garrison.ai.Rosters.update(guard); // the roster shows the name of unloaded guards
        endPatrolling(guard);
        return Result.OK;
    }

    public static Result release(ServerPlayer player, Guard guard) {
        Result check = check(player, guard, CommandKind.FULL);
        if (!check.success()) return check;
        clearAll(guard);
        return Result.OK;
    }

    /** Operator command path: no player authority, the caller has checked the command permission level. */
    public static boolean adminRelease(Guard guard) {
        if (!loaded(guard)) return false;
        clearAll(guard);
        return true;
    }

    /**
     * Records who leads a guard whose following the base mod is about to toggle (bell, follow button).
     * The base mod performs the toggle itself, so only the duty is touched here.
     */
    static void recordBaseToggle(Guard guard, ServerPlayer player, boolean willFollow) {
        if (willFollow) guard.setPatrolling(false);
        update(guard, d -> d.withLeader(willFollow ? Optional.of(player.getUUID()) : Optional.empty()));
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

    private static Result placeAt(ServerPlayer player, Guard guard, BlockPos spot, GuardRole role) {
        Result check = check(player, guard, CommandKind.SIMPLE);
        if (!check.success()) return check;
        Optional<UUID> claimant = claimant(player, guard);
        GlobalPos home = GlobalPos.of(guard.level().dimension(), spot.immutable());
        DutyState.of(guard).orderGiven();
        endFollowing(guard);
        update(guard, d -> {
            GuardDuty next = d.withRole(role).withHome(Optional.of(home)).withLeader(Optional.empty())
                    .withTerritoryId(Optional.empty()).withPostId(Optional.empty()).withRouteId(Optional.empty());
            return claimant.isPresent() ? next.withCommander(claimant) : next;
        });
        return Result.OK;
    }

    /** A ranked player claims a guard nobody commands; follow never calls this. */
    private static Optional<UUID> claimant(ServerPlayer player, Guard guard) {
        if (guard.getData(ModAttachments.GUARD_DUTY).commander().isPresent()) return Optional.empty();
        MinecraftServer server = player.level().getServer();
        if (!Authority.hasRank(server, player.getUUID())) return Optional.empty();
        // A led, unclaimed guard: the online leader holds the claim if they have the rank, else the acting player.
        // Otherwise the order would end the follow and leave the guard unclaimed for anyone to take.
        UUID owner = Authority.effectiveCommander(guard).filter(leader -> Authority.hasRank(server, leader))
                .orElse(player.getUUID());
        return Optional.of(owner);
    }

    private static Result check(ServerPlayer player, Guard guard, CommandKind kind) {
        if (!loaded(guard)) return Result.refuse("unavailable");
        if (!Authority.mayCommand(player, guard, kind)) return Result.refuse("denied");
        return Result.OK;
    }

    private static void endFollowing(Guard guard) {
        guard.setFollowing(false);
        endPatrolling(guard);
    }

    private static void endPatrolling(Guard guard) {
        guard.setPatrolling(false);
    }

    /**
     * Clears owner, leader, role, territory and home; the membership stays. An owned member becomes a village guard of its
     * settlement, a personal guard a stray. Interim until M3b-S2, which sends released guards to their origin village.
     */
    private static void clearAll(Guard guard) {
        endFollowing(guard);
        GuardDuties.set(guard, GuardDuty.UNASSIGNED.withMembership(guard.getData(ModAttachments.GUARD_DUTY).membership()));
    }

    private static void update(Guard guard, java.util.function.UnaryOperator<GuardDuty> change) {
        GuardDuties.set(guard, change.apply(guard.getData(ModAttachments.GUARD_DUTY)));
    }
}
