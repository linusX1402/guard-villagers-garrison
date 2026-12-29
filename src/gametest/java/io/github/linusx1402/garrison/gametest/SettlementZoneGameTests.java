package io.github.linusx1402.garrison.gametest;

import com.mojang.authlib.GameProfile;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.network.GarrisonNetwork;
import io.github.linusx1402.garrison.network.SettlementBannerPayload;
import io.github.linusx1402.garrison.settlement.Memberships;
import io.github.linusx1402.garrison.settlement.Zone;
import io.github.linusx1402.garrison.settlement.SettlementZones;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.gamerules.GameRules;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Settlement zones: the outskirts warning for blacklisted players and the name banner on entering. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class SettlementZoneGameTests {
    private static final int Z = -180_000;

    private SettlementZoneGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "zone_warning_outskirts_then_inside", 400, -90_000, Z, SettlementZoneGameTests::warningAndNoAttack);
        M3aArena.register(event, "zone_no_warning_cases", 300, -92_000, Z, SettlementZoneGameTests::noWarning);
        M3aArena.register(event, "zone_banner_once", 1700, -94_000, Z, SettlementZoneGameTests::bannerOnce);
        M3aArena.register(event, "zone_warning_overlapping_settlements", 200, -96_000, Z, SettlementZoneGameTests::overlapping);
        M3aArena.register(event, "zone_follows_chunks", 100, -97_000, Z, SettlementZoneGameTests::zonesFollowChunks);
        M3aArena.register(event, "zone_shared_padding", 100, -98_000, Z, SettlementZoneGameTests::sharedPadding);
    }

    /** A settlement at the arena origin with 3x3 chunks of land (chunks -1..1 around the centre chunk). */
    private static Settlement settlement(M3aArena a, UUID blacklisted) {
        Settlement s = TestLand.settlement(a.level, SettlementKind.BOARD, a.ground(0, 0), 1);
        a.onRelease(() -> a.data().removeSettlement(s.id()));
        var access = a.data().access(s.id()).withOwner(Optional.of(UUID.randomUUID()));
        if (blacklisted != null) access = access.withBlacklisted(blacklisted);
        a.data().setAccess(s.id(), access);
        return s;
    }

    /** A settlement of one chunk at {@code centre}; radius 1 keeps the old radius lookup from merging it into a neighbour. */
    private static Settlement near(M3aArena a, BlockPos centre) {
        Settlement s = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), centre, 1);
        TestLand.give(a.data(), s, 0);
        return s;
    }

    /** The arena x offset of block {@code dx} in the chunk {@code chunk} counted from the centre chunk (the arena may not be chunk aligned). */
    private static int x(M3aArena a, int chunk, int dx) {
        return chunk * 16 + dx - (a.ground(0, 0).getX() & 15);
    }

    private static ServerPlayer player(M3aArena a, BlockPos pos, UUID id, GameType mode) {
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(id, "Zn" + id.toString().substring(0, 6)), false);
        ServerPlayer player = new ServerPlayer(a.level.getServer(), a.level, cookie.gameProfile(), cookie.clientInformation()) {
            @Override
            public GameType gameMode() {
                return mode;
            }
        };
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        new EmbeddedChannel(connection);
        a.level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setGameMode(mode);
        player.getAbilities().instabuild = mode == GameType.CREATIVE;
        player.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        a.onRelease(() -> a.level.getServer().getPlayerList().remove(player));
        return player;
    }

    private static void pvp(M3aArena a, boolean on) {
        var server = a.level.getServer();
        boolean before = a.level.getGameRules().get(GameRules.PVP);
        a.level.getGameRules().set(GameRules.PVP, on, server);
        a.onRelease(() -> a.level.getGameRules().set(GameRules.PVP, before, server));
    }

    private static void move(ServerPlayer p, M3aArena a, int x) {
        BlockPos pos = a.ground(x, 0);
        p.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
    }

    private static List<String> actionBar(UUID id) {
        List<String> out = new ArrayList<>();
        GarrisonNetwork.interceptActionBar(id, c -> {
            if (c.getContents() instanceof TranslatableContents t) out.add(t.getKey());
        });
        return out;
    }

    private static List<SettlementBannerPayload> banners(UUID id) {
        List<SettlementBannerPayload> out = new ArrayList<>();
        GarrisonNetwork.intercept(id, p -> {
            if (p instanceof SettlementBannerPayload b) out.add(b);
        });
        return out;
    }

    private static void warningAndNoAttack(M3aArena a) {
        UUID id = UUID.randomUUID();
        Settlement s = settlement(a, id);
        var duty = Memberships.joined(GuardDuty.UNASSIGNED.withRole(GuardRole.HOME)
                .withHome(Optional.of(GlobalPos.of(a.level.dimension(), s.center()))), s.id(), 0L);
        Guard guard = a.guard(a.ground(x(a, 3, 8), 6), duty, false);
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        List<String> bar = actionBar(id);
        ServerPlayer p = player(a, a.ground(x(a, 2, 8), 0), id, GameType.SURVIVAL);
        SettlementZones.refresh(a.level.getServer());
        a.check(bar.equals(List.of("message.guardvillagersgarrison.zone.outskirts")), "one outskirts warning in the padding chunk: " + bar);
        SettlementZones.refresh(a.level.getServer());
        a.check(bar.size() == 1, "no repeat right away: " + bar);
        a.later(80, () -> {
            a.check(guard.getTarget() != p, "not attacked in the outskirts");
            move(p, a, x(a, 1, 8));
            SettlementZones.refresh(a.level.getServer());
            a.check(bar.size() == 2 && bar.get(1).equals("message.guardvillagersgarrison.zone.inside"), "inside warning on entering: " + bar);
            a.finish();
        });
    }

    private static void noWarning(M3aArena a) {
        UUID listed = UUID.randomUUID();
        UUID clean = UUID.randomUUID();
        UUID creative = UUID.randomUUID();
        UUID pvpOff = UUID.randomUUID();
        Settlement s = settlement(a, listed);
        a.data().setAccess(s.id(), a.data().access(s.id()).withBlacklisted(creative).withBlacklisted(pvpOff));
        int out = x(a, 2, 8);
        List<String> cleanBar = actionBar(clean);
        List<String> creativeBar = actionBar(creative);
        List<String> pvpBar = actionBar(pvpOff);
        player(a, a.ground(out, 0), clean, GameType.SURVIVAL);
        player(a, a.ground(out, 0), creative, GameType.CREATIVE);
        // PvP off: the game rule is per level, so this player alone cannot show it; check it last, with the rule off.
        SettlementZones.refresh(a.level.getServer());
        a.check(cleanBar.isEmpty(), "not blacklisted: no warning");
        a.check(creativeBar.isEmpty(), "creative: no warning");
        pvp(a, false);
        player(a, a.ground(out, 0), pvpOff, GameType.SURVIVAL);
        SettlementZones.refresh(a.level.getServer());
        a.check(pvpBar.isEmpty(), "PvP off: no warning");
        a.finish();
    }

    private static void bannerOnce(M3aArena a) {
        UUID id = UUID.randomUUID();
        Settlement s = settlement(a, null);
        List<SettlementBannerPayload> got = banners(id);
        int out = x(a, 2, 8);
        int in = x(a, 0, 8);
        ServerPlayer p = player(a, a.ground(out, 0), id, GameType.SURVIVAL);
        SettlementZones.refresh(a.level.getServer());
        a.check(got.isEmpty(), "the outskirts show no banner");
        move(p, a, in);
        SettlementZones.refresh(a.level.getServer());
        SettlementZones.refresh(a.level.getServer());
        a.check(got.size() == 1, "one banner on entering: " + got.size());
        a.check(got.get(0).name().equals(a.data().name(s.id())), "the shown name");
        a.check(got.get(0).kind() == SettlementKind.BOARD && got.get(0).owner().isEmpty(), "kind, and no owner name for an unknown owner");
        move(p, a, out);
        SettlementZones.refresh(a.level.getServer());
        move(p, a, in);
        SettlementZones.refresh(a.level.getServer());
        a.check(got.size() == 1, "no second banner within a minute: " + got.size());
        // The minute counts from leaving, not from the last banner: a long visit does not use it up.
        a.later(1250, () -> {
            move(p, a, out);
            SettlementZones.refresh(a.level.getServer());
            move(p, a, in);
            SettlementZones.refresh(a.level.getServer());
            a.check(got.size() == 1, "no banner after a long visit and a short trip outside: " + got.size());
            a.finish();
        });
    }

    /**
     * Standing inside a friendly settlement does not hide the warning of a hostile neighbour whose padding reaches into it:
     * the friendly land is stretched to chunk 3, which is in the padding of the hostile settlement (chunk 4).
     */
    private static void overlapping(M3aArena a) {
        UUID id = UUID.randomUUID();
        Settlement friendly = settlement(a, null);
        Settlement hostile = near(a, a.ground(x(a, 4, 8), 0));
        a.onRelease(() -> a.data().removeSettlement(hostile.id()));
        a.data().setAccess(hostile.id(), a.data().access(hostile.id()).withOwner(Optional.of(UUID.randomUUID())).withBlacklisted(id));
        var land = a.data().land(friendly.id()).orElseThrow();
        var stretched = new java.util.HashSet<>(land.chunks());
        stretched.add(new net.minecraft.world.level.ChunkPos(2, land.chunks().iterator().next().z()));
        stretched.add(new net.minecraft.world.level.ChunkPos(3, land.chunks().iterator().next().z()));
        a.data().setLand(land.withChunks(stretched));
        List<String> bar = actionBar(id);
        ServerPlayer p = player(a, a.ground(x(a, 3, 8), 0), id, GameType.SURVIVAL);
        SettlementZones.refresh(a.level.getServer());
        a.check(bar.equals(List.of("message.guardvillagersgarrison.zone.outskirts")), "warned inside the friendly settlement: " + bar);
        move(p, a, x(a, 4, 8));
        SettlementZones.refresh(a.level.getServer());
        a.check(bar.size() == 2 && bar.get(1).equals("message.guardvillagersgarrison.zone.inside"),
                "inside the hostile one: " + bar);
        a.finish();
    }

    /** The zone of a spot comes from the chunk alone: own chunk, padding, two chunks away, the chunk edge, height, dimension. */
    private static void zonesFollowChunks(M3aArena a) {
        Settlement s = settlement(a, null);
        var d = a.data();
        var dim = a.level.dimension();
        a.check(d.zoneAt(dim, a.ground(x(a, 0, 3), 0), null) == Zone.INSIDE, "own chunk: inside");
        a.check(d.zoneAt(dim, a.ground(x(a, 2, 5), 0), null) == Zone.OUTSKIRTS, "next chunk: outskirts");
        a.check(d.paddingSettlementAt(dim, a.ground(x(a, 2, 5), 0)).map(Settlement::id).equals(Optional.of(s.id())), "padding owner");
        a.check(d.zoneAt(dim, a.ground(x(a, 3, 5), 0), null) == Zone.NONE, "two chunks away: none");
        a.check(d.zoneAt(dim, a.ground(x(a, 1, 15), 0), null) == Zone.INSIDE, "x = 15: last block of the claim");
        a.check(d.zoneAt(dim, a.ground(x(a, 2, 0), 0), null) == Zone.OUTSKIRTS, "x = 16: first block of the padding");
        BlockPos high = a.ground(x(a, 0, 3), 0).atY(300);
        a.check(d.zoneAt(dim, high, null) == Zone.INSIDE, "height ignored: y = 300");
        a.check(d.settlementAt(dim, high).map(Settlement::id).equals(Optional.of(s.id())), "height ignored for the owner too");
        a.check(d.zoneAt(net.minecraft.world.level.Level.NETHER, a.ground(x(a, 0, 3), 0), null) == Zone.NONE, "another dimension: none");
        a.check(d.settlementAt(net.minecraft.world.level.Level.NETHER, a.ground(x(a, 0, 3), 0)).isEmpty(), "another dimension: no owner");
        a.finish();
    }

    /** Two settlements one chunk apart share the padding chunk between them; the nearer centre wins, a tie goes to the first. */
    private static void sharedPadding(M3aArena a) {
        Settlement first = near(a, a.ground(x(a, 0, 8), 0));
        Settlement second = near(a, a.ground(x(a, 2, 8), 0));
        a.onRelease(() -> {
            a.data().removeSettlement(first.id());
            a.data().removeSettlement(second.id());
        });
        var d = a.data();
        var dim = a.level.dimension();
        a.check(d.settlementAt(dim, a.ground(x(a, 2, 1), 0)).map(Settlement::id).equals(Optional.of(second.id())), "own chunk");
        a.check(d.paddingSettlementAt(dim, a.ground(x(a, 1, 8), 0)).map(Settlement::id).equals(Optional.of(first.id())),
                "tie between the two: the first registered");
        a.check(d.paddingSettlementAt(dim, a.ground(x(a, 3, 8), 0)).map(Settlement::id).equals(Optional.of(second.id())), "outer padding of the second");
        a.check(d.zoneAt(dim, a.ground(x(a, 1, 8), 0), second.id()) == Zone.OUTSKIRTS, "the second one sees it as its outskirts too");
        a.finish();
    }
}
