package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementAccess;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.settlement.Memberships;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Multiplayer expansion (M4-S2): a blacklisted fighter loses no reputation for hurting or killing a guard of that
 * settlement while PvP is on, and the operator commands {@code settlement owner set} and {@code owner clear}.
 */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class BlacklistFightGameTests {
    private static final int Z = -160_000;

    private BlacklistFightGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "blacklist_fight_reputation", 100, -110_000, Z, BlacklistFightGameTests::fightReputation);
        M3aArena.register(event, "blacklist_owner_commands", 100, -112_000, Z, BlacklistFightGameTests::ownerCommands);
    }

    private static Settlement settlement(M3aArena a, BlockPos centre) {
        Settlement s = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), centre, 1);
        a.onRelease(() -> a.data().removeSettlement(s.id()));
        return s;
    }

    private static ServerPlayer survival(M3aArena a, BlockPos near) {
        ServerPlayer p = (ServerPlayer) a.helper.makeMockServerPlayer(GameType.SURVIVAL);
        p.setPos(near.getX() + 0.5, near.getY(), near.getZ() + 0.5);
        return p;
    }

    private static Guard member(M3aArena a, Settlement s, BlockPos pos) {
        return a.guard(pos, Memberships.joined(GuardDuty.UNASSIGNED, s.id(), 0L), true);
    }

    /** Through the game rule, as an operator would; {@code level.isPvpAllowed()} reads it. */
    private static void pvp(M3aArena a, boolean on) {
        a.level.getServer().getCommands().performPrefixedCommand(a.level.getServer().createCommandSourceStack(a.level), "gamerule pvp " + on);
    }

    private static double rep(M3aArena a, ServerPlayer p) {
        return a.data().standing(p.getUUID()).reputation();
    }

    /** Hurts then kills; returns the reputation lost (positive) by {@code p}. */
    private static double lostByHurtAndKill(M3aArena a, ServerPlayer p, Guard guard) {
        double before = rep(a, p);
        guard.hurtServer(a.level, a.level.damageSources().playerAttack(p), 1.0F);
        double afterHurt = rep(a, p);
        guard.die(a.level.damageSources().playerAttack(p));
        return (before - afterHurt) * 1000 + (afterHurt - rep(a, p));
    }

    private static void fightReputation(M3aArena a) {
        Settlement s = settlement(a, a.ground(0, 0));
        UUID owner = UUID.randomUUID();
        ServerPlayer banned = survival(a, a.ground(2, 2));
        ServerPlayer other = survival(a, a.ground(3, 3));
        // Its own player: a crime of one kind counts once per player and tick, and the stray below uses up that of "banned".
        ServerPlayer bannedToo = survival(a, a.ground(4, 4));
        a.data().setAccess(s.id(), SettlementAccess.NONE.withOwner(Optional.of(owner)).withBlacklisted(banned.getUUID())
                .withBlacklisted(bannedToo.getUUID()));
        double hurt = GarrisonConfig.PENALTY_HURT.get();
        double kill = GarrisonConfig.PENALTY_KILL.get();

        // Blacklisted, PvP on: hurting and killing a member guard costs nothing.
        pvp(a, true);
        double lost = lostByHurtAndKill(a, banned, member(a, s, a.ground(1, 0)));
        a.check(lost == 0, "a blacklisted fighter loses nothing with PvP on, lost " + lost);

        // Someone who is not blacklisted pays both penalties.
        double paid = rep(a, other);
        Guard second = member(a, s, a.ground(1, 1));
        second.hurtServer(a.level, a.level.damageSources().playerAttack(other), 1.0F);
        a.check(Math.abs(paid - rep(a, other) - hurt) < 1e-9, "a player who is not blacklisted pays the hurt penalty");
        second.die(a.level.damageSources().playerAttack(other));
        a.check(Math.abs(paid - rep(a, other) - hurt - kill) < 1e-9, "and the kill penalty");

        // A guard that is not a member of the settlement does not count.
        double beforeStray = rep(a, banned);
        Guard stray = a.guard(a.ground(0, 1), GuardDuty.UNASSIGNED, true);
        stray.hurtServer(a.level, a.level.damageSources().playerAttack(banned), 1.0F);
        a.check(Math.abs(beforeStray - rep(a, banned) - hurt) < 1e-9, "a stray is not covered by the blacklist");

        // PvP off: the blacklist changes nothing, so the penalties apply.
        pvp(a, false);
        try {
            double beforeOff = rep(a, bannedToo);
            Guard third = member(a, s, a.ground(1, 2));
            third.hurtServer(a.level, a.level.damageSources().playerAttack(bannedToo), 1.0F);
            a.check(Math.abs(beforeOff - rep(a, bannedToo) - hurt) < 1e-9, "with PvP off a blacklisted fighter pays the hurt penalty");
            third.die(a.level.damageSources().playerAttack(bannedToo));
            a.check(Math.abs(beforeOff - rep(a, bannedToo) - hurt - kill) < 1e-9, "and the kill penalty");
        } finally {
            pvp(a, true);
        }
        a.finish();
    }

    private static void ownerCommands(M3aArena a) {
        BlockPos centre = a.ground(0, 0);
        Settlement s = settlement(a, centre);
        UUID old = UUID.randomUUID();
        UUID white = UUID.randomUUID();
        UUID black = UUID.randomUUID();
        ServerPlayer target = a.helper.makeMockServerPlayerInLevel();
        target.setPos(centre.getX() + 0.5, centre.getY(), centre.getZ() + 0.5);
        a.data().setAccess(s.id(), SettlementAccess.NONE.withOwner(Optional.of(old)).withWhitelisted(white)
                .withWhitelisted(target.getUUID()).withBlacklisted(black));
        // Mock players share one name, so a position selector is the only way to address exactly one.
        String who = String.format(java.util.Locale.ROOT, "@a[x=%.2f,y=%.2f,z=%.2f,distance=..0.5,limit=1]", target.getX(), target.getY(), target.getZ());
        String at = centre.getX() + " " + centre.getY() + " " + centre.getZ();
        var commands = a.level.getServer().getCommands();
        var op = a.level.getServer().createCommandSourceStack(a.level);

        commands.performPrefixedCommand(op, "garrison settlement owner set " + who + " " + at);
        SettlementAccess set = a.data().access(s.id());
        a.check(set.owner().equals(Optional.of(target.getUUID())), "set: the player owns it, owner " + set.owner());
        a.check(!set.whitelist().contains(target.getUUID()) && set.whitelist().contains(white) && set.whitelist().contains(old) == false,
                "set: the new owner left the whitelist, the rest stays: " + set.whitelist());
        a.check(set.blacklist().contains(black), "set: the blacklist stays");

        commands.performPrefixedCommand(op, "garrison settlement owner clear " + at);
        a.check(a.data().access(s.id()).equals(SettlementAccess.NONE), "clear: no owner and both lists empty: " + a.data().access(s.id()));
        a.finish();
    }
}
