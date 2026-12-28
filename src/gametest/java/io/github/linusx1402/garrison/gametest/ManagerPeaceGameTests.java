package io.github.linusx1402.garrison.gametest;

import com.mojang.authlib.GameProfile;
import io.github.linusx1402.garrison.ai.ManagerPeace;
import io.github.linusx1402.garrison.ai.Outlaws;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.PlayerStanding;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.settlement.Memberships;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.ai.gossip.GossipType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.gamerules.GameRules;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Decision 20: a guard never targets a player who may command it and manage its gear, even when hit by them. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class ManagerPeaceGameTests {
    private static final int Z = -160_000;

    private ManagerPeaceGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "peace_personal_owner", 200, -130_000, Z, a -> peace(a, (c) -> c.personal(c.id, null)));
        M3aArena.register(event, "peace_trusted_player", 200, -132_000, Z, a -> peace(a, c -> {
            UUID owner = UUID.randomUUID();
            c.personal(owner, null);
            c.standing(c.id, s -> s.withCommander(true));
            c.standing(owner, s -> s.withTrusted(c.id, true));
        }));
        M3aArena.register(event, "peace_settlement_owner", 200, -134_000, Z, a -> peace(a, c -> c.village(c.id, null)));
        M3aArena.register(event, "peace_whitelisted", 200, -136_000, Z, a -> peace(a, c -> c.village(UUID.randomUUID(), c.id)));
        M3aArena.register(event, "peace_commander_unowned_village_fought", 200, -138_000, Z, ManagerPeaceGameTests::commanderOfUnowned);
        M3aArena.register(event, "peace_bad_villager_reputation", 400, -146_000, Z, ManagerPeaceGameTests::badReputation);
        M3aArena.register(event, "peace_outlaw_owner_attacked_by_all", 300, -148_000, Z, ManagerPeaceGameTests::outlawOwner);
        M3aArena.register(event, "peace_outlaw_personal_guard_spares_owner", 200, -150_000, Z, a -> peace(a, c -> {
            c.personal(c.id, null);
            c.standing(c.id, s -> s.withReputation(-150));
        }));
        M3aArena.register(event, "peace_outlaw_ends", 800, -152_000, Z, ManagerPeaceGameTests::outlawEnds);
        M3aArena.register(event, "peace_stranger_still_fought", 200, -140_000, Z, ManagerPeaceGameTests::stranger);
        M3aArena.register(event, "peace_blacklisted_owner_inside", 200, -142_000, Z, ManagerPeaceGameTests::blacklistedOwner);
        M3aArena.register(event, "peace_rights_gained_mid_fight", 300, -144_000, Z, ManagerPeaceGameTests::gainsRights);
    }

    /** One scenario: a guard, a survival player with {@code id}, and the data that decides the player's rights. */
    private static final class Case {
        final M3aArena a;
        final UUID id = UUID.randomUUID();
        Guard guard;
        ServerPlayer player;
        Settlement settlement;

        Case(M3aArena a) {
            this.a = a;
        }

        void standing(UUID who, java.util.function.UnaryOperator<PlayerStanding> change) {
            PlayerStanding before = a.data().standing(who);
            a.data().updateStanding(who, change);
            a.onRelease(() -> a.data().updateStanding(who, s -> before));
        }

        void personal(UUID owner, UUID unused) {
            guard = armed(a, a.ground(0, 0), GuardDuty.UNASSIGNED.withRole(GuardRole.HOME).withCommander(Optional.of(owner)));
        }

        /** A village guard (no personal owner) in a settlement with {@code owner} and {@code white}; null = unowned / none. */
        void village(UUID owner, UUID white) {
            settlement = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.ground(0, 0), 1);
            a.onRelease(() -> a.data().removeSettlement(settlement.id()));
            var access = a.data().access(settlement.id());
            if (owner != null) access = access.withOwner(Optional.of(owner));
            if (white != null) access = access.withWhitelisted(white);
            a.data().setAccess(settlement.id(), access);
            guard = armed(a, a.ground(0, 0), member(a, settlement, null));
        }
    }

    private static GuardDuty member(M3aArena a, Settlement s, UUID commander) {
        GuardDuty duty = GuardDuty.UNASSIGNED.withRole(GuardRole.HOME)
                .withHome(Optional.of(GlobalPos.of(a.level.dimension(), s.center())));
        if (commander != null) duty = duty.withCommander(Optional.of(commander));
        return Memberships.joined(duty, s.id(), 0L);
    }

    private static Guard armed(M3aArena a, BlockPos pos, GuardDuty duty) {
        Guard guard = a.guard(pos, duty, false);
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        return guard;
    }

    private static void pvp(M3aArena a) {
        var server = a.level.getServer();
        boolean before = a.level.getGameRules().get(GameRules.PVP);
        a.level.getGameRules().set(GameRules.PVP, true, server);
        a.onRelease(() -> a.level.getGameRules().set(GameRules.PVP, before, server));
    }

    private static ServerPlayer survival(M3aArena a, BlockPos pos, UUID id) {
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(id, "Mp" + id.toString().substring(0, 6)), false);
        ServerPlayer player = new ServerPlayer(a.level.getServer(), a.level, cookie.gameProfile(), cookie.clientInformation()) {
            @Override
            public GameType gameMode() {
                return GameType.SURVIVAL;
            }
        };
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        a.level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(GameType.SURVIVAL);
        player.getAbilities().instabuild = false;
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        a.onRelease(() -> a.level.getServer().getPlayerList().remove(player));
        return player;
    }

    private static void hit(M3aArena a, Guard guard, ServerPlayer p) {
        guard.hurtServer(a.level, a.level.damageSources().playerAttack(p), 1.0F);
    }

    private static void peace(M3aArena a, Consumer<Case> setup) {
        Case c = new Case(a);
        pvp(a);
        setup.accept(c);
        c.player = survival(a, a.ground(3, 0), c.id);
        a.later(20, () -> hit(a, c.guard, c.player));
        a.later(100, () -> {
            a.check(c.guard.getTarget() != c.player, "a player who commands the guard is not targeted after hitting it");
            a.finish();
        });
    }

    private static void stranger(M3aArena a) {
        Case c = new Case(a);
        pvp(a);
        c.village(UUID.randomUUID(), null);
        c.player = survival(a, a.ground(3, 0), c.id);
        a.later(20, () -> hit(a, c.guard, c.player));
        a.later(60, () -> {
            a.check(c.guard.getTarget() == c.player, "a stranger who hits a guard is still fought back");
            a.finish();
        });
    }

    private static void blacklistedOwner(M3aArena a) {
        Case c = new Case(a);
        pvp(a);
        c.village(UUID.randomUUID(), null);
        a.data().setAccess(c.settlement.id(), a.data().access(c.settlement.id()).withBlacklisted(c.id));
        c.guard.setData(io.github.linusx1402.garrison.registry.ModAttachments.GUARD_DUTY, member(a, c.settlement, c.id));
        c.player = survival(a, a.ground(3, 0), c.id);
        a.later(20, () -> hit(a, c.guard, c.player));
        a.later(60, () -> {
            a.check(c.guard.getTarget() == c.player, "a blacklisted player inside is still targeted by the guard they moved in");
            a.finish();
        });
    }

    private static void gainsRights(M3aArena a) {
        Case c = new Case(a);
        pvp(a);
        c.village(UUID.randomUUID(), null);
        c.player = survival(a, a.ground(3, 0), c.id);
        a.later(20, () -> hit(a, c.guard, c.player));
        a.later(60, () -> {
            a.check(c.guard.getTarget() == c.player, "targeted before getting the rights");
            a.data().setAccess(c.settlement.id(), a.data().access(c.settlement.id()).withWhitelisted(c.id));
            a.later(100, () -> {
                a.check(c.guard.getTarget() != c.player, "the target is dropped once the player gets the rights");
                a.finish();
            });
        });
    }

    /** Nobody manages the gear of an unowned settlement's village guards, so the rank alone does not stop them. */
    private static void commanderOfUnowned(M3aArena a) {
        Case c = new Case(a);
        pvp(a);
        c.village(null, null);
        c.standing(c.id, s -> s.withCommander(true));
        c.player = survival(a, a.ground(3, 0), c.id);
        a.later(20, () -> hit(a, c.guard, c.player));
        a.later(60, () -> {
            a.check(c.guard.getTarget() == c.player, "a village guard of an unowned settlement fights a commander back");
            a.finish();
        });
    }

    /** The base goal against players the villagers hate must not keep the guard from fighting monsters. */
    private static void badReputation(M3aArena a) {
        Case c = new Case(a);
        c.village(c.id, null);
        c.player = survival(a, a.ground(3, 0), c.id);
        Villager villager = EntityTypes.VILLAGER.create(a.level, EntitySpawnReason.COMMAND);
        villager.setNoAi(true);
        BlockPos at = a.ground(-3, 0);
        villager.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        a.track(villager);
        a.level.addFreshEntity(villager);
        villager.getGossips().add(c.id, GossipType.MAJOR_NEGATIVE, 100);
        a.check(villager.getPlayerReputation(c.player) <= -100, "the villager hates the player: " + villager.getPlayerReputation(c.player));
        a.later(40, () -> {
            a.check(c.guard.getTarget() == null, "the owner is not attacked for a bad reputation");
            Zombie zombie = EntityTypes.ZOMBIE.create(a.level, EntitySpawnReason.COMMAND);
            zombie.setNoAi(true);
            zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            BlockPos z = a.ground(0, 7);
            zombie.setPos(z.getX() + 0.5, z.getY(), z.getZ() + 0.5);
            a.track(zombie);
            a.level.addFreshEntity(zombie);
            a.later(100, () -> {
                a.check(c.guard.getTarget() == zombie || !zombie.isAlive(), "the guard still fights monsters, target " + c.guard.getTarget());
                a.finish();
            });
        });
    }

    /** At very bad reputation one hit turns the settlement's guards nearby on its own owner, also without PvP. */
    private static void outlawOwner(M3aArena a) {
        Case c = new Case(a);
        c.village(c.id, null);
        c.standing(c.id, s -> s.withReputation(-46)); // the hit itself costs 5 and crosses the line
        Guard other = armed(a, a.ground(0, 5), member(a, c.settlement, null));
        c.player = survival(a, a.ground(5, 0), c.id);
        a.later(30, () -> {
            a.check(c.guard.getTarget() == null && other.getTarget() == null, "a bad reputation alone does nothing");
            a.level.getGameRules().set(GameRules.PVP, false, a.level.getServer());
            a.onRelease(() -> a.level.getGameRules().set(GameRules.PVP, true, a.level.getServer()));
            hit(a, c.guard, c.player);
            a.later(30, () -> {
                a.check(c.guard.getTarget() == c.player, "the guard that was hit fights back");
                a.check(other.getTarget() == c.player, "and so does the other guard of the settlement");
                a.finish();
            });
        });
    }

    private static void outlawEnds(M3aArena a) {
        Case c = new Case(a);
        c.village(c.id, null);
        c.guard.setNoAi(true); // it must not kill the player: a death ends the hostility at once
        c.standing(c.id, s -> s.withReputation(-150));
        c.player = survival(a, a.ground(5, 0), c.id);
        a.check(ManagerPeace.protects(c.guard, c.player), "the owner is protected before the hit");
        a.later(20, () -> {
            hit(a, c.guard, c.player);
            a.check(!ManagerPeace.protects(c.guard, c.player), "not after it");
            a.later(Outlaws.TICKS + 5, () -> {
                a.check(ManagerPeace.protects(c.guard, c.player), "protected again when the time is over");
                a.finish();
            });
        });
    }
}
