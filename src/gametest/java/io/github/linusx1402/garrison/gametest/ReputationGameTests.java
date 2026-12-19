package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Activity;
import io.github.linusx1402.garrison.model.PlayerStanding;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.reputation.ReputationService;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.village.ReputationEventType;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** S05: reputation sources, decay, rank rules. Every test uses a fresh mock player, so standings never overlap. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class ReputationGameTests {
    private ReputationGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "rep_trade_decays", ReputationGameTests::tradeDecays);
        register(event, "rep_trade_event_once_per_tick", ReputationGameTests::tradeEventOncePerTick);
        register(event, "rep_villager_killed_one_penalty", ReputationGameTests::villagerKilledOnePenalty);
        register(event, "rep_spawner_zombie_nothing", ReputationGameTests::spawnerZombieNothing);
        register(event, "rep_natural_zombie_rewards", ReputationGameTests::naturalZombieRewards);
        register(event, "rep_zombie_outside_settlement", ReputationGameTests::zombieOutsideSettlement);
        register(event, "rep_raid_member_excluded", ReputationGameTests::raidMemberExcluded);
        register(event, "rep_raid_stat_once", ReputationGameTests::raidStatOnce);
        register(event, "rep_penalties_keep_rank", ReputationGameTests::penaltiesKeepRank);
        register(event, "rep_guard_crimes", ReputationGameTests::guardCrimes);
        register(event, "rep_confirm_needs_both", ReputationGameTests::confirmNeedsBoth);
        register(event, "rep_ineligible_players", ReputationGameTests::ineligiblePlayers);
    }

    private static void register(RegisterGameTestsEvent event, String name, Consumer<GameTestHelper> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        var env = event.registerEnvironment(id);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(env, Identifier.withDefaultNamespace("empty"), 40, 1, true), body));
    }

    private static ServerPlayer player(GameTestHelper helper) {
        return (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
    }

    private static PlayerStanding standing(GameTestHelper helper, ServerPlayer p) {
        return GarrisonData.get(helper.getLevel().getServer()).standing(p.getUUID());
    }

    private static void settlementHere(GameTestHelper helper) {
        GarrisonData.get(helper.getLevel().getServer())
                .registerSettlement(SettlementKind.BOARD, helper.getLevel().dimension(), helper.absolutePos(BlockPos.ZERO));
    }

    private static void check(GameTestHelper helper, boolean condition, String message) {
        helper.assertTrue(condition, message);
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-9;
    }

    private static void tradeDecays(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        double[] deltas = new double[4];
        double before = 0;
        for (int i = 0; i < deltas.length; i++) {
            ReputationService.reward(p, Activity.TRADE, Optional.empty());
            double now = standing(helper, p).reputation();
            deltas[i] = now - before;
            before = now;
        }
        check(helper, near(deltas[0], GarrisonConfig.REWARD_TRADE.get()), "first trade pays the base reward, got " + deltas[0]);
        for (int i = 1; i < deltas.length; i++) {
            check(helper, deltas[i] < deltas[i - 1], "trade " + i + " should pay less than the one before: " + deltas[i] + " vs " + deltas[i - 1]);
        }
        helper.succeed();
    }

    private static void tradeEventOncePerTick(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        Villager villager = helper.spawn(EntityTypes.VILLAGER, BlockPos.ZERO);
        ServerLevel level = helper.getLevel();
        // Goes through the ServerLevel mixin, twice in the same tick.
        level.onReputationEvent(ReputationEventType.TRADE, p, villager);
        level.onReputationEvent(ReputationEventType.TRADE, p, villager);
        check(helper, near(standing(helper, p).reputation(), GarrisonConfig.REWARD_TRADE.get()),
                "same-tick duplicates count once, reputation " + standing(helper, p).reputation());
        helper.succeed();
    }

    private static void villagerKilledOnePenalty(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        var witnesses = helper.spawn(EntityTypes.VILLAGER, BlockPos.ZERO, 3);
        ServerLevel level = helper.getLevel();
        for (Villager w : witnesses) level.onReputationEvent(ReputationEventType.VILLAGER_KILLED, p, w);
        check(helper, near(standing(helper, p).reputation(), -GarrisonConfig.PENALTY_KILL.get()),
                "three witnesses cost one penalty, reputation " + standing(helper, p).reputation());
        helper.succeed();
    }

    private static void killZombie(GameTestHelper helper, ServerPlayer p, EntitySpawnReason reason) {
        Zombie zombie = helper.spawn(EntityTypes.ZOMBIE, BlockPos.ZERO, reason);
        zombie.die(helper.getLevel().damageSources().playerAttack(p));
    }

    private static void spawnerZombieNothing(GameTestHelper helper) {
        settlementHere(helper);
        ServerPlayer p = player(helper);
        for (EntitySpawnReason reason : new EntitySpawnReason[]{EntitySpawnReason.SPAWNER, EntitySpawnReason.TRIAL_SPAWNER,
                EntitySpawnReason.SPAWN_ITEM_USE, EntitySpawnReason.COMMAND}) {
            killZombie(helper, p, reason);
        }
        PlayerStanding s = standing(helper, p);
        check(helper, s.reputation() == 0 && s.defenceKills() == 0, "no reward or service, got " + s);
        helper.succeed();
    }

    private static void naturalZombieRewards(GameTestHelper helper) {
        settlementHere(helper);
        ServerPlayer p = player(helper);
        killZombie(helper, p, EntitySpawnReason.NATURAL);
        PlayerStanding s = standing(helper, p);
        check(helper, near(s.reputation(), GarrisonConfig.REWARD_HOSTILE_KILL.get()) && s.defenceKills() == 1,
                "reward and service expected, got " + s);
        helper.succeed();
    }

    private static void zombieOutsideSettlement(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        ServerLevel level = helper.getLevel();
        Zombie zombie = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.NATURAL);
        zombie.snapTo(2_000_000.5, 100, 2_000_000.5, 0, 0);
        zombie.die(level.damageSources().playerAttack(p));
        check(helper, standing(helper, p).equals(PlayerStanding.EMPTY) || standing(helper, p).defenceKills() == 0,
                "kills outside settlements earn nothing, got " + standing(helper, p));
        helper.succeed();
    }

    private static void raidMemberExcluded(GameTestHelper helper) {
        settlementHere(helper);
        ServerPlayer p = player(helper);
        var pillager = helper.spawn(EntityTypes.PILLAGER, BlockPos.ZERO, EntitySpawnReason.NATURAL);
        pillager.setCurrentRaid(new Raid(helper.absolutePos(BlockPos.ZERO), Difficulty.NORMAL));
        pillager.die(helper.getLevel().damageSources().playerAttack(p));
        check(helper, standing(helper, p).defenceKills() == 0 && standing(helper, p).reputation() == 0,
                "raid members are paid by the raid reward, got " + standing(helper, p));
        helper.succeed();
    }

    private static void raidStatOnce(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        var stat = Stats.CUSTOM.get(Stats.RAID_WIN);
        p.getStats().setValue(p, stat, 1);
        double first = standing(helper, p).reputation();
        check(helper, near(first, GarrisonConfig.REWARD_RAID.get()) && standing(helper, p).raidWon(), "raid win rewarded: " + standing(helper, p));
        p.getStats().setValue(p, stat, 1);
        p.getStats().setValue(p, stat, 0);
        check(helper, near(standing(helper, p).reputation(), first), "a write without increase pays nothing");
        p.getStats().increment(p, stat, 1);
        double second = standing(helper, p).reputation();
        check(helper, second > first && second - first < GarrisonConfig.REWARD_RAID.get(), "second win pays a decayed reward: " + (second - first));
        helper.succeed();
    }

    private static void penaltiesKeepRank(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        ReputationService.grantCommander(p);
        ReputationService.penalize(p, 100000);
        PlayerStanding s = standing(helper, p);
        check(helper, s.commander() && s.reputation() == GarrisonConfig.REPUTATION_MIN.get(), "rank stays, reputation floors: " + s);
        check(helper, ReputationService.isCommander(helper.getLevel().getServer(), p.getUUID()), "isCommander");
        helper.succeed();
    }

    private static void guardCrimes(GameTestHelper helper) {
        ServerPlayer p = player(helper);
        Guard guard = helper.spawn(GuardEntityType.GUARD.get(), BlockPos.ZERO);
        ServerLevel level = helper.getLevel();
        guard.hurtServer(level, level.damageSources().playerAttack(p), 1.0F);
        double afterHurt = standing(helper, p).reputation();
        check(helper, near(afterHurt, -GarrisonConfig.PENALTY_HURT.get()), "hurting a guard costs the hurt penalty, got " + afterHurt);
        guard.die(level.damageSources().playerAttack(p));
        check(helper, near(standing(helper, p).reputation(), afterHurt - GarrisonConfig.PENALTY_KILL.get()), "killing it costs the kill penalty");
        helper.succeed();
    }

    private static void confirmNeedsBoth(GameTestHelper helper) {
        // Reputation only
        ServerPlayer a = player(helper);
        ReputationService.setReputation(a, 500);
        check(helper, !ReputationService.progress(a).mayConfirm() && !ReputationService.confirmRank(a), "reputation alone is not enough");
        // Service only
        ServerPlayer b = player(helper);
        ReputationService.reward(b, Activity.RAID, Optional.empty());
        check(helper, standing(helper, b).raidWon() && !ReputationService.confirmRank(b), "service alone is not enough");
        // Both
        ServerPlayer c = player(helper);
        ReputationService.setReputation(c, 500);
        ReputationService.reward(c, Activity.RAID, Optional.empty());
        check(helper, ReputationService.progress(c).mayConfirm(), "both conditions met");
        check(helper, ReputationService.confirmRank(c) && ReputationService.isCommander(helper.getLevel().getServer(), c.getUUID()), "rank confirmed");
        check(helper, !ReputationService.confirmRank(c) && !ReputationService.progress(c).mayConfirm(), "second confirm is refused");
        helper.succeed();
    }

    private static void ineligiblePlayers(GameTestHelper helper) {
        ServerPlayer creative = (ServerPlayer) helper.makeMockServerPlayer(GameType.CREATIVE);
        ServerPlayer spectator = (ServerPlayer) helper.makeMockServerPlayer(GameType.SPECTATOR);
        ServerPlayer fake = FakePlayerFactory.getMinecraft(helper.getLevel());
        for (ServerPlayer p : new ServerPlayer[]{creative, spectator, fake}) {
            ReputationService.reward(p, Activity.TRADE, Optional.empty());
            ReputationService.penalize(p, 10);
            check(helper, standing(helper, p).equals(PlayerStanding.EMPTY), p.getName().getString() + " changed: " + standing(helper, p));
        }
        helper.succeed();
    }
}
