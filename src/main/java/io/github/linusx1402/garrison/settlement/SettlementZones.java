package io.github.linusx1402.garrison.settlement;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.ShapeReach;
import io.github.linusx1402.garrison.network.GarrisonNetwork;
import io.github.linusx1402.garrison.network.SettlementBannerPayload;
import io.github.linusx1402.garrison.network.SnapshotFactory;
import io.github.linusx1402.garrison.rules.SettlementRule;
import io.github.linusx1402.garrison.settlement.ZoneLogic.Candidate;
import io.github.linusx1402.garrison.settlement.ZoneLogic.Found;
import io.github.linusx1402.garrison.settlement.ZoneLogic.Zone;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Tells each player twice a second which registered settlement they stand in: INSIDE (within the settlement radius), in its
 * OUTSKIRTS (up to the shape reach) or neither. Entering the inside shows the name banner; a blacklisted player in the
 * outskirts or inside gets a warning. The rules are in {@link ZoneLogic}.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class SettlementZones {
    private static final int CHECK_INTERVAL = 10;

    /** What the tracker remembers of one player. */
    private static final class State {
        UUID settlement;
        Zone zone = Zone.NONE;
        /** The settlement that blacklists the player, tracked apart from the shown one: they may overlap. */
        UUID hostile;
        Zone hostileZone = Zone.NONE;
        long lastWarn = Long.MIN_VALUE / 2;
        /** When the player left the inside of a settlement; the entry goes when they enter it again. */
        final Map<UUID, Long> left = new HashMap<>();
    }

    private static final Map<UUID, State> STATES = new HashMap<>();

    private SettlementZones() {}

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % CHECK_INTERVAL == 0) refresh(event.getServer());
    }

    public static void refresh(MinecraftServer server) {
        long now = server.getTickCount();
        GarrisonData data = GarrisonData.get(server);
        for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
            check(server, data, player, now);
        }
    }

    private static void check(MinecraftServer server, GarrisonData data, ServerPlayer player, long now) {
        State state = STATES.computeIfAbsent(player.getUUID(), k -> new State());
        ServerLevel level = player.level();
        int radius = GarrisonConfig.SETTLEMENT_RADIUS.get();
        List<Candidate<Settlement>> candidates = new ArrayList<>();
        for (Settlement s : data.settlements()) {
            if (!s.dimension().equals(level.dimension())) continue;
            candidates.add(new Candidate<>(s, s.horizontalDistance(player.blockPosition()), radius, ShapeReach.of(s)));
        }
        Found<Settlement> found = ZoneLogic.find(candidates);
        Zone zone = found == null ? Zone.NONE : found.zone();
        UUID id = found == null ? null : found.id().id();
        boolean enteredInside = zone == Zone.INSIDE && !(state.zone == Zone.INSIDE && id.equals(state.settlement));
        boolean leftInside = state.zone == Zone.INSIDE && !(zone == Zone.INSIDE && state.settlement.equals(id));
        if (leftInside) state.left.put(state.settlement, now);
        state.zone = zone;
        state.settlement = id;

        if (enteredInside && ZoneLogic.bannerAllowed(state.left, id, now) && player.gameMode() != GameType.SPECTATOR) {
            GarrisonNetwork.send(player, new SettlementBannerPayload(data.name(id), found.id().kind(), SnapshotFactory.ownerNameOf(server, data, id)));
        }
        warn(data, level, player, state, candidates, now);
    }

    /**
     * Looks only at settlements that blacklist the player: the settlement shown above may be another one that overlaps it, and
     * the guards of the hostile one attack all the same.
     */
    private static void warn(GarrisonData data, ServerLevel level, ServerPlayer player, State state,
                             List<Candidate<Settlement>> candidates, long now) {
        Found<Settlement> hostile = ZoneLogic.find(candidates.stream().filter(c -> wanted(data, level, player, c.id().id())).toList());
        Zone zone = hostile == null ? Zone.NONE : hostile.zone();
        UUID id = hostile == null ? null : hostile.id().id();
        boolean entered = zone != Zone.NONE && (zone != state.hostileZone || !id.equals(state.hostile));
        state.hostileZone = zone;
        state.hostile = id;
        if (hostile == null) return;
        if (zone == Zone.INSIDE) {
            if (entered) GarrisonNetwork.actionBar(player, warning("inside", data.name(id)));
        } else if (ZoneLogic.warnNow(entered, now, state.lastWarn)) {
            state.lastWarn = now;
            GarrisonNetwork.actionBar(player, warning("outskirts", data.name(id)));
        }
    }

    /** A blacklisted survival or adventure player with PvP on: the guards of that settlement will attack them. */
    private static boolean wanted(GarrisonData data, ServerLevel level, ServerPlayer player, UUID settlement) {
        GameType mode = player.gameMode();
        return (mode == GameType.SURVIVAL || mode == GameType.ADVENTURE) && level.isPvpAllowed()
                && SettlementRule.blacklisted(data.access(settlement), player.getUUID());
    }

    private static Component warning(String kind, String name) {
        return Component.translatable("message.guardvillagersgarrison.zone." + kind, name).withStyle(ChatFormatting.RED);
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        STATES.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    static void onStopped(ServerStoppedEvent event) {
        STATES.clear();
    }
}
