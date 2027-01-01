package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.command.Authority;
import io.github.linusx1402.garrison.command.Gates;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.command.TerritoryService;
import io.github.linusx1402.garrison.command.TrustService;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.PlayerStanding;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.menu.GuardMenu;
import io.github.linusx1402.garrison.network.GuardScreens;
import io.github.linusx1402.garrison.network.ServerHandlers;
import io.github.linusx1402.garrison.network.GarrisonNetwork;
import io.github.linusx1402.garrison.network.GuardAction;
import io.github.linusx1402.garrison.network.GuardActionPayload;
import io.github.linusx1402.garrison.network.GuardOrdersViewPayload;
import io.github.linusx1402.garrison.network.OrdersAction;
import io.github.linusx1402.garrison.network.OrdersActionPayload;
import io.github.linusx1402.garrison.registry.ModDataComponents;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.registry.ModItems;
import io.github.linusx1402.garrison.rules.CommandKind;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ConversionParams;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.cubemob.Slime;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.monster.zombie.ZombieVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BellBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.Direction;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.extensions.IOwnedSpawner;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.HandlerEvents;
import tallestegg.guardvillagers.common.entities.Guard;
import tallestegg.guardvillagers.common.entities.GuardContainer;
import tallestegg.guardvillagers.networking.GuardFollowPacket;
import tallestegg.guardvillagers.networking.GuardSetPatrolPosPacket;

/** S09 fixes: one test per review finding (M1, M2, L1, L2, L3, L5, L7) and the L8 rules that had no test. */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class AuthReviewGameTests {
    private static int sites;

    private AuthReviewGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "fix_m1_trust_removed_ends_follow", 60, AuthReviewGameTests::m1Loaded);
        register(event, "fix_m1_unloaded_follow_revalidated", 20_000, AuthReviewGameTests::m1Unloaded);
        register(event, "fix_m2_conversion_keeps_mark", 60, AuthReviewGameTests::m2Conversion);
        register(event, "fix_m2_cube_split_keeps_mark", 60, AuthReviewGameTests::m2Split);
        register(event, "fix_m2_cure_of_spawned_zombie_villager", 60, AuthReviewGameTests::m2Cure);
        register(event, "fix_m2_spawner_with_custom_data", 60, AuthReviewGameTests::m2CustomDataSpawner);
        register(event, "fix_l1_refused_action_sends_no_view", 60, AuthReviewGameTests::l1);
        register(event, "gender_rename_choice_stored_and_synced", 60, AuthReviewGameTests::genderRename);
        register(event, "gender_clear_name_keeps_pick", 60, AuthReviewGameTests::genderClearNameKeepsPick);
        register(event, "gender_rename_unauthorised_changes_nothing", 60, AuthReviewGameTests::genderUnauthorised);
        register(event, "gender_old_save_derives_from_name", 60, AuthReviewGameTests::genderMigration);
        register(event, "fix_l2_spectator_and_dead_refused", 60, AuthReviewGameTests::l2);
        register(event, "fix_l3_order_claims_no_guard", 60, AuthReviewGameTests::l3);
        register(event, "fix_l5_moved_home_guard_keeps_home", 20_000, AuthReviewGameTests::l5);
        register(event, "fix_r2_revoked_follow_keeps_home", 20_000, AuthReviewGameTests::r2);
        register(event, "fix_r3_away_clears_when_back", 20_000, AuthReviewGameTests::r3);
        register(event, "fix_m2_mark_survives_save", 60, AuthReviewGameTests::m2Save);
        register(event, "fix_l7_trust_by_name", 60, AuthReviewGameTests::l7);
        register(event, "fix_l8_acting_state_everywhere", 60, AuthReviewGameTests::l8Acting);
        register(event, "fix_l8_leader_branch", 60, AuthReviewGameTests::l8Leader);
        register(event, "fix_l8_trust_not_transitive", 60, AuthReviewGameTests::l8Transitive);
        register(event, "fix_l8_eight_block_limits", 60, AuthReviewGameTests::l8Reach);
        register(event, "fix_l8_operators_and_territories", 60, AuthReviewGameTests::l8Operators);
    }

    private static void register(RegisterGameTestsEvent event, String name, int ticks, Consumer<GameTestHelper> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        var env = event.registerEnvironment(id);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(env, Identifier.withDefaultNamespace("empty"), ticks, 1, true), body));
    }

    // ---- fixtures -------------------------------------------------------------------------------------------

    private static GarrisonData data(GameTestHelper helper) {
        return GarrisonData.get(helper.getLevel().getServer());
    }

    @SuppressWarnings("deprecation")
    private static ServerPlayer player(GameTestHelper helper, boolean rank) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        player.setPos(at.x, at.y, at.z);
        if (rank) data(helper).updateStanding(player.getUUID(), s -> s.withCommander(true));
        return player;
    }

    /** Not in the player list, with a fixed game mode; the in-level mock is always creative, which earns no reputation. */
    private static ServerPlayer mock(GameTestHelper helper, GameType mode, boolean rank) {
        ServerPlayer player = (ServerPlayer) helper.makeMockServerPlayer(mode);
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        player.setPos(at.x, at.y, at.z);
        if (rank) data(helper).updateStanding(player.getUUID(), s -> s.withCommander(true));
        return player;
    }

    private static Guard guard(GameTestHelper helper, GuardDuty duty) {
        Guard guard = helper.spawn(GuardEntityType.GUARD.get(), new BlockPos(2, 1, 2));
        guard.setPersistenceRequired();
        guard.setData(ModAttachments.GUARD_DUTY, duty);
        return guard;
    }

    private static GuardDuty commandedBy(ServerPlayer player) {
        return GuardDuty.UNASSIGNED.withCommander(Optional.of(player.getUUID()));
    }

    private static GuardDuty duty(Guard guard) {
        return guard.getData(ModAttachments.GUARD_DUTY);
    }

    private static void trust(GameTestHelper helper, ServerPlayer who, ServerPlayer whom) {
        data(helper).updateStanding(who.getUUID(), s -> s.withTrusted(whom.getUUID(), true));
    }

    private static void expect(GameTestHelper helper, boolean condition, String message) {
        helper.assertTrue(condition, message);
    }

    private static void open(ServerPlayer player, Guard guard) {
        player.containerMenu = new GuardContainer(player.containerMenu.containerId + 1, player.getInventory(), guard.guardInventory, guard);
    }

    private static IPayloadContext context(ServerPlayer player) {
        return (IPayloadContext) Proxy.newProxyInstance(IPayloadContext.class.getClassLoader(),
                new Class<?>[]{IPayloadContext.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "player" -> player;
                    case "enqueueWork" -> {
                        if (args[0] instanceof Runnable r) {
                            r.run();
                            yield CompletableFuture.completedFuture(null);
                        }
                        yield CompletableFuture.completedFuture(((Supplier<?>) args[0]).get());
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private static Settlement settlementHere(GameTestHelper helper) {
        return data(helper).registerSettlement(SettlementKind.BOARD, helper.getLevel().dimension(), helper.absolutePos(BlockPos.ZERO));
    }

    // ---- M1 -------------------------------------------------------------------------------------------------

    /**
     * Guards only run their duty in an entity-ticking chunk, which a far test site gets late; force the chunks and wait.
     * The neighbours too: a site can lie on a chunk border, and a guard that steps over it would stop ticking for good.
     */
    private static void whenTicking(GameTestHelper helper, Runnable body) {
        BlockPos spot = helper.absolutePos(new BlockPos(2, 1, 2));
        ServerLevel level = helper.getLevel();
        forceAround(level, spot, true);
        helper.startSequence().thenWaitUntil(() -> expect(helper, TickingArea.loaded(level.isPositionEntityTicking(spot)
                && level.isPositionEntityTicking(spot.offset(16, 0, 16)) && level.isPositionEntityTicking(spot.offset(-16, 0, -16))
                && level.isPositionEntityTicking(spot.offset(16, 0, -16)) && level.isPositionEntityTicking(spot.offset(-16, 0, 16))),
                "chunks tick")).thenExecute(body);
    }

    private static void forceAround(ServerLevel level, BlockPos spot, boolean forced) {
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) level.setChunkForced((spot.getX() >> 4) + x, (spot.getZ() >> 4) + z, forced);
        }
    }

    private static void done(GameTestHelper helper) {
        BlockPos spot = helper.absolutePos(new BlockPos(2, 1, 2));
        forceAround(helper.getLevel(), spot, false);
        helper.succeed();
    }

    private static void m1Loaded(GameTestHelper helper) {
        ServerPlayer commander = player(helper, true);
        ServerPlayer friend = player(helper, true);
        ServerPlayer other = player(helper, true);
        trust(helper, commander, friend);
        trust(helper, commander, other);
        Guard led = guard(helper, commandedBy(commander));
        Guard ledByOther = guard(helper, commandedBy(commander));
        expect(helper, GuardOrders.follow(friend, led).success() && led.isFollowing(), "the trusted friend leads the guard");
        expect(helper, GuardOrders.follow(other, ledByOther).success() && ledByOther.isFollowing(), "another friend leads another guard");
        expect(helper, TrustService.remove(commander, friend.getUUID()).success(), "trust removed");
        expect(helper, !led.isFollowing() && duty(led).leader().isEmpty(), "the follow ends with the trust: " + duty(led));
        expect(helper, duty(led).commander().equals(Optional.of(commander.getUUID())), "the commander keeps the guard");
        expect(helper, ledByOther.isFollowing() && duty(ledByOther).leader().equals(Optional.of(other.getUUID())),
                "a guard led by someone who is still trusted keeps following");
        helper.succeed();
    }

    private static void m1Unloaded(GameTestHelper helper) {
        whenTicking(helper, () -> {
        ServerPlayer commander = player(helper, true);
        ServerPlayer revoked = player(helper, true);
        ServerPlayer trusted = player(helper, true);
        trust(helper, commander, trusted);
        // As after a reload: the trust is already gone when the guard next runs.
        Guard stale = guard(helper, commandedBy(commander).withLeader(Optional.of(revoked.getUUID())));
        stale.setFollowing(true);
        Guard fine = guard(helper, commandedBy(commander).withLeader(Optional.of(trusted.getUUID())));
        fine.setFollowing(true);
        Guard ownLeader = guard(helper, commandedBy(commander).withLeader(Optional.of(commander.getUUID())));
        ownLeader.setFollowing(true);
        helper.startSequence()
                .thenWaitUntil(() -> expect(helper, !stale.isFollowing() && duty(stale).leader().isEmpty(),
                        "the periodic check ends a follow whose leader lost the trust"))
                // The checks of different guards run on different ticks (every 20); let the others have their turn.
                .thenIdle(25)
                .thenExecute(() -> {
                    expect(helper, fine.isFollowing() && ownLeader.isFollowing(),
                            "a trusted leader and the commander themselves keep following");
                    done(helper);
                });
        });
    }

    // ---- M2 -------------------------------------------------------------------------------------------------

    /** The cure looks its starter up in the level, so this one is placed like a real login; the helper's own is creative. */
    @SuppressWarnings("deprecation")
    private static ServerPlayer inLevel(GameTestHelper helper, GameType mode) {
        var cookie = net.minecraft.server.network.CommonListenerCookie.createInitial(
                new com.mojang.authlib.GameProfile(UUID.randomUUID(), "test-in-level"), false);
        ServerPlayer player = new ServerPlayer(helper.getLevel().getServer(), helper.getLevel(), cookie.gameProfile(), cookie.clientInformation()) {
            @Override
            public GameType gameMode() {
                return mode;
            }
        };
        var connection = new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(connection);
        helper.getLevel().getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        return player;
    }

    private static void kill(GameTestHelper helper, net.minecraft.world.entity.LivingEntity mob, ServerPlayer by) {
        mob.die(helper.getLevel().damageSources().playerAttack(by));
    }

    private static PlayerStanding standing(GameTestHelper helper, ServerPlayer p) {
        return data(helper).standing(p.getUUID());
    }

    /** Same call sequence as ConversionTracker.doConversion, which fires the NeoForge event inside the conversion. */
    private static Drowned drown(Zombie zombie) {
        return zombie.convertTo(EntityTypes.DROWNED, ConversionParams.single(zombie, true, true),
                converted -> EventHooks.onLivingConvert(zombie, converted));
    }

    private static void m2Conversion(GameTestHelper helper) {
        settlementHere(helper);
        ServerPlayer p = mock(helper, GameType.SURVIVAL, false);
        Zombie farmed = helper.spawn(EntityTypes.ZOMBIE, BlockPos.ZERO, EntitySpawnReason.SPAWNER);
        Drowned drowned = drown(farmed);
        expect(helper, drowned != null, "the zombie converted");
        kill(helper, drowned, p);
        PlayerStanding s = standing(helper, p);
        expect(helper, s.reputation() == 0 && s.defenceKills() == 0, "a spawner zombie that drowned still earns nothing, got " + s);

        Zombie natural = helper.spawn(EntityTypes.ZOMBIE, BlockPos.ZERO, EntitySpawnReason.NATURAL);
        kill(helper, drown(natural), p);
        s = standing(helper, p);
        expect(helper, s.defenceKills() == 1 && s.reputation() > 0, "a natural zombie that drowned still counts, got " + s);
        helper.succeed();
    }

    private static void m2Split(GameTestHelper helper) {
        settlementHere(helper);
        ServerPlayer p = mock(helper, GameType.SURVIVAL, false);
        for (boolean farmed : new boolean[]{true, false}) {
            Slime slime = helper.spawn(EntityTypes.SLIME, BlockPos.ZERO, farmed ? EntitySpawnReason.SPAWNER : EntitySpawnReason.NATURAL);
            slime.setSize(4, true);
            slime.setHealth(0);
            slime.remove(net.minecraft.world.entity.Entity.RemovalReason.KILLED);
            List<Slime> children = helper.getLevel().getEntitiesOfClass(Slime.class, slime.getBoundingBox().inflate(6), c -> c != slime && c.isAlive());
            expect(helper, !children.isEmpty(), "the slime split into children");
            double before = standing(helper, p).reputation();
            children.forEach(c -> kill(helper, c, p));
            double gained = standing(helper, p).reputation() - before;
            expect(helper, farmed ? gained == 0 : gained > 0, (farmed ? "children of a spawner slime earn nothing" : "children of a natural slime count")
                    + ", gained " + gained);
            children.forEach(c -> c.discard());
        }
        helper.succeed();
    }

    private static void cure(GameTestHelper helper, ServerPlayer p, EntitySpawnReason reason, boolean inBoat) throws ReflectiveOperationException {
        ZombieVillager zombie = helper.spawn(EntityTypes.ZOMBIE_VILLAGER, BlockPos.ZERO, reason);
        if (inBoat) zombie.startRiding(helper.spawn(EntityTypes.OAK_BOAT, BlockPos.ZERO), true, false);
        Method start = ZombieVillager.class.getDeclaredMethod("startConverting", UUID.class, int.class);
        start.setAccessible(true);
        start.invoke(zombie, p.getUUID(), 100);
        Method finish = ZombieVillager.class.getDeclaredMethod("finishConversion", ServerLevel.class);
        finish.setAccessible(true);
        finish.invoke(zombie, helper.getLevel());
    }

    private static void m2Cure(GameTestHelper helper) {
        settlementHere(helper);
        ServerPlayer p = inLevel(helper, GameType.SURVIVAL);
        try {
            cure(helper, p, EntitySpawnReason.SPAWNER, false);
            expect(helper, standing(helper, p).reputation() == 0, "curing a spawner zombie villager pays nothing, got " + standing(helper, p));
            // A marked one in a boat is dismounted somewhere else than where it stood: still unearned.
            cure(helper, p, EntitySpawnReason.SPAWNER, true);
            expect(helper, standing(helper, p).reputation() == 0, "a spawner zombie villager cured in a boat pays nothing, got " + standing(helper, p));
            // A marked one standing beside a natural one must not withhold the natural one's reward.
            helper.spawn(EntityTypes.ZOMBIE_VILLAGER, BlockPos.ZERO, EntitySpawnReason.SPAWNER);
            cure(helper, p, EntitySpawnReason.NATURAL, false);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
        expect(helper, standing(helper, p).reputation() > 0, "curing a natural zombie villager pays, got " + standing(helper, p));
        helper.getLevel().getServer().getPlayerList().remove(p);
        helper.succeed();
    }

    private static void m2CustomDataSpawner(GameTestHelper helper) {
        settlementHere(helper);
        ServerPlayer p = mock(helper, GameType.SURVIVAL, false);
        Zombie zombie = EntityTypes.ZOMBIE.create(helper.getLevel(), EntitySpawnReason.SPAWNER);
        zombie.setPos(helper.absoluteVec(Vec3.ZERO));
        // A spawner with custom entity data does not call Mob.finalizeSpawn (def == false), but the event still fires.
        EventHooks.finalizeMobSpawnSpawner(zombie, helper.getLevel(), helper.getLevel().getCurrentDifficultyAt(zombie.blockPosition()),
                EntitySpawnReason.SPAWNER, null, new IOwnedSpawner() {}, false);
        helper.getLevel().addFreshEntity(zombie);
        kill(helper, zombie, p);
        PlayerStanding s = standing(helper, p);
        expect(helper, s.reputation() == 0 && s.defenceKills() == 0, "spawner with custom data: no reward, got " + s);
        helper.succeed();
    }

    // ---- L1 -------------------------------------------------------------------------------------------------

    private static void l1(GameTestHelper helper) {
        ServerPlayer owner = player(helper, true);
        ServerPlayer stranger = player(helper, false);
        data(helper).registerSettlement(SettlementKind.BOARD, helper.getLevel().dimension(), helper.absolutePos(new BlockPos(2, 1, 2)));
        Guard guard = guard(helper, commandedBy(owner));
        List<CustomPacketPayload> ownerGot = new ArrayList<>();
        List<CustomPacketPayload> strangerGot = new ArrayList<>();
        GarrisonNetwork.intercept(owner.getUUID(), ownerGot::add);
        GarrisonNetwork.intercept(stranger.getUUID(), strangerGot::add);
        ServerHandlers.onGuardAction(owner, new GuardActionPayload(guard.getId(), Optional.empty(), new GuardAction.Stay()));
        expect(helper, ownerGot.stream().anyMatch(GuardOrdersViewPayload.class::isInstance), "the commander gets the updated orders view");
        ServerHandlers.onGuardAction(stranger, new GuardActionPayload(guard.getId(), Optional.empty(), new GuardAction.Stay()));
        expect(helper, !strangerGot.isEmpty(), "the stranger still gets the refusal");
        expect(helper, strangerGot.stream().noneMatch(GuardOrdersViewPayload.class::isInstance),
                "but no orders view: " + strangerGot);
        helper.succeed();
    }


    // ---- gender ---------------------------------------------------------------------------------------------

    private static String nameOfGender(io.github.linusx1402.garrison.naming.GuardGender wanted) {
        return io.github.linusx1402.garrison.naming.GuardNames.firstNames().stream()
                .filter(n -> io.github.linusx1402.garrison.naming.GuardNames.genderOf(n) == wanted).findFirst().orElseThrow();
    }

    private static Optional<io.github.linusx1402.garrison.naming.GuardGender> stored(Guard guard) {
        return guard.getData(ModAttachments.GUARD_GENDER);
    }

    private static void genderRename(GameTestHelper helper) {
        var male = io.github.linusx1402.garrison.naming.GuardGender.MALE;
        var female = io.github.linusx1402.garrison.naming.GuardGender.FEMALE;
        var neutral = io.github.linusx1402.garrison.naming.GuardGender.NEUTRAL;
        ServerPlayer owner = player(helper, true);
        data(helper).registerSettlement(SettlementKind.BOARD, helper.getLevel().dimension(), helper.absolutePos(new BlockPos(2, 1, 2)));
        Guard guard = guard(helper, commandedBy(owner));
        guard.setCustomName(net.minecraft.network.chat.Component.literal(nameOfGender(male)));
        List<CustomPacketPayload> got = new ArrayList<>();
        GarrisonNetwork.intercept(owner.getUUID(), got::add);
        // The page's choice She is stored and shows in the snapshot, whatever the new (male) name says. NEUTRAL is also the
        // default of a GuardEntry, so only a non-default value proves that SnapshotFactory passes the stored gender on.
        ServerHandlers.onGuardAction(owner, new GuardActionPayload(guard.getId(), Optional.empty(),
                new GuardAction.Rename(nameOfGender(male), Optional.of(female))));
        expect(helper, stored(guard).equals(Optional.of(female)), "the chosen She is stored: " + stored(guard));
        expect(helper, got.stream().filter(GuardOrdersViewPayload.class::isInstance).map(GuardOrdersViewPayload.class::cast)
                .anyMatch(v -> v.snapshot().guard().gender() == female), "the snapshot carries the new gender: " + got);
        // They is a stored choice too (store only).
        ServerHandlers.onGuardAction(owner, new GuardActionPayload(guard.getId(), Optional.empty(),
                new GuardAction.Rename(nameOfGender(male), Optional.of(neutral))));
        expect(helper, stored(guard).equals(Optional.of(neutral)), "the chosen They is stored: " + stored(guard));
        // A rename without a choice (Personal screen) keeps it, even to a female first name.
        String femaleName = nameOfGender(female);
        ServerHandlers.onGuardAction(owner, new GuardActionPayload(guard.getId(), Optional.empty(), new GuardAction.Rename(femaleName)));
        expect(helper, guard.hasCustomName() && guard.getCustomName().getString().equals(femaleName),
                "the rename happened: " + guard.getCustomName());
        expect(helper, stored(guard).equals(Optional.of(neutral)), "a rename without a choice keeps They: " + stored(guard));
        helper.succeed();
    }

    /** S1: a stored gender wins over the generated name, also when the pick and the cleared name come in one rename. */
    private static void genderClearNameKeepsPick(GameTestHelper helper) {
        var female = io.github.linusx1402.garrison.naming.GuardGender.FEMALE;
        ServerPlayer owner = player(helper, true);
        data(helper).registerSettlement(SettlementKind.BOARD, helper.getLevel().dimension(), helper.absolutePos(new BlockPos(2, 1, 2)));
        Guard guard = guard(helper, commandedBy(owner));
        guard.setCustomName(net.minecraft.network.chat.Component.literal(nameOfGender(io.github.linusx1402.garrison.naming.GuardGender.MALE)));
        expect(helper, GuardOrders.rename(owner, guard, "", Optional.of(female)).success(), "the rename works");
        expect(helper, !guard.hasCustomName(), "the name is cleared");
        expect(helper, stored(guard).equals(Optional.of(female)), "the pick stays with the name cleared: " + stored(guard));
        expect(helper, io.github.linusx1402.garrison.naming.GuardGenders.of(guard) == female, "an unnamed guard still reports the stored gender");
        // The generated name returns, and the stored gender does not follow it.
        expect(helper, io.github.linusx1402.garrison.naming.GuardNaming.nameIfUnnamed(guard), "a generated name is set");
        expect(helper, stored(guard).equals(Optional.of(female)), "the generated name did not replace the pick: " + stored(guard));
        helper.succeed();
    }

    private static void genderUnauthorised(GameTestHelper helper) {
        ServerPlayer owner = player(helper, true);
        ServerPlayer stranger = player(helper, false);
        data(helper).registerSettlement(SettlementKind.BOARD, helper.getLevel().dimension(), helper.absolutePos(new BlockPos(2, 1, 2)));
        Guard guard = guard(helper, commandedBy(owner));
        String before = nameOfGender(io.github.linusx1402.garrison.naming.GuardGender.MALE);
        guard.setCustomName(net.minecraft.network.chat.Component.literal(before));
        io.github.linusx1402.garrison.naming.GuardGenders.of(guard);
        List<CustomPacketPayload> got = new ArrayList<>();
        GarrisonNetwork.intercept(stranger.getUUID(), got::add);
        ServerHandlers.onGuardAction(stranger, new GuardActionPayload(guard.getId(), Optional.empty(),
                new GuardAction.Rename("Mallory", Optional.of(io.github.linusx1402.garrison.naming.GuardGender.FEMALE))));
        expect(helper, stored(guard).equals(Optional.of(io.github.linusx1402.garrison.naming.GuardGender.MALE)), "the stranger changed no gender: " + stored(guard));
        expect(helper, guard.getCustomName().getString().equals(before), "nor the name");
        expect(helper, !got.isEmpty(), "the stranger still gets the refusal");
        expect(helper, got.stream().noneMatch(GuardOrdersViewPayload.class::isInstance), "and gets no orders view");
        helper.succeed();
    }

    private static void genderMigration(GameTestHelper helper) {
        ServerPlayer owner = player(helper, true);
        data(helper).registerSettlement(SettlementKind.BOARD, helper.getLevel().dimension(), helper.absolutePos(new BlockPos(2, 1, 2)));
        Guard guard = guard(helper, commandedBy(owner));
        // An old save: a name, no gender field.
        guard.setCustomName(net.minecraft.network.chat.Component.literal(nameOfGender(io.github.linusx1402.garrison.naming.GuardGender.FEMALE)));
        expect(helper, stored(guard).isEmpty(), "an old guard has nothing stored");
        // A rename that would replace the name settles the gender from the old name first.
        expect(helper, GuardOrders.rename(owner, guard, "Renamed").success(), "the rename works");
        expect(helper, stored(guard).equals(Optional.of(io.github.linusx1402.garrison.naming.GuardGender.FEMALE)),
                "the gender came from the old name: " + stored(guard));
        // The attachment itself round-trips as the saved format, a stored They included.
        var codec = io.github.linusx1402.garrison.naming.GuardGender.CODEC;
        expect(helper, codec.parse(com.mojang.serialization.JsonOps.INSTANCE, codec.encodeStart(com.mojang.serialization.JsonOps.INSTANCE,
                io.github.linusx1402.garrison.naming.GuardGender.NEUTRAL).getOrThrow()).getOrThrow() == io.github.linusx1402.garrison.naming.GuardGender.NEUTRAL, "They survives the codec");
        helper.succeed();
    }

    // ---- L2 -------------------------------------------------------------------------------------------------

    private static void ring(GameTestHelper helper, ServerPlayer player, BlockPos bell) {
        BlockPos abs = helper.absolutePos(bell);
        player.setPos(abs.getX() + 0.5, abs.getY() + 1, abs.getZ() + 0.5);
        if (helper.getLevel().getBlockEntity(abs) instanceof BellBlockEntity entity) entity.shaking = false;
        HandlerEvents.onEntityInteract(new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, abs,
                new BlockHitResult(Vec3.atCenterOf(abs), Direction.UP, abs, false)));
    }

    private static void l2(GameTestHelper helper) {
        BlockPos bell = new BlockPos(3, 1, 3);
        helper.setBlock(bell, Blocks.BELL);
        ServerPlayer hero = player(helper, false);
        hero.addEffect(new MobEffectInstance(MobEffects.HERO_OF_THE_VILLAGE, 600));
        Guard free = guard(helper, GuardDuty.UNASSIGNED);

        ServerPlayer spectator = inLevel(helper, GameType.SPECTATOR);
        spectator.addEffect(new MobEffectInstance(MobEffects.HERO_OF_THE_VILLAGE, 600));
        ring(helper, spectator, bell);
        expect(helper, !free.isFollowing(), "a spectator with Hero cannot call a guard with the bell");
        open(spectator, free);
        expect(helper, !Gates.followPacket(new GuardFollowPacket(free.getId()), context(spectator)), "follow packet: base handler is not run for a spectator");
        expect(helper, !Gates.patrolPacket(new GuardSetPatrolPosPacket(free.getId(), true), context(spectator)), "patrol packet: base handler is not run for a spectator");
        open(hero, free);
        expect(helper, Gates.followPacket(new GuardFollowPacket(free.getId()), context(hero)), "follow packet: the same player in another mode is let through");
        expect(helper, Gates.patrolPacket(new GuardSetPatrolPosPacket(free.getId(), true), context(hero)), "patrol packet: and here too");

        // Dead player, ranked and commanding: refused on every route.
        ServerPlayer dead = player(helper, true);
        Guard own = guard(helper, commandedBy(dead));
        open(dead, own);
        dead.setHealth(0);
        expect(helper, !Gates.followPacket(new GuardFollowPacket(own.getId()), context(dead)) && !own.isFollowing(), "dead sender: follow packet");
        GuardDuty before = duty(own);
        expect(helper, !Gates.patrolPacket(new GuardSetPatrolPosPacket(own.getId(), true), context(dead)) && duty(own).equals(before), "dead sender: patrol packet");
        // The case the isActing line exists for: a dead Hero of the Village at an unclaimed guard (base route).
        ServerPlayer deadHero = player(helper, false);
        deadHero.addEffect(new MobEffectInstance(MobEffects.HERO_OF_THE_VILLAGE, 600));
        Guard unclaimed = guard(helper, GuardDuty.UNASSIGNED);
        open(deadHero, unclaimed);
        deadHero.setHealth(0);
        expect(helper, !Gates.followPacket(new GuardFollowPacket(unclaimed.getId()), context(deadHero)), "dead Hero: follow packet");
        expect(helper, !Gates.patrolPacket(new GuardSetPatrolPosPacket(unclaimed.getId(), true), context(deadHero)), "dead Hero: patrol packet");
        helper.succeed();
    }

    // ---- L3 -------------------------------------------------------------------------------------------------

    /** The territory with one small area, so an area assignment has something to guard. */
    private static Territory withArea(Territory t) {
        return t.withAreas(List.of(new io.github.linusx1402.garrison.model.AreaEntry(UUID.randomUUID(),
                io.github.linusx1402.garrison.model.CircleArea.of(0, 0, 5, -64, 300))));
    }

    /**
     * M3b-S1: no order claims a guard any more. A led guard without an owner is a stray here (no settlement), which takes
     * no orders: every order of a trusted, ranked deputy is refused with {@code order.stray} and the guard stays unowned.
     */
    private static void l3(GameTestHelper helper) {
        ServerPlayer leader = player(helper, true);
        ServerPlayer deputy = player(helper, true);
        trust(helper, leader, deputy);
        for (int order = 0; order < 3; order++) {
            Guard led = guard(helper, GuardDuty.UNASSIGNED.withLeader(Optional.of(leader.getUUID())));
            led.setFollowing(true);
            GuardOrders.Result result = switch (order) {
                case 0 -> GuardOrders.stay(deputy, led);
                case 1 -> GuardOrders.setHome(deputy, led);
                default -> {
                    Settlement s = data(helper).registerSettlement(SettlementKind.BOARD, helper.getLevel().dimension(), helper.absolutePos(BlockPos.ZERO));
                    Territory t = withArea(Territory.create(UUID.randomUUID(), "T", s.id()));
                    data(helper).putTerritory(t);
                    yield GuardOrders.assign(deputy, led, t.id(), GuardRole.AREA, Optional.empty());
                }
            };
            expect(helper, !result.success() && result.refusal().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc
                    && tc.getKey().endsWith("order.stray"), "the deputy's order " + order + " is refused as a stray: " + result.refusal());
            expect(helper, duty(led).commander().isEmpty(), "order " + order + " claims nothing: " + duty(led));
        }
        helper.succeed();
    }

    // ---- L5 -------------------------------------------------------------------------------------------------

    private static void l5(GameTestHelper helper) {
        whenTicking(helper, () -> {
        ServerPlayer commander = player(helper, true);
        BlockPos far = helper.absolutePos(new BlockPos(-400, 1, 0));
        GuardDuty home = commandedBy(commander).withRole(GuardRole.HOME)
                .withHome(Optional.of(GlobalPos.of(helper.getLevel().dimension(), far)));
        // Never followed anyone, but stands more than 160 blocks from home, as after a lead, boat or portal ride.
        Guard moved = guard(helper, home);
        helper.startSequence()
                .thenWaitUntil(() -> expect(helper, DutyState.of(moved).isAway(), "the guard counts as away; ticks=" + moved.tickCount + " pos=" + moved.blockPosition() + " home=" + duty(moved).home() + " alive=" + moved.isAlive()))
                .thenExecute(() -> {
                    expect(helper, duty(moved).home().equals(home.home()), "the commander's home is kept: " + duty(moved));
                    done(helper);
                });
        });
    }

    // ---- L7 -------------------------------------------------------------------------------------------------

    private static void l7(GameTestHelper helper) {
        ServerPlayer commander = player(helper, true);
        UUID renamed = UUID.randomUUID();
        UUID newOwner = UUID.randomUUID();
        // X was "Bob", renamed the account and has not logged in since; their standing still says "Bob".
        // Now another account carries that name and logs in: the old claim goes away, this account has the name.
        ServerPlayer login = player(helper, false);
        String name = login.getGameProfile().name();
        data(helper).updateStanding(renamed, s -> s.withLastKnownName(name));
        data(helper).updateStanding(login.getUUID(), s -> s.withLastKnownName("Old"));
        NeoForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedInEvent(login));
        expect(helper, data(helper).standing(login.getUUID()).lastKnownName().equals(name),
                "the login event refreshes the name, got " + data(helper).standing(login.getUUID()).lastKnownName());
        expect(helper, data(helper).standing(renamed).lastKnownName().isEmpty(), "the old account lost the name");

        // Two standings with one name (e.g. data from before this fix): refuse, change nothing.
        data(helper).updateStanding(renamed, s -> s.withLastKnownName("Twin_L7"));
        data(helper).updateStanding(newOwner, s -> s.withLastKnownName("Twin_L7"));
        GuardOrders.Result result = TrustService.add(commander, "twin_l7");
        expect(helper, !result.success() && result.refusal() != null, "an ambiguous name is refused");
        expect(helper, data(helper).standing(commander.getUUID()).trusted().isEmpty(), "nobody was trusted");
        helper.succeed();
    }

    // ---- L8 -------------------------------------------------------------------------------------------------

    private static void l8Acting(GameTestHelper helper) {
        Settlement settlement = settlementHere(helper);
        for (boolean spectator : new boolean[]{true, false}) {
            ServerPlayer p = spectator ? mock(helper, GameType.SPECTATOR, true) : player(helper, true);
            Guard own = guard(helper, commandedBy(p));
            Guard free = guard(helper, GuardDuty.UNASSIGNED);
            Territory t = Territory.create(UUID.randomUUID(), "T", settlement.id());
            data(helper).putTerritory(t);
            if (!spectator) p.setHealth(0);
            String who = spectator ? "spectator" : "dead player";
            GuardDuty before = duty(own);
            expect(helper, !GuardOrders.follow(p, own).success() && !GuardOrders.stay(p, own).success()
                    && !GuardOrders.setHome(p, own).success() && !GuardOrders.stay(p, free).success()
                    && !GuardOrders.release(p, own).success()
                    && !GuardOrders.assign(p, own, t.id(), GuardRole.AREA, Optional.empty()).success(), who + ": orders are refused");
            expect(helper, duty(own).equals(before) && duty(free).equals(GuardDuty.UNASSIGNED) && !own.isFollowing(), who + ": guards unchanged");
            expect(helper, !TerritoryService.create(p, settlement, "New").result().success(), who + ": no territory creation");
            expect(helper, !TrustService.add(p, "nobody").success() && !TrustService.remove(p, UUID.randomUUID()).success(), who + ": no trust changes");
            expect(helper, !Authority.mayEditTerritory(p, t), who + ": no territory editing");
            expect(helper, !ServerHandlers.admit(p), who + ": the handlers ignore them");
        }
        helper.succeed();
    }

    /** M3b-S1: authority comes from the stored owner only; a leader gives none, online or not. */
    private static void l8Leader(GameTestHelper helper) {
        ServerPlayer leader = player(helper, true);
        ServerPlayer rival = player(helper, true);
        Guard led = guard(helper, GuardDuty.UNASSIGNED.withLeader(Optional.of(leader.getUUID())));
        led.setFollowing(true);
        expect(helper, Authority.allowed(leader, led) == 0 && Authority.allowed(rival, led) == 0,
                "a led guard without an owner (a stray) takes orders from nobody, not even its online leader");

        // The stored owner decides, whoever leads the guard.
        Guard owned = guard(helper, commandedBy(rival).withLeader(Optional.of(leader.getUUID())));
        owned.setFollowing(true);
        expect(helper, Authority.allowed(rival, owned) == (io.github.linusx1402.garrison.rules.CommandPolicy.SIMPLE_ORDERS | io.github.linusx1402.garrison.rules.CommandPolicy.FULL_ORDERS), "the owner gives every order (M4-S2: camp included)");
        expect(helper, Authority.allowed(leader, owned) == 0, "the untrusted leader gives none");
        helper.succeed();
    }

    private static void l8Transitive(GameTestHelper helper) {
        ServerPlayer a = player(helper, true);
        ServerPlayer b = player(helper, true);
        ServerPlayer c = player(helper, true);
        trust(helper, a, b);
        trust(helper, b, c);
        Guard guard = guard(helper, commandedBy(a));
        expect(helper, Authority.mayCommand(b, guard, CommandKind.FULL), "B is trusted by A");
        expect(helper, !Authority.mayCommand(c, guard, CommandKind.SIMPLE) && !Authority.mayCommand(c, guard, CommandKind.FULL),
                "C is trusted by B only, which gives nothing over A's guard");
        data(helper).updateStanding(a.getUUID(), s -> s.withTrusted(b.getUUID(), false));
        expect(helper, !GuardOrders.stay(b, guard).success() && !GuardOrders.release(b, guard).success(),
                "after A removes B, B's orders are refused");
        helper.succeed();
    }

    private static void l8Reach(GameTestHelper helper) {
        ServerPlayer p = player(helper, true);
        Settlement settlement = data(helper).registerSettlement(SettlementKind.BOARD, helper.getLevel().dimension(), helper.absolutePos(new BlockPos(2, 1, 2)));
        expect(helper, data(helper).access(settlement.id()).owner().isEmpty(), "the settlement is this test's own, without an owner");
        Territory t = withArea(Territory.create(UUID.randomUUID(), "T", settlement.id()));
        data(helper).putTerritory(t);
        p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ORDERS_SCROLL.get()));
        p.getMainHandItem().set(ModDataComponents.ACTIVE_TERRITORY.get(), t.id());
        // M3b-S3: only members are assigned, so the player's own guard is an owned member of the settlement.
        GuardDuty owned = commandedBy(p).withMembership(io.github.linusx1402.garrison.model.Membership.NONE.joined(settlement.id(), 1L));
        Guard guard = guard(helper, owned);
        Vec3 spot = guard.position();
        p.setPos(spot.x + 33, spot.y, spot.z);
        OrdersActionPayload assign = new OrdersActionPayload(t.id(), new OrdersAction.AssignArea(guard.getUUID()));
        ServerHandlers.onOrdersAction(p, assign);
        expect(helper, duty(guard).role() == GuardRole.AREA, "orders scroll assign has no range limit (placement order): " + duty(guard));
        p.setPos(spot.x + 9, spot.y, spot.z);
        List<CustomPacketPayload> got = new ArrayList<>();
        GarrisonNetwork.intercept(p.getUUID(), got::add);
        guard.setData(ModAttachments.GUARD_DUTY, owned);
        GuardScreens.open(p, guard);
        expect(helper, !(p.containerMenu instanceof GuardMenu), "the guard screen does not open from 9 blocks");
        p.setPos(spot.x + 5, spot.y, spot.z);
        guard.setData(ModAttachments.GUARD_DUTY, owned);
        ServerHandlers.onOrdersAction(p, assign);
        expect(helper, duty(guard).role() == GuardRole.AREA, "the same orders scroll assign from 5 blocks works: " + duty(guard));
        GuardScreens.open(p, guard);
        expect(helper, p.containerMenu instanceof GuardMenu, "and so does the guard screen");
        helper.succeed();
    }

    private static void l8Operators(GameTestHelper helper) {
        Settlement settlement = settlementHere(helper);
        ServerPlayer owner = player(helper, true);
        Territory t = Territory.create(UUID.randomUUID(), "T", settlement.id());
        data(helper).putTerritory(t);
        ServerPlayer op = player(helper, false);
        var list = helper.getLevel().getServer().getPlayerList();
        // Not PlayerList.op: the test server's default operator level is the lowest one.
        list.getOps().add(new ServerOpListEntry(op.nameAndId(), LevelBasedPermissionSet.OWNER, false));
        boolean control = op.permissions().hasPermission(Permissions.COMMANDS_OWNER);
        boolean create = TerritoryService.create(op, settlement, "Op").result().success();
        boolean edit = Authority.mayEditTerritory(op, t);
        boolean rename = TerritoryService.rename(op, t.id(), "Taken").success();
        boolean delete = TerritoryService.delete(op, t.id()).success();
        // The owner is a name that would be accepted from a commander.
        var trust = TrustService.add(op, owner.getGameProfile().name());
        list.deop(op.nameAndId());
        expect(helper, control, "control: the player has the highest operator level");
        expect(helper, trust.refusal() != null && trust.refusal().getContents() instanceof TranslatableContents c
                && c.getKey().endsWith("trust.no_rank"), "refused for the missing rank: " + trust.refusal());
        expect(helper, !create && !edit && !rename && !delete, "operators get no territory or trust powers without the rank");
        expect(helper, data(helper).territory(t.id()).orElseThrow().name().equals("T"), "the territory is unchanged");
        helper.succeed();
    }

    // ---- follow-up fixes -------------------------------------------------------------------------------------

    private static void m2Save(GameTestHelper helper) {
        var access = helper.getLevel().registryAccess();
        Zombie farmed = helper.spawn(EntityTypes.ZOMBIE, BlockPos.ZERO, EntitySpawnReason.SPAWNER);
        Zombie natural = helper.spawn(EntityTypes.ZOMBIE, BlockPos.ZERO, EntitySpawnReason.NATURAL);
        for (Zombie source : new Zombie[]{farmed, natural}) {
            var out = net.minecraft.world.level.storage.TagValueOutput.createWithContext(net.minecraft.util.ProblemReporter.DISCARDING, access);
            source.saveWithoutId(out);
            Zombie loaded = EntityTypes.ZOMBIE.create(helper.getLevel(), EntitySpawnReason.LOAD);
            loaded.load(net.minecraft.world.level.storage.TagValueInput.create(net.minecraft.util.ProblemReporter.DISCARDING, access, out.buildResult()));
            expect(helper, loaded.getData(ModAttachments.UNEARNED) == (source == farmed),
                    (source == farmed ? "the mark survives save and load" : "an unmarked mob stays unmarked"));
        }
        helper.succeed();
    }

    /** A HOME guard far from its home, and a commander who takes away the trust of its leader. */
    private static void r2(GameTestHelper helper) {
        whenTicking(helper, () -> {
            ServerPlayer commander = player(helper, true);
            ServerPlayer friend = player(helper, true);
            trust(helper, commander, friend);
            BlockPos far = helper.absolutePos(new BlockPos(-400, 1, 0));
            GuardDuty home = commandedBy(commander).withRole(GuardRole.HOME)
                    .withHome(Optional.of(GlobalPos.of(helper.getLevel().dimension(), far)));
            Guard loaded = guard(helper, home);
            Guard stale = guard(helper, home.withLeader(Optional.of(UUID.randomUUID())));
            stale.setFollowing(true);
            // Loaded case: the friend leads it first, so the duty has seen the follow; then trust goes.
            loaded.setFollowing(true);
            loaded.setData(ModAttachments.GUARD_DUTY, home.withLeader(Optional.of(friend.getUUID())));
            helper.startSequence()
                    .thenIdle(30)
                    .thenExecute(() -> expect(helper, TrustService.remove(commander, friend.getUUID()).success(), "trust removed"))
                    .thenWaitUntil(() -> expect(helper, DutyState.of(loaded).isAway() && DutyState.of(stale).isAway(),
                            "both guards count as away, loaded=" + DutyState.of(loaded).isAway() + " stale=" + DutyState.of(stale).isAway()))
                    .thenExecute(() -> {
                        expect(helper, duty(loaded).home().equals(home.home()), "loaded guard keeps the commander's home: " + duty(loaded));
                        expect(helper, duty(stale).home().equals(home.home()), "unloaded guard keeps the commander's home: " + duty(stale));
                        done(helper);
                    });
        });
    }

    /** An away guard that is carried back into range is no longer away. */
    private static void r3(GameTestHelper helper) {
        BlockPos spot = helper.absolutePos(new BlockPos(2, 1, 2));
        BlockPos homePos = spot.offset(200, 0, 0);
        ServerLevel level = helper.getLevel();
        level.setChunkForced(homePos.getX() >> 4, homePos.getZ() >> 4, true);
        ServerPlayer commander = player(helper, true);
        whenTicking(helper, () -> {
            GuardDuty home = commandedBy(commander).withRole(GuardRole.HOME)
                    .withHome(Optional.of(GlobalPos.of(level.dimension(), homePos)));
            Guard guard = guard(helper, home);
            helper.startSequence()
                    .thenWaitUntil(() -> expect(helper, DutyState.of(guard).isAway(), "the guard first counts as away"))
                    .thenExecute(() -> guard.teleportTo(homePos.getX() + 0.5, homePos.getY() + 2, homePos.getZ() + 0.5))
                    .thenWaitUntil(() -> expect(helper, level.isPositionEntityTicking(homePos) && !DutyState.of(guard).isAway(),
                            "brought home, the guard is no longer away"))
                    .thenExecute(() -> {
                        level.setChunkForced(homePos.getX() >> 4, homePos.getZ() >> 4, false);
                        done(helper);
                    });
        });
    }
}
