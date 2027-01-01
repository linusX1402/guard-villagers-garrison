package io.github.linusx1402.garrison.gametest;

import com.mojang.authlib.GameProfile;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.settlement.Memberships;
import io.github.linusx1402.garrison.settlement.Zone;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Multiplayer blacklist combat (M4-S1): settlement guards attack a blacklisted player on sight inside the radius. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class BlacklistGameTests {
    private static final int Z = -160_000;

    private BlacklistGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "blacklist_attacks_and_chase_limit", 400, -90_000, Z, BlacklistGameTests::attacksAndChaseLimit);
        M3aArena.register(event, "blacklist_stops_outside_radius", 400, -92_000, Z, BlacklistGameTests::stopsOutsideRadius);
        M3aArena.register(event, "blacklist_pvp_off", 300, -94_000, Z, BlacklistGameTests::pvpOff);
        M3aArena.register(event, "blacklist_creative_and_spectator", 300, -96_000, Z, BlacklistGameTests::creativeAndSpectator);
        M3aArena.register(event, "blacklist_personal_stray_other_settlement", 300, -98_000, Z, BlacklistGameTests::neverThese);
        M3aArena.register(event, "blacklist_moved_in_hero_and_owner", 400, -100_000, Z, BlacklistGameTests::movedInHeroOwner);
        M3aArena.register(event, "blacklist_retaliation_pvp_off", 300, -102_000, Z, BlacklistGameTests::retaliationPvpOff);
        M3aArena.register(event, "blacklist_damage_sword", 400, -104_000, Z, a -> damage(a, new ItemStack(Items.IRON_SWORD), 5));
        M3aArena.register(event, "blacklist_damage_crossbow", 400, -106_000, Z, a -> damage(a, charged(), 9));
        M3aArena.register(event, "blacklist_damage_spear", 400, -108_000, Z, a -> damage(a, new ItemStack(Items.IRON_SPEAR), 5));
        M3aArena.register(event, "blacklist_follower_stops", 300, -110_000, Z, BlacklistGameTests::followerStops);
        M3aArena.register(event, "blacklist_hidden_target_forgotten", 400, -112_000, Z, BlacklistGameTests::hiddenTargetForgotten);
        M3aArena.register(event, "blacklist_stops_mid_fight", 500, -114_000, Z, BlacklistGameTests::stopsMidFight);
        M3aArena.register(event, "blacklist_stops_just_outside_radius", 300, -116_000, Z, BlacklistGameTests::stopsJustOutsideRadius);
        M3aArena.register(event, "blacklist_needs_sight", 700, -118_000, Z, BlacklistGameTests::needsSight);
    }

    // ---- helpers --------------------------------------------------------------------------------------------

    private static Settlement settlement(M3aArena a, BlockPos centre, UUID owner, UUID blacklisted) {
        Settlement s = TestLand.settlement(a.level, SettlementKind.BOARD, centre, 4);
        a.onRelease(() -> a.data().removeSettlement(s.id()));
        var access = a.data().access(s.id()).withOwner(Optional.of(owner));
        if (blacklisted != null) access = access.withBlacklisted(blacklisted);
        a.data().setAccess(s.id(), access);
        return s;
    }

    private static GuardDuty memberDuty(M3aArena a, Settlement s) {
        return Memberships.joined(GuardDuty.UNASSIGNED.withRole(GuardRole.HOME)
                .withHome(Optional.of(GlobalPos.of(a.level.dimension(), s.center()))), s.id(), 0L);
    }

    private static Guard armedGuard(M3aArena a, BlockPos pos, GuardDuty duty, ItemStack weapon) {
        Guard guard = a.guard(pos, duty, false);
        guard.setItemSlot(EquipmentSlot.MAINHAND, weapon);
        return guard;
    }

    private static ItemStack charged() {
        ItemStack crossbow = new ItemStack(Items.CROSSBOW);
        crossbow.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.of(new net.minecraft.world.item.ItemStackTemplate(Items.ARROW)));
        return crossbow;
    }

    /** A survival player in the arena's level; the framework's in-level mock is always creative. */
    private static ServerPlayer survival(M3aArena a, BlockPos pos, UUID id, GameType mode) {
        return survival(a, pos, id, () -> mode);
    }

    private static ServerPlayer survival(M3aArena a, BlockPos pos, UUID id, Supplier<GameType> mode) {
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(id, "Bl" + id.toString().substring(0, 6)), false);
        ServerPlayer player = new ServerPlayer(a.level.getServer(), a.level, cookie.gameProfile(), cookie.clientInformation()) {
            @Override
            public GameType gameMode() {
                return mode.get();
            }
        };
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        a.level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(mode.get());
        player.getAbilities().instabuild = mode.get() == GameType.CREATIVE;
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        a.onRelease(() -> a.level.getServer().getPlayerList().remove(player));
        return player;
    }

    /** Calls {@code then} once {@code cond} holds; fails the test (and cleans up) after {@code max} ticks. */
    private static void until(M3aArena a, BooleanSupplier cond, String what, int max, Runnable then) {
        if (cond.getAsBoolean()) {
            then.run();
            return;
        }
        a.check(max > 0, "timed out: " + what);
        a.later(2, () -> until(a, cond, what, max - 2, then));
    }

    private static void pvp(M3aArena a, boolean on) {
        var server = a.level.getServer();
        boolean before = a.level.getGameRules().get(GameRules.PVP);
        a.level.getGameRules().set(GameRules.PVP, on, server);
        a.onRelease(() -> a.level.getGameRules().set(GameRules.PVP, before, server));
    }

    private static boolean targets(Guard guard, ServerPlayer p) {
        return guard.getTarget() == p;
    }

    // ---- tests ----------------------------------------------------------------------------------------------

    /** A guard with a home of its own keeps to the chase limit; one that roams the settlement may attack on all its land. */
    private static void attacksAndChaseLimit(M3aArena a) {
        int far = GarrisonConfig.HOME_RADIUS.get() + (int) GarrisonConfig.CHASE_HOME.get().doubleValue() + 20;
        a.forceThen(a.ground(far, 0), () -> chaseLimit(a, far)); // unloaded, the player would fall out of sight
    }

    private static void chaseLimit(M3aArena a, int far) {
        UUID id = UUID.randomUUID();
        Settlement s = settlement(a, a.ground(0, 0), UUID.randomUUID(), id);
        TestLand.give(a.data(), s, 6); // reaches past the chase limit wherever the arena lies on the chunk grid
        a.check(a.level.getDifficulty() != Difficulty.PEACEFUL, "difficulty is not peaceful");
        var ownHome = memberDuty(a, s).withHome(Optional.of(GlobalPos.of(a.level.dimension(), a.ground(2, 0))));
        Guard guard = armedGuard(a, a.ground(0, 0), ownHome, new ItemStack(Items.IRON_SWORD));
        ServerPlayer p = survival(a, a.ground(far, 0), id, GameType.SURVIVAL);
        a.check(a.data().zoneAt(a.level.dimension(), p.blockPosition(), s.id()) == Zone.INSIDE, "the chase limit is inside the claimed chunks");
        a.later(60, () -> {
            a.check(guard.hasLineOfSight(p), "the guard sees the player");
            a.check(guard.getTarget() == null, "in a claimed chunk but beyond the home chase limit: no target");
            p.setPos(guard.getX() + 6, guard.getY(), guard.getZ());
            until(a, () -> targets(guard, p), "attack on sight", 60, a::finish);
        });
    }

    private static void stopsOutsideRadius(M3aArena a) {
        UUID id = UUID.randomUUID();
        Settlement s = settlement(a, a.ground(0, 0), UUID.randomUUID(), id);
        Guard guard = armedGuard(a, a.ground(0, 0), memberDuty(a, s), new ItemStack(Items.IRON_SWORD));
        ServerPlayer p = survival(a, a.ground(6, 0), id, GameType.SURVIVAL);
        until(a, () -> targets(guard, p), "attack on sight", 100, () -> {
            p.setPos(guard.getX() + 6 * 16, guard.getY(), guard.getZ());
            a.later(40, () -> {
                a.check(guard.getTarget() == null, "target dropped outside the claimed chunks");
                a.later(40, () -> {
                    a.check(guard.getTarget() == null, "still no target many ticks later");
                    a.finish();
                });
            });
        });
    }

    private static void pvpOff(M3aArena a) {
        UUID id = UUID.randomUUID();
        Settlement s = settlement(a, a.ground(0, 0), UUID.randomUUID(), id);
        pvp(a, false);
        Guard guard = armedGuard(a, a.ground(0, 0), memberDuty(a, s), new ItemStack(Items.IRON_SWORD));
        ServerPlayer p = survival(a, a.ground(6, 0), id, GameType.SURVIVAL);
        a.later(80, () -> {
            a.check(guard.getTarget() == null, "PvP off: no attack on sight");
            a.finish();
        });
    }

    private static void creativeAndSpectator(M3aArena a) {
        UUID creative = UUID.randomUUID();
        UUID spectator = UUID.randomUUID();
        Settlement s = settlement(a, a.ground(0, 0), UUID.randomUUID(), creative);
        a.data().setAccess(s.id(), a.data().access(s.id()).withBlacklisted(spectator));
        Guard guard = armedGuard(a, a.ground(0, 0), memberDuty(a, s), new ItemStack(Items.IRON_SWORD));
        ServerPlayer c = survival(a, a.ground(6, 0), creative, GameType.CREATIVE);
        ServerPlayer sp = survival(a, a.ground(-6, 0), spectator, GameType.SPECTATOR);
        a.later(80, () -> {
            a.check(guard.getTarget() == null, "creative and spectator players are never attacked");
            a.finish();
        });
    }

    private static void neverThese(M3aArena a) {
        UUID id = UUID.randomUUID();
        Settlement s = settlement(a, a.ground(0, 0), UUID.randomUUID(), id);
        Settlement other = settlement(a, a.ground(600, 600), UUID.randomUUID(), null);
        Guard personal = armedGuard(a, a.ground(2, 0), GuardDuty.UNASSIGNED.withCommander(Optional.of(UUID.randomUUID())), new ItemStack(Items.IRON_SWORD));
        Guard stray = armedGuard(a, a.ground(-2, 0), GuardDuty.UNASSIGNED, new ItemStack(Items.IRON_SWORD));
        Guard foreign = armedGuard(a, a.ground(0, 2), memberDuty(a, other), new ItemStack(Items.IRON_SWORD));
        ServerPlayer p = survival(a, a.ground(6, 0), id, GameType.SURVIVAL);
        a.later(80, () -> {
            a.check(personal.getTarget() == null, "a personal guard ignores the blacklist");
            a.check(stray.getTarget() == null, "a stray ignores the blacklist");
            a.check(foreign.getTarget() == null, "a guard of another settlement ignores it");
            a.finish();
        });
    }

    private static void movedInHeroOwner(M3aArena a) {
        UUID id = UUID.randomUUID();
        Settlement s = settlement(a, a.ground(0, 0), UUID.randomUUID(), id);
        // The blacklisted player's own guard, moved in (commander = that player), also converted by them (base owner).
        Guard guard = armedGuard(a, a.ground(0, 0), memberDuty(a, s).withCommander(Optional.of(id)), new ItemStack(Items.IRON_SWORD));
        guard.setOwnerId(id);
        ServerPlayer p = survival(a, a.ground(6, 0), id, GameType.SURVIVAL);
        p.addEffect(new MobEffectInstance(MobEffects.HERO_OF_THE_VILLAGE, 2000, 0));
        until(a, () -> targets(guard, p), "moved-in guard attacks its own player, hero and base owner included", 120, a::finish);
    }

    private static void retaliationPvpOff(M3aArena a) {
        UUID id = UUID.randomUUID();
        Settlement s = settlement(a, a.ground(0, 0), UUID.randomUUID(), id);
        pvp(a, false);
        Guard guard = armedGuard(a, a.ground(0, 0), memberDuty(a, s), new ItemStack(Items.IRON_SWORD));
        ServerPlayer p = survival(a, a.ground(4, 0), id, GameType.SURVIVAL);
        a.later(20, () -> {
            a.check(guard.getTarget() == null, "PvP off: no target before being hit");
            guard.hurtServer(a.level, a.level.damageSources().playerAttack(p), 1.0F);
            until(a, () -> targets(guard, p), "a guard hit by a blacklisted player still fights back with PvP off", 40, () -> {
                a.later(60, () -> {
                    a.check(targets(guard, p), "retaliation target is not dropped by the blacklist goal (PvP off)");
                    a.finish();
                });
            });
        });
    }

    private static void damage(M3aArena a, ItemStack weapon, int distance) {
        UUID id = UUID.randomUUID();
        Settlement s = settlement(a, a.ground(0, 0), UUID.randomUUID(), id);
        Guard guard = armedGuard(a, a.ground(0, 0), memberDuty(a, s), weapon);
        ServerPlayer p = survival(a, a.ground(distance, 0), id, GameType.SURVIVAL);
        float before = p.getHealth();
        until(a, () -> p.getHealth() < before, "the guard really damages the player", 300, a::finish);
    }

    private static void followerStops(M3aArena a) {
        UUID id = UUID.randomUUID();
        Settlement s = settlement(a, a.ground(0, 0), UUID.randomUUID(), id);
        Guard member = armedGuard(a, a.ground(0, 0), memberDuty(a, s).withLeader(Optional.of(id)), new ItemStack(Items.IRON_SWORD));
        member.setFollowing(true);
        Guard personal = armedGuard(a, a.ground(3, 0), GuardDuty.UNASSIGNED.withLeader(Optional.of(id)), new ItemStack(Items.IRON_SWORD));
        personal.setFollowing(true);
        ServerPlayer p = survival(a, a.ground(6, 0), id, GameType.SURVIVAL);
        until(a, () -> !member.isFollowing(), "a member that follows the blacklisted player stops", 120, () -> {
            a.check(M3aArena.duty(member).leader().isEmpty(), "its leader is cleared");
            a.check(personal.isFollowing(), "a personal guard keeps following");
            a.finish();
        });
    }

    /** A target the game hides for a while (creative) must not survive as a leftover once the rule has ended. */
    private static void hiddenTargetForgotten(M3aArena a) {
        UUID id = UUID.randomUUID();
        Settlement s = settlement(a, a.ground(0, 0), UUID.randomUUID(), id);
        Guard guard = armedGuard(a, a.ground(0, 0), memberDuty(a, s), new ItemStack(Items.IRON_SWORD));
        GameType[] mode = {GameType.SURVIVAL};
        ServerPlayer p = survival(a, a.ground(8, 0), id, () -> mode[0]);
        until(a, () -> targets(guard, p), "attack on sight", 100, () -> {
            mode[0] = GameType.CREATIVE;
            p.getAbilities().instabuild = true;
            a.later(20, () -> {
                a.check(guard.getTarget() == null, "a creative player is no target");
                a.data().setAccess(s.id(), a.data().access(s.id()).without(id));
                mode[0] = GameType.SURVIVAL;
                p.getAbilities().instabuild = false;
                a.later(40, () -> {
                    a.check(guard.getTarget() == null, "back in survival and off the blacklist: no target");
                    a.finish();
                });
            });
        });
    }

    /** Ends a running fight by the PvP rule, then by the blacklist itself. */
    private static void stopsMidFight(M3aArena a) {
        UUID id = UUID.randomUUID();
        Settlement s = settlement(a, a.ground(0, 0), UUID.randomUUID(), id);
        Guard guard = armedGuard(a, a.ground(0, 0), memberDuty(a, s), new ItemStack(Items.IRON_SWORD));
        ServerPlayer p = survival(a, a.ground(8, 0), id, GameType.SURVIVAL);
        until(a, () -> targets(guard, p), "attack on sight", 100, () -> {
            pvp(a, false);
            a.later(20, () -> {
                a.check(guard.getTarget() == null, "PvP switched off ends the fight");
                // Not through pvp(): its cleanup would put back the "off" of a moment ago and leak it into later tests.
                a.level.getGameRules().set(GameRules.PVP, true, a.level.getServer());
                until(a, () -> targets(guard, p), "attack again with PvP on", 100, () -> {
                    a.data().setAccess(s.id(), a.data().access(s.id()).without(id));
                    a.later(20, () -> {
                        a.check(guard.getTarget() == null, "leaving the blacklist ends the fight");
                        a.finish();
                    });
                });
            });
        });
    }

    /** The guard stands near the edge, so only the radius can end the fight, not the chase limit. */
    private static void stopsJustOutsideRadius(M3aArena a) {
        UUID id = UUID.randomUUID();
        // One claimed chunk; guard and player stand in its middle, then the player steps three blocks over its east edge.
        BlockPos o = a.ground(0, 0);
        int dx = (o.getX() & ~15) + 8 - o.getX();
        int dz = (o.getZ() & ~15) + 8 - o.getZ();
        Settlement s = settlement(a, a.ground(dx, dz), UUID.randomUUID(), id);
        TestLand.give(a.data(), s, 0);
        GuardDuty duty = memberDuty(a, s).withHome(Optional.of(GlobalPos.of(a.level.dimension(), a.ground(dx, dz))));
        Guard guard = armedGuard(a, a.ground(dx, dz), duty, new ItemStack(Items.IRON_SWORD));
        ServerPlayer p = survival(a, a.ground(dx + 4, dz), id, GameType.SURVIVAL);
        until(a, () -> targets(guard, p), "attack on sight near the edge", 100, () -> {
            BlockPos out = a.ground(dx + 11, dz);
            p.setPos(out.getX() + 0.5, out.getY(), out.getZ() + 0.5);
            a.later(20, () -> {
                a.check(guard.getTarget() == null, "three blocks outside the claimed chunk: target dropped");
                a.finish();
            });
        });
    }

    /** On sight means seen: a walled-in player is no target, and one who disappears is given up. */
    private static void needsSight(M3aArena a) {
        UUID id = UUID.randomUUID();
        Settlement s = settlement(a, a.ground(0, 0), UUID.randomUUID(), id);
        Guard guard = armedGuard(a, a.ground(0, 0), memberDuty(a, s), new ItemStack(Items.IRON_SWORD));
        BlockPos cell = a.ground(12, 0);
        wallIn(a, cell);
        ServerPlayer p = survival(a, cell, id, GameType.SURVIVAL);
        a.later(60, () -> {
            a.check(guard.getTarget() == null, "a player nobody can see is not attacked");
            p.setPos(guard.getX() + 5, guard.getY(), guard.getZ());
            until(a, () -> targets(guard, p), "attack once seen", 100, () -> {
                p.setPos(cell.getX() + 0.5, cell.getY(), cell.getZ() + 0.5);
                a.later(60, () -> {
                    a.check(targets(guard, p), "still after the player shortly after losing sight");
                    until(a, () -> guard.getTarget() == null, "gives up a player out of sight", 240, a::finish);
                });
            });
        });
    }

    /** A closed stone cell around a standing player; the old blocks come back afterwards. */
    private static void wallIn(M3aArena a, BlockPos feet) {
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-1, -1, -1), feet.offset(1, 2, 1))) {
            if (pos.equals(feet) || pos.equals(feet.above())) continue;
            BlockPos at = pos.immutable();
            BlockState old = a.level.getBlockState(at);
            a.level.setBlockAndUpdate(at, Blocks.STONE.defaultBlockState());
            a.onRelease(() -> a.level.setBlockAndUpdate(at, old));
        }
    }
}
