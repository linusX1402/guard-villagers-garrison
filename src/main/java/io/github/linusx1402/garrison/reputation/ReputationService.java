package io.github.linusx1402.garrison.reputation;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Activity;
import io.github.linusx1402.garrison.model.LogKind;
import io.github.linusx1402.garrison.model.PlayerStanding;
import io.github.linusx1402.garrison.model.RepeatCounter;
import io.github.linusx1402.garrison.rules.ReputationMath;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.ChatFormatting;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** The one place that turns activity into reputation, service progress and the commander rank. */
public final class ReputationService {
    private ReputationService() {}

    /**
     * Fake players (machines of other mods, such as automated mob grinders) neither earn nor lose anything. The game
     * mode does not matter: a player in creative is not after progression, and blocking them only hinders testing.
     */
    public static boolean isEligible(ServerPlayer player) {
        return !player.isFakePlayer();
    }

    /**
     * Rewards one activity. The activity multiplier is global; the help multiplier belongs to {@code settlementId}
     * and is 1 when there is none. Kills add to service, a raid win marks it done.
     */
    public static void reward(ServerPlayer player, Activity activity, Optional<UUID> settlementId) {
        reward(player, activity, settlementId, base(activity));
    }

    /** As above with an explicit base amount, for rewards that vary by case (a raid by its Bad Omen level). */
    public static void reward(ServerPlayer player, Activity activity, Optional<UUID> settlementId, double base) {
        if (!isEligible(player)) return;
        long now = player.level().getGameTime();
        ReputationMath.Curve activityCurve = curve(activity);
        ReputationMath.Curve helpCurve = settlementId.isPresent()
                ? new ReputationMath.Curve(GarrisonConfig.DECAY_VILLAGE_HELP.get(), GarrisonConfig.RECOVERY_VILLAGE_HELP.get())
                : new ReputationMath.Curve(1.0, 0.0);
        double floor = GarrisonConfig.DECAY_FLOOR.get();
        double min = GarrisonConfig.REPUTATION_MIN.get();
        double max = GarrisonConfig.REPUTATION_MAX.get();

        double[] before = new double[1];
        if (activity == Activity.RAID) {
            double elsewhere = GarrisonConfig.DECAY_RAID_ELSEWHERE.get();
            update(player, s -> {
                before[0] = s.reputation();
                Map<UUID, ReputationMath.Counter> villages = new HashMap<>();
                s.raidsBySettlement().forEach((id, c) -> villages.put(id, toCounter(c)));
                ReputationMath.RaidResult<UUID> r = ReputationMath.raidReward(s.reputation(), base, toCounter(s.activity(activity)),
                        villages, settlementId.orElse(null), activityCurve, elsewhere,
                        toCounter(settlementId.map(s::help).orElse(RepeatCounter.ZERO)), helpCurve, now, floor, min, max);
                Map<UUID, RepeatCounter> raids = new HashMap<>();
                r.villages().forEach((id, c) -> raids.put(id, new RepeatCounter(c.count(), c.lastTick())));
                PlayerStanding next = s.withReputation(r.reputation())
                        .withActivity(activity, new RepeatCounter(r.global().count(), r.global().lastTick()))
                        .withRaids(raids).withRaidWon(true);
                if (settlementId.isPresent()) {
                    next = next.withHelp(settlementId.get(), new RepeatCounter(r.help().count(), r.help().lastTick()));
                }
                return next;
            });
            settlementId.ifPresent(id -> logActivity(player, id, LogKind.of(activity), standingOf(player).reputation() - before[0], now));
            return;
        }
        update(player, s -> {
            before[0] = s.reputation();
            ReputationMath.Result r = ReputationMath.reward(s.reputation(), base, toCounter(s.activity(activity)), activityCurve,
                    toCounter(settlementId.map(s::help).orElse(RepeatCounter.ZERO)), helpCurve, now, floor, min, max);
            PlayerStanding next = s.withReputation(r.reputation())
                    .withActivity(activity, new RepeatCounter(r.activity().count(), r.activity().lastTick()));
            if (settlementId.isPresent()) {
                next = next.withHelp(settlementId.get(), new RepeatCounter(r.help().count(), r.help().lastTick()));
            }
            if (activity == Activity.HOSTILE_KILL) next = next.withDefenceKills((int) Math.min(Integer.MAX_VALUE, next.defenceKills() + 1L));
            if (activity == Activity.RAID) next = next.withRaidWon(true);
            return next;
        });
        settlementId.ifPresent(id -> logActivity(player, id, LogKind.of(activity), standingOf(player).reputation() - before[0], now));
    }

    /** Lowers reputation by a positive amount. The commander rank is never touched. */
    public static void penalize(ServerPlayer player, double amount) {
        penalize(player, amount, Optional.empty(), null);
    }

    /** As {@link #penalize(ServerPlayer, double)}, and logs {@code kind} in the player's activity of the settlement. */
    public static void penalize(ServerPlayer player, double amount, Optional<UUID> settlement, LogKind kind) {
        if (!isEligible(player)) return;
        double min = GarrisonConfig.REPUTATION_MIN.get();
        double max = GarrisonConfig.REPUTATION_MAX.get();
        double[] before = new double[1];
        update(player, s -> {
            before[0] = s.reputation();
            return s.withReputation(ReputationMath.penalise(s.reputation(), amount, min, max));
        });
        if (kind != null) {
            settlement.ifPresent(id -> logActivity(player, id, kind, standingOf(player).reputation() - before[0], player.level().getGameTime()));
        }
    }

    private static PlayerStanding standingOf(ServerPlayer player) {
        return GarrisonData.get(player.level().getServer()).standing(player.getUUID());
    }

    private static void logActivity(ServerPlayer player, UUID settlement, LogKind kind, double delta, long now) {
        GarrisonData.get(player.level().getServer()).recordActivity(player.getUUID(), settlement, kind, delta, now);
    }

    public static boolean isCommander(MinecraftServer server, UUID player) {
        return GarrisonData.get(server).standing(player).commander();
    }

    public static RankProgress progress(ServerPlayer player) {
        return progress(GarrisonData.get(player.level().getServer()).standing(player.getUUID()));
    }

    static RankProgress progress(PlayerStanding s) {
        double threshold = GarrisonConfig.REPUTATION_THRESHOLD.get();
        int required = GarrisonConfig.KILLS_FOR_SERVICE.get();
        boolean ready = !s.commander() && s.reputation() >= threshold && (s.raidWon() || s.defenceKills() >= required);
        return new RankProgress(s.reputation(), threshold, s.defenceKills(), required, s.raidWon(), ready, s.commander(),
                GarrisonConfig.RECRUIT_MIN_REPUTATION.get(), GarrisonConfig.CONVERT_MIN_REPUTATION.get());
    }

    /** Checks every condition itself; the caller only has to check that the player stands at a board. */
    public static boolean confirmRank(ServerPlayer player) {
        if (!progress(player).mayConfirm()) return false;
        update(player, s -> s.withCommander(true));
        return true;
    }

    // Admin paths: no eligibility check, they are not earnings.

    public static void setReputation(ServerPlayer player, double value) {
        double min = GarrisonConfig.REPUTATION_MIN.get();
        double max = GarrisonConfig.REPUTATION_MAX.get();
        update(player, s -> s.withReputation(ReputationMath.clamp(value, min, max)));
    }

    public static void grantCommander(ServerPlayer player) {
        update(player, s -> s.withCommander(true));
    }

    private static void update(ServerPlayer player, UnaryOperator<PlayerStanding> change) {
        GarrisonData data = GarrisonData.get(player.level().getServer());
        boolean wasReady = progress(data.standing(player.getUUID())).mayConfirm();
        String name = player.getName().getString();
        data.updateStanding(player.getUUID(), s -> change.apply(s).withLastKnownName(name));
        if (!wasReady && progress(data.standing(player.getUUID())).mayConfirm()) notifyReady(player);
    }

    private static void notifyReady(ServerPlayer player) {
        if (player.connection == null) return;
        player.sendSystemMessage(Component.translatable("garrison.reputation.rank_ready").withStyle(Style.EMPTY.withColor(ChatFormatting.GOLD)));
    }

    private static ReputationMath.Counter toCounter(RepeatCounter c) {
        return new ReputationMath.Counter(c.count(), c.lastGameTime());
    }

    private static ReputationMath.Curve curve(Activity a) {
        return switch (a) {
            case TRADE -> new ReputationMath.Curve(GarrisonConfig.DECAY_TRADE.get(), GarrisonConfig.RECOVERY_TRADE.get());
            case CURE -> new ReputationMath.Curve(GarrisonConfig.DECAY_CURE.get(), GarrisonConfig.RECOVERY_CURE.get());
            case HOSTILE_KILL -> new ReputationMath.Curve(GarrisonConfig.DECAY_KILL.get(), GarrisonConfig.RECOVERY_KILL.get());
            case RAID -> new ReputationMath.Curve(GarrisonConfig.DECAY_RAID_SAME_VILLAGE.get(), GarrisonConfig.RECOVERY_RAID_PER_DAY.get());
        };
    }

    private static double base(Activity a) {
        return switch (a) {
            case TRADE -> GarrisonConfig.REWARD_TRADE.get();
            case CURE -> GarrisonConfig.REWARD_CURE.get();
            case HOSTILE_KILL -> GarrisonConfig.REWARD_HOSTILE_KILL.get();
            case RAID -> GarrisonConfig.REWARD_RAID_FIRST.get();
        };
    }
}
