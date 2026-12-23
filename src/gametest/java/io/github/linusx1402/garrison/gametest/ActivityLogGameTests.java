package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Activity;
import io.github.linusx1402.garrison.model.LogEntry;
import io.github.linusx1402.garrison.model.LogKind;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.network.SnapshotFactory;
import io.github.linusx1402.garrison.reputation.ReputationService;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/** The per-player recent activity log: merging, penalties, eligibility and snapshot privacy. */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class ActivityLogGameTests {
    private ActivityLogGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "log_trades_merge", ActivityLogGameTests::tradesMerge);
        register(event, "log_penalty_separate", ActivityLogGameTests::penaltySeparate);
        register(event, "log_creative_and_not_fake", ActivityLogGameTests::creativeAndNotFake);
        register(event, "log_snapshot_private", ActivityLogGameTests::snapshotPrivate);
    }

    private static void register(RegisterGameTestsEvent event, String name, Consumer<GameTestHelper> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        var env = event.registerEnvironment(id);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(env, Identifier.withDefaultNamespace("empty"), 40, 1, true), body));
    }

    private static ServerPlayer player(GameTestHelper helper, GameType type) {
        return (ServerPlayer) helper.makeMockServerPlayer(type);
    }

    private static Settlement settlementHere(GameTestHelper helper) {
        return GarrisonData.get(helper.getLevel().getServer())
                .registerSettlement(SettlementKind.BOARD, helper.getLevel().dimension(), helper.absolutePos(BlockPos.ZERO));
    }

    private static List<LogEntry> log(GameTestHelper helper, ServerPlayer p, Settlement s) {
        return GarrisonData.get(helper.getLevel().getServer()).recentActivity(p.getUUID(), s.id());
    }

    private static void tradesMerge(GameTestHelper helper) {
        Settlement s = settlementHere(helper);
        ServerPlayer p = player(helper, GameType.SURVIVAL);
        double before = GarrisonData.get(helper.getLevel().getServer()).standing(p.getUUID()).reputation();
        ReputationService.reward(p, Activity.TRADE, Optional.of(s.id()));
        ReputationService.reward(p, Activity.TRADE, Optional.of(s.id()));
        double gained = GarrisonData.get(helper.getLevel().getServer()).standing(p.getUUID()).reputation() - before;
        List<LogEntry> log = log(helper, p, s);
        helper.assertTrue(log.size() == 1, "two trades make one line, got " + log.size());
        LogEntry e = log.getFirst();
        helper.assertTrue(e.kind() == LogKind.TRADE && e.count() == 2, "trade x2, got " + e);
        helper.assertTrue(Math.abs(e.amount() - gained) < 1e-9, "amount is the real gain " + gained + ", got " + e.amount());
        helper.succeed();
    }

    private static void penaltySeparate(GameTestHelper helper) {
        Settlement s = settlementHere(helper);
        ServerPlayer p = player(helper, GameType.SURVIVAL);
        ReputationService.reward(p, Activity.TRADE, Optional.of(s.id()));
        ReputationService.penalize(p, GarrisonConfig.PENALTY_KILL.get(), Optional.of(s.id()), LogKind.KILL_VILLAGER);
        List<LogEntry> log = log(helper, p, s);
        helper.assertTrue(log.size() == 2, "trade and penalty are two lines, got " + log.size());
        helper.assertTrue(log.getFirst().kind() == LogKind.KILL_VILLAGER && log.getFirst().amount() < 0,
                "newest is the negative penalty, got " + log.getFirst());
        helper.assertTrue(log.get(1).kind() == LogKind.TRADE, "older is the trade");
        helper.succeed();
    }

    private static void creativeAndNotFake(GameTestHelper helper) {
        Settlement s = settlementHere(helper);
        ServerPlayer creative = player(helper, GameType.CREATIVE);
        ReputationService.reward(creative, Activity.TRADE, Optional.of(s.id()));
        helper.assertTrue(!log(helper, creative, s).isEmpty(), "a creative player's win is logged");
        ServerPlayer fake = FakePlayerFactory.getMinecraft(helper.getLevel());
        ReputationService.reward(fake, Activity.TRADE, Optional.of(s.id()));
        ReputationService.penalize(fake, 10, Optional.of(s.id()), LogKind.HURT_VILLAGER);
        helper.assertTrue(log(helper, fake, s).isEmpty(), "a fake player logs nothing");
        helper.succeed();
    }

    private static void snapshotPrivate(GameTestHelper helper) {
        Settlement s = settlementHere(helper);
        ServerPlayer a = player(helper, GameType.SURVIVAL);
        ServerPlayer b = player(helper, GameType.SURVIVAL);
        ReputationService.reward(a, Activity.TRADE, Optional.of(s.id()));
        ReputationService.reward(b, Activity.CURE, Optional.of(s.id()));
        List<LogEntry> forA = SnapshotFactory.board(a, helper.getLevel(), s).recent();
        List<LogEntry> forB = SnapshotFactory.board(b, helper.getLevel(), s).recent();
        helper.assertTrue(forA.size() == 1 && forA.getFirst().kind() == LogKind.TRADE, "A sees only A's trade, got " + forA);
        helper.assertTrue(forB.size() == 1 && forB.getFirst().kind() == LogKind.CURE, "B sees only B's cure, got " + forB);
        helper.succeed();
    }
}
