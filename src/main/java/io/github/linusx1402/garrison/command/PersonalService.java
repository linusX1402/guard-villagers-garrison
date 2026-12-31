package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.network.PersonalAction;
import io.github.linusx1402.garrison.settlement.Memberships;
import io.github.linusx1402.garrison.settlement.RosterLookup;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * The server side of the Personal Guards screen (M4-S4). A guard is named by UUID and resolved against the sender's own
 * roster only; a UUID that is not on it is refused {@code unknown_guard} before any entity is looked up, so no one can
 * probe another player's guards. Then {@link RosterLookup} finds the loaded guard (never loading a chunk), and the
 * existing services do the work and check authority again: {@link GuardOrders}, {@link CampService}, {@link Moving}.
 * Only personal guards take the screen's orders; owned settlement guards only move out. A refusal changes nothing.
 */
public final class PersonalService {
    private static final String P = "message.guardvillagersgarrison.personal.";

    private PersonalService() {}

    /** The outcome: the usual {@link GuardOrders.Result}, and the success text when there is one besides "done". */
    public record Done(GuardOrders.Result result, @Nullable Component message, List<io.github.linusx1402.garrison.rules.RideCheck.Blocker> blockers) {
        public Done {
            blockers = List.copyOf(blockers);
        }

        public Done(GuardOrders.Result result, @Nullable Component message) {
            this(result, message, result.blockers());
        }

        static Done of(GuardOrders.Result result) {
            return new Done(result, null);
        }

        static Done ok(String key, Object... args) {
            return new Done(GuardOrders.Result.OK, Component.translatable(P + key, args));
        }

        public boolean success() {
            return result.success();
        }
    }

    private record Found(@Nullable RosterEntry entry, @Nullable Guard guard, @Nullable GuardOrders.Result refusal) {
        static Found refused(GuardOrders.Result r) {
            return new Found(null, null, r);
        }
    }

    private static GuardOrders.Result refuse(String key, Object... args) {
        return new GuardOrders.Result(Component.translatable(P + key, args));
    }

    /** The sender's own roster entry for {@code id}, then its loaded guard. */
    private static Found find(ServerPlayer player, UUID id) {
        GarrisonData data = GarrisonData.get(player.level().getServer());
        Optional<RosterEntry> entry = data.rosterEntry(id).filter(e -> e.owner().filter(player.getUUID()::equals).isPresent());
        if (entry.isEmpty()) {
            return Found.refused(new GuardOrders.Result(Component.translatable("message.guardvillagersgarrison.net.unknown_guard")));
        }
        Optional<Guard> guard = RosterLookup.loaded(player.level().getServer(), entry.get());
        if (guard.isEmpty() || !GuardOrders.loaded(guard.get())) return Found.refused(refuse("not_loaded"));
        return new Found(entry.get(), guard.get(), null);
    }

    /** {@link #find}, and the guard must be a personal guard: the screen's orders never touch settlement guards. */
    private static Found findPersonal(ServerPlayer player, UUID id) {
        Found found = find(player, id);
        if (found.refusal() != null) return found;
        if (Authority.kindOf(found.guard()) != GuardKind.PERSONAL) return Found.refused(refuse("settlement_guard"));
        return found;
    }

    /** True when the two levels differ (the follow order only works inside one level). */
    public static boolean otherLevel(Level playerLevel, Level guardLevel) {
        return playerLevel != guardLevel;
    }

    public static Done follow(ServerPlayer player, UUID id) {
        Found f = findPersonal(player, id);
        if (f.refusal() != null) return Done.of(f.refusal());
        if (otherLevel(player.level(), f.guard().level())) return Done.of(refuse("other_dimension"));
        return Done.of(GuardOrders.follow(player, f.guard()));
    }

    public static Done unfollow(ServerPlayer player, UUID id) {
        Found f = findPersonal(player, id);
        return f.refusal() != null ? Done.of(f.refusal()) : Done.of(GuardOrders.stopFollowing(player, f.guard()));
    }

    public static Done stay(ServerPlayer player, UUID id) {
        Found f = findPersonal(player, id);
        return f.refusal() != null ? Done.of(f.refusal()) : Done.of(GuardOrders.stay(player, f.guard()));
    }

    public static Done guardCamp(ServerPlayer player, UUID id, Optional<UUID> post) {
        Found f = findPersonal(player, id);
        return f.refusal() != null ? Done.of(f.refusal()) : Done.of(CampService.assign(player, f.guard(), post));
    }

    /** Off the camp and back to its home; the guard stays the sender's. */
    public static Done unassign(ServerPlayer player, UUID id) {
        Found f = find(player, id);
        if (f.refusal() != null) {
            // Not loaded: the roster entry changes now and the guard follows when it loads (own guards only, as in find).
            boolean own = GarrisonData.get(player.level().getServer()).rosterEntry(id)
                    .filter(e -> e.owner().filter(player.getUUID()::equals).isPresent()).isPresent();
            return own ? Done.of(OfflineUnassign.apply(player, id)) : Done.of(f.refusal());
        }
        return Done.of(GuardOrders.unassign(player, f.guard()));
    }

    public static Done rename(ServerPlayer player, UUID id, String name) {
        Found f = findPersonal(player, id);
        return f.refusal() != null ? Done.of(f.refusal()) : Done.of(GuardOrders.rename(player, f.guard(), name));
    }

    /** Dismiss to stray: {@link GuardOrders#release} (the owner of a personal guard needs no rank). */
    public static Done dismiss(ServerPlayer player, UUID id) {
        Found f = findPersonal(player, id);
        if (f.refusal() != null) return Done.of(f.refusal());
        Optional<Guard> partner = io.github.linusx1402.garrison.ai.Seats.pairOf(f.guard());
        GuardOrders.Result result = GuardOrders.release(player, f.guard());
        if (!result.success()) return Done.of(result);
        return partner.isPresent() ? Done.ok("dismissed_pair", f.guard().getName(), partner.get().getName()) : Done.ok("dismissed", f.guard().getName());
    }

    /**
     * Moves a personal guard into {@code settlement}, whose board at {@code board} the caller has already proven the sender
     * stands at (board reach, same level, a bound board). {@link Moving#moveIn} checks the owner, the caps and the guard's
     * nearness to the board again.
     */
    public static Done moveIn(ServerPlayer player, UUID id, ServerLevel level, BlockPos board, Settlement settlement) {
        Found f = findPersonal(player, id);
        if (f.refusal() != null) return Done.of(f.refusal());
        GuardOrders.Result result = Moving.moveIn(player, f.guard(), level, board, settlement);
        return result.success() ? new Done(result, Component.translatable("message.guardvillagersgarrison.net.moved_in")) : Done.of(result);
    }

    /**
     * Moves an owned settlement guard out, from anywhere: the same checks as at the board ({@link Moving#moveOut}: owner,
     * member of that settlement, a free personal slot), without the board reach.
     */
    public static Done moveOut(ServerPlayer player, UUID id) {
        Found f = find(player, id);
        if (f.refusal() != null) return Done.of(f.refusal());
        GarrisonData data = GarrisonData.get(player.level().getServer());
        Optional<Settlement> settlement = Memberships.settlementOf(data, f.guard().getData(io.github.linusx1402.garrison.registry.ModAttachments.GUARD_DUTY));
        if (settlement.isEmpty() || !(f.guard().level() instanceof ServerLevel level)) {
            return Done.of(GuardOrders.Result.refuse("move_not_member"));
        }
        GuardOrders.Result result = Moving.moveOut(player, f.guard(), level, settlement.get());
        return result.success() ? new Done(result, Component.translatable("message.guardvillagersgarrison.net.moved_out")) : Done.of(result);
    }

    /** Result of {@link #recallAll}: how many follow now and how many could not. */
    public record Recall(int following, int failed) {}

    /**
     * Every loaded personal guard of the sender in the sender's level follows the sender, at any distance. Unloaded guards,
     * guards in other levels and guards that refuse are counted as failed.
     */
    public static Recall recall(ServerPlayer player) {
        GarrisonData data = GarrisonData.get(player.level().getServer());
        List<RosterEntry> mine = data.personalGuards(player.getUUID());
        int ok = 0;
        for (RosterEntry e : List.copyOf(mine)) {
            Optional<Guard> guard = RosterLookup.loaded(player.level().getServer(), e);
            if (guard.isEmpty() || otherLevel(player.level(), guard.get().level())) continue;
            if (Authority.kindOf(guard.get()) == GuardKind.PERSONAL && GuardOrders.follow(player, guard.get()).success()) ok++;
        }
        return new Recall(ok, mine.size() - ok);
    }

    public static Done recallAll(ServerPlayer player) {
        if (GarrisonData.get(player.level().getServer()).personalGuards(player.getUUID()).isEmpty()) return Done.of(refuse("no_guards"));
        Recall r = recall(player);
        Component text = Component.translatable(P + "recall_all", r.following(), r.failed());
        return r.following() > 0 ? new Done(GuardOrders.Result.OK, text) : Done.of(new GuardOrders.Result(text));
    }

    /**
     * P5: every loaded personal guard that follows the sender (or holds for them, see {@code FollowState}) stops, at any
     * distance and in any level. Guards that follow nobody or someone else are not counted; a guard that refuses counts as failed.
     */
    public static Done stopFollowingAll(ServerPlayer player) {
        GarrisonData data = GarrisonData.get(player.level().getServer());
        List<RosterEntry> mine = data.personalGuards(player.getUUID());
        if (mine.isEmpty()) return Done.of(refuse("no_guards"));
        int ok = 0;
        int failed = 0;
        for (RosterEntry e : List.copyOf(mine)) {
            Optional<Guard> guard = RosterLookup.loaded(player.level().getServer(), e);
            if (guard.isEmpty() || Authority.kindOf(guard.get()) != GuardKind.PERSONAL) continue;
            if (!io.github.linusx1402.garrison.ai.FollowStates.of(guard.get(), player).unfollowOffered()) continue;
            if (GuardOrders.stopFollowing(player, guard.get()).success()) ok++;
            else failed++;
        }
        if (ok + failed == 0) return Done.of(refuse("none_following"));
        Component text = Component.translatable(P + "unfollow_all", ok, failed);
        return ok > 0 ? new Done(GuardOrders.Result.OK, text) : Done.of(new GuardOrders.Result(text));
    }

    /** FollowAll action: follow = {@link #recallAll}, else {@link #stopFollowingAll}. */
    public static Done followAll(ServerPlayer player, boolean follow) {
        return follow ? recallAll(player) : stopFollowingAll(player);
    }

    // ---- P6: one order for several guards ---------------------------------------------------------------------------

    /** Orders that need no board. */
    public static Done multi(ServerPlayer player, List<UUID> guards, PersonalAction.MultiOrder order) {
        return multi(player, guards, order, null, null, null);
    }

    /** MOVE_IN: the caller resolved the board once; every guard is checked on its own against it. */
    public static Done multiMoveIn(ServerPlayer player, List<UUID> guards, ServerLevel level, BlockPos board, Settlement settlement) {
        return multi(player, guards, PersonalAction.MultiOrder.MOVE_IN, level, board, settlement);
    }

    /**
     * Runs the single-guard service for each distinct id. Each one checks ownership and authority itself, so a foreign or
     * unknown id is just counted as failed. OK when at least one succeeded, with the text "n of m guards: order".
     */
    private static Done multi(ServerPlayer player, List<UUID> guards, PersonalAction.MultiOrder order,
                              @Nullable ServerLevel level, @Nullable BlockPos board, @Nullable Settlement settlement) {
        List<UUID> ids = guards.stream().distinct().toList();
        if (ids.isEmpty()) return Done.of(refuse("no_guards"));
        int ok = 0;
        List<io.github.linusx1402.garrison.rules.RideCheck.Blocker> blockers = List.of();
        for (UUID id : ids) {
            Done d = switch (order) {
                case FOLLOW -> follow(player, id);
                case UNFOLLOW -> {
                    Found f = findPersonal(player, id);
                    yield f.refusal() != null ? Done.of(f.refusal())
                            : !io.github.linusx1402.garrison.ai.FollowStates.of(f.guard(), player).unfollowOffered() ? Done.of(refuse("none_following"))
                            : Done.of(GuardOrders.stopFollowing(player, f.guard()));
                }
                case STAY -> stay(player, id);
                case SET_HOME -> setHome(player, id);
                case MOVE_IN -> level == null || board == null || settlement == null ? Done.of(refuse("no_guards"))
                        : moveIn(player, id, level, board, settlement);
                case MOVE_OUT -> moveOut(player, id);
                case GUARD_CAMP -> guardCamp(player, id, Optional.empty());
                case DISMISS -> dismiss(player, id);
                case ROAM_SETTLEMENT -> roamSettlement(player, id);
            };
            if (d.success()) ok++;
            else if (!useful(blockers) && useful(d.result().blockers())) blockers = d.result().blockers(); // the first refused guard with blockers to show wins
        }
        Component text = Component.translatable(P + "multi_result", ok, ids.size(), Component.translatable(P + "multi_order." + order.name().toLowerCase(java.util.Locale.ROOT)));
        if (ok > 0) return new Done(GuardOrders.Result.OK, text, blockers);
        return new Done(new GuardOrders.Result(text, blockers), null, blockers);
    }

    private static boolean useful(List<io.github.linusx1402.garrison.rules.RideCheck.Blocker> blockers) {
        return blockers.stream().anyMatch(b -> b.reason() != io.github.linusx1402.garrison.rules.Rideable.Reason.UNLOADED);
    }

    public static Done setHome(ServerPlayer player, UUID id) {
        Found f = findPersonal(player, id);
        return f.refusal() != null ? Done.of(f.refusal()) : Done.of(GuardOrders.setHome(player, f.guard()));
    }

    public static Done roamSettlement(ServerPlayer player, UUID id) {
        Found f = findPersonal(player, id);
        return f.refusal() != null ? Done.of(f.refusal()) : Done.of(GuardOrders.roamSettlement(player, f.guard()));
    }
}
