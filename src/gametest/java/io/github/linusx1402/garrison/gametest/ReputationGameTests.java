package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Activity;
import io.github.linusx1402.garrison.model.PlayerStanding;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.reputation.ReputationEvents;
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
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** S05: reputation sources, decay, rank rules. Every test uses a fresh mock player, so standings never overlap. */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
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
        register(event, "rep_raid_other_village_milder", ReputationGameTests::raidOtherVillageMilder);
        register(event, "rep_penalties_keep_rank", ReputationGameTests::penaltiesKeepRank);
        register(event, "rep_guard_crimes", ReputationGameTests::guardCrimes);
        register(event, "rep_confirm_needs_both", ReputationGameTests::confirmNeedsBoth);
        register(event, "rep_commands_operator", ReputationGameTests::commandsAsOperator);
        register(event, "rep_commands_refused", ReputationGameTests::commandsRefusedWithoutPermission);
        register(event, "rep_grant_permanent", ReputationGameTests::grantIsPermanent);
        register(event, "rep_only_fake_players_ineligible", ReputationGameTests::onlyFakePlayersIneligible);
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
        for (EntitySpawnReason reason : new EntitySpawnReason[]{EntitySpawnReason.SPAWNER, EntitySpawnReason.TRIAL_SPAWNER}) {
            killZombie(helper, p, reason);
        }
        PlayerStanding s = standing(helper, p);
        check(helper, s.reputation() == 0 && s.defenceKills() == 0, "no reward or service, got " + s);
        // Commands, spawn eggs and dispensers need cheats or creative: their mobs count.
        for (EntitySpawnReason reason : new EntitySpawnReason[]{EntitySpawnReason.SPAWN_ITEM_USE, EntitySpawnReason.COMMAND,
                EntitySpawnReason.DISPENSER}) {
            killZombie(helper, p, reason);
        }
        check(helper, standing(helper, p).defenceKills() == 3, "command, egg and dispenser mobs count, got " + standing(helper, p));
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
        zombie.snapTo(3_000_000.5, 100, 3_000_000.5, 0, 0);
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
        Raid raid = new Raid(helper.absolutePos(BlockPos.ZERO), Difficulty.NORMAL);
        raid.setRaidOmenLevel(3);
        double expected = GarrisonConfig.REWARD_RAID_FIRST.get() + 2 * GarrisonConfig.REWARD_RAID_PER_LEVEL.get();
        ReputationEvents.onRaidWin(p, raid);
        double first = standing(helper, p).reputation();
        check(helper, near(first, expected) && standing(helper, p).raidWon(), "omen III win pays " + expected + ": " + standing(helper, p));
        p.getStats().setValue(p, Stats.CUSTOM.get(Stats.RAID_WIN), 5);
        check(helper, near(standing(helper, p).reputation(), first), "writing the raid win stat directly pays nothing");
        ReputationEvents.onRaidWin(p, raid);
        double second = standing(helper, p).reputation();
        check(helper, second > first && second - first < expected, "second win pays a decayed reward: " + (second - first));
        helper.succeed();
    }

    private static void raidOtherVillageMilder(GameTestHelper helper) {
        GarrisonData data = GarrisonData.get(helper.getLevel().getServer());
        BlockPos a = helper.absolutePos(new BlockPos(4000, 0, 0));
        BlockPos b = helper.absolutePos(new BlockPos(-4000, 0, 0));
        data.registerSettlement(SettlementKind.BOARD, helper.getLevel().dimension(), a);
        data.registerSettlement(SettlementKind.BOARD, helper.getLevel().dimension(), b);
        ServerPlayer p = player(helper);
        double base = GarrisonConfig.REWARD_RAID_FIRST.get();
        double[] rep = new double[1];
        BlockPos[] spots = {a, b, a};
        // the village help multiplier is separate: the second raid in the first village has helped there once before
        double help = GarrisonConfig.DECAY_VILLAGE_HELP.get();
        double[] expected = {base, base * 0.75, base * 0.25 * 0.75 * help};
        String[] names = {"first village", "other village", "first village again"};
        for (int i = 0; i < spots.length; i++) {
            p.setPos(spots[i].getX() + 0.5, spots[i].getY(), spots[i].getZ() + 0.5);
            Raid raid = new Raid(spots[i], Difficulty.NORMAL);
            raid.setRaidOmenLevel(1);
            ReputationEvents.onRaidWin(p, raid);
            double got = standing(helper, p).reputation() - rep[0];
            check(helper, near(got, expected[i]), names[i] + " pays " + expected[i] + ", got " + got);
            rep[0] = standing(helper, p).reputation();
        }
        check(helper, standing(helper, p).raidsBySettlement().size() == 2, "two villages counted: " + standing(helper, p));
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

    @SuppressWarnings("deprecation")
    private static ServerPlayer onlinePlayer(GameTestHelper helper) {
        ServerPlayer p = helper.makeMockServerPlayerInLevel();
        // Mock players all share one name, so a position selector is the only way to address exactly one.
        net.minecraft.world.phys.Vec3 at = helper.absoluteVec(new net.minecraft.world.phys.Vec3(0.5, 2, 0.5));
        p.setPos(at);
        return p;
    }

    private static String id(ServerPlayer p) {
        return String.format(java.util.Locale.ROOT, "@a[x=%.2f,y=%.2f,z=%.2f,distance=..0.5,limit=1]", p.getX(), p.getY(), p.getZ());
    }

    /** Runs through the server command pipeline; a refused command simply changes nothing. */
    private static void run(GameTestHelper helper, net.minecraft.commands.CommandSourceStack source, String command) {
        helper.getLevel().getServer().getCommands().performPrefixedCommand(source, command);
    }

    private static net.minecraft.commands.CommandSourceStack operator(GameTestHelper helper) {
        return helper.getLevel().getServer().createCommandSourceStack(helper.getLevel());
    }

    private static void commandsAsOperator(GameTestHelper helper) {
        ServerPlayer target = onlinePlayer(helper);
        String id = id(target);
        var op = operator(helper);
        double max = GarrisonConfig.REPUTATION_MAX.get();
        double min = GarrisonConfig.REPUTATION_MIN.get();
        run(helper, op, "garrison reputation set " + id + " 40");
        check(helper, near(standing(helper, target).reputation(), 40), "set to 40, got " + standing(helper, target).reputation());
        run(helper, op, "garrison reputation add " + id + " 15.5");
        check(helper, near(standing(helper, target).reputation(), 55.5), "add gives 55.5, got " + standing(helper, target).reputation());
        run(helper, op, "garrison reputation add " + id + " -10");
        check(helper, near(standing(helper, target).reputation(), 45.5), "negative add gives 45.5");
        run(helper, op, "garrison reputation set " + id + " 99999");
        check(helper, near(standing(helper, target).reputation(), max), "clamped to max");
        run(helper, op, "garrison reputation set " + id + " -99999");
        check(helper, near(standing(helper, target).reputation(), min), "clamped to min");
        run(helper, op, "garrison reputation get " + id);
        check(helper, !standing(helper, target).commander(), "reputation commands never grant the rank");
        run(helper, op, "garrison commander grant " + id);
        check(helper, ReputationService.isCommander(helper.getLevel().getServer(), target.getUUID()), "grant makes commander");
        helper.succeed();
    }

    private static void commandsRefusedWithoutPermission(GameTestHelper helper) {
        ServerPlayer player = onlinePlayer(helper);
        String id = id(player);
        ReputationService.setReputation(player, 7);
        PlayerStanding before = standing(helper, player);
        net.minecraft.server.permissions.PermissionSet selectorsOnly =
                permission -> permission.equals(net.minecraft.server.permissions.Permissions.COMMANDS_ENTITY_SELECTORS);
        // May write entity selectors but holds no command level, so only the subcommands' own requirement can refuse.
        var source = player.createCommandSourceStack().withPermission(selectorsOnly);
        for (String command : new String[]{"garrison reputation get " + id, "garrison reputation set " + id + " 500",
                "garrison reputation add " + id + " 500", "garrison commander grant " + id}) {
            run(helper, source, command);
        }
        check(helper, standing(helper, player).equals(before), "standing unchanged: " + standing(helper, player));
        // Control: the same selector works once the source is a game master, so the refusals above came from the permission.
        run(helper, source.withPermission(net.minecraft.server.permissions.LevelBasedPermissionSet.GAMEMASTER), "garrison reputation set " + id + " 33");
        check(helper, near(standing(helper, player).reputation(), 33), "control command works with permission, got " + standing(helper, player).reputation());
        helper.succeed();
    }

    private static void grantIsPermanent(GameTestHelper helper) {
        ServerPlayer target = onlinePlayer(helper);
        String id = id(target);
        var op = operator(helper);
        run(helper, op, "garrison commander grant " + id);
        run(helper, op, "garrison reputation set " + id + " -150");
        PlayerStanding s = standing(helper, target);
        check(helper, s.commander() && s.reputation() < GarrisonConfig.REPUTATION_THRESHOLD.get(), "rank kept below threshold: " + s);
        helper.succeed();
    }

    private static void onlyFakePlayersIneligible(GameTestHelper helper) {
        ServerPlayer fake = FakePlayerFactory.getMinecraft(helper.getLevel());
        ReputationService.reward(fake, Activity.TRADE, Optional.empty());
        ReputationService.penalize(fake, 10);
        check(helper, standing(helper, fake).equals(PlayerStanding.EMPTY), "fake player changed: " + standing(helper, fake));
        // The game mode does not matter.
        ServerPlayer creative = (ServerPlayer) helper.makeMockServerPlayer(GameType.CREATIVE);
        ReputationService.reward(creative, Activity.TRADE, Optional.empty());
        check(helper, standing(helper, creative).reputation() > 0, "creative player earns, got " + standing(helper, creative));
        helper.succeed();
    }
}
