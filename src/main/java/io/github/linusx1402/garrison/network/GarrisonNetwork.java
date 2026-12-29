package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonMod;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Payload registration and sending. Handlers run on the main thread, which is the default for registered
 * handlers, so they may touch the world directly.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class GarrisonNetwork {
    /** Test seam: payloads for these players go to the consumer instead of the connection. */
    private static final Map<UUID, Consumer<CustomPacketPayload>> INTERCEPTORS = new ConcurrentHashMap<>();

    private GarrisonNetwork() {}

    @SubscribeEvent
    static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("15");
        registrar.playToServer(BoardActionPayload.TYPE, BoardActionPayload.STREAM_CODEC,
                (payload, ctx) -> ServerHandlers.onBoardAction(ctx.player(), payload));
        registrar.playToServer(GuardActionPayload.TYPE, GuardActionPayload.STREAM_CODEC,
                (payload, ctx) -> ServerHandlers.onGuardAction(ctx.player(), payload));
        registrar.playToServer(OrdersActionPayload.TYPE, OrdersActionPayload.STREAM_CODEC,
                (payload, ctx) -> ServerHandlers.onOrdersAction(ctx.player(), payload));
        registrar.playToServer(CampActionPayload.TYPE, CampActionPayload.STREAM_CODEC,
                (payload, ctx) -> ServerHandlers.onCampAction(ctx.player(), payload));
        registrar.playToServer(PersonalActionPayload.TYPE, PersonalActionPayload.STREAM_CODEC,
                (payload, ctx) -> ServerHandlers.onPersonalAction(ctx.player(), payload));
        registrar.playToServer(GuardFocusPayload.TYPE, GuardFocusPayload.STREAM_CODEC,
                (payload, ctx) -> ServerHandlers.onGuardFocus(ctx.player(), payload));
        registrar.playToServer(BoardPromptAnswerPayload.TYPE, BoardPromptAnswerPayload.STREAM_CODEC,
                (payload, ctx) -> ServerHandlers.onPromptAnswer(ctx.player(), payload));
        registrar.playToClient(BoardPromptPayload.TYPE, BoardPromptPayload.STREAM_CODEC,
                (payload, ctx) -> ClientHooks.boardPrompt(payload));
        registrar.playToClient(BoardClosedPayload.TYPE, BoardClosedPayload.STREAM_CODEC,
                (payload, ctx) -> ClientHooks.boardClosed(payload));
        registrar.playToClient(BoardViewPayload.TYPE, BoardViewPayload.STREAM_CODEC,
                (payload, ctx) -> ClientHooks.boardView(payload));
        registrar.playToClient(GuardOrdersViewPayload.TYPE, GuardOrdersViewPayload.STREAM_CODEC,
                (payload, ctx) -> ClientHooks.guardOrdersView(payload));
        registrar.playToClient(OrdersTerritoryPayload.TYPE, OrdersTerritoryPayload.STREAM_CODEC,
                (payload, ctx) -> ClientHooks.ordersTerritory(payload));
        registrar.playToClient(PersonalViewPayload.TYPE, PersonalViewPayload.STREAM_CODEC,
                (payload, ctx) -> ClientHooks.personalView(payload));
        registrar.playToClient(GuardFocusViewPayload.TYPE, GuardFocusViewPayload.STREAM_CODEC,
                (payload, ctx) -> ClientHooks.guardFocus(payload));
        registrar.playToClient(GuardNumbersPayload.TYPE, GuardNumbersPayload.STREAM_CODEC,
                (payload, ctx) -> ClientHooks.guardNumbers(payload));
        registrar.playToClient(GuardVitalsPayload.TYPE, GuardVitalsPayload.STREAM_CODEC,
                (payload, ctx) -> ClientHooks.guardVitals(payload));
        registrar.playToClient(FollowersPayload.TYPE, FollowersPayload.STREAM_CODEC,
                (payload, ctx) -> ClientHooks.followers(payload));
        registrar.playToServer(RideCheckRequestPayload.TYPE, RideCheckRequestPayload.STREAM_CODEC,
                (payload, ctx) -> ServerHandlers.onRideCheckRequest(ctx.player(), payload));
        registrar.playToClient(RideBlockersPayload.TYPE, RideBlockersPayload.STREAM_CODEC,
                (payload, ctx) -> ClientHooks.rideBlockers(payload));
        registrar.playToClient(SettlementBannerPayload.TYPE, SettlementBannerPayload.STREAM_CODEC,
                (payload, ctx) -> ClientHooks.settlementBanner(payload));
        registrar.playToClient(ActionResultPayload.TYPE, ActionResultPayload.STREAM_CODEC,
                (payload, ctx) -> ClientHooks.actionResult(payload));
    }

    /** True for a test player that registered {@link #intercept}: its menus open on the server without a packet. */
    static boolean isIntercepted(ServerPlayer player) {
        return INTERCEPTORS.containsKey(player.getUUID());
    }

    /** Whether the client can be told to open a modded menu (it negotiated the channel). A mock player cannot. */
    static boolean canOpenMenu(ServerPlayer player) {
        return player.connection != null
                && player.connection.hasChannel(net.neoforged.neoforge.network.payload.AdvancedOpenScreenPayload.TYPE);
    }

    public static void send(ServerPlayer player, CustomPacketPayload payload) {
        Consumer<CustomPacketPayload> sink = INTERCEPTORS.get(player.getUUID());
        if (sink != null) {
            sink.accept(payload);
        } else if (player.connection != null && player.connection.hasChannel(payload.type())) {
            // A client without the mod (or a test player) never negotiated the channel; sending would throw.
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    /** Test seam: action-bar messages for these players also go to the consumer. */
    private static final Map<UUID, Consumer<net.minecraft.network.chat.Component>> ACTION_BAR = new ConcurrentHashMap<>();

    /** A short message on the player's action bar (refusals of gestures that have no screen to answer in). */
    public static void actionBar(ServerPlayer player, net.minecraft.network.chat.Component message) {
        Consumer<net.minecraft.network.chat.Component> sink = ACTION_BAR.get(player.getUUID());
        if (sink != null) sink.accept(message);
        if (player.connection != null) player.sendSystemMessage(message, true);
    }

    /** For tests: capture the action-bar messages sent to {@code player} through {@link #actionBar}. */
    public static void interceptActionBar(UUID player, Consumer<net.minecraft.network.chat.Component> sink) {
        ACTION_BAR.put(player, sink);
    }

    /** For tests: capture what would be sent to {@code player}. */
    public static void intercept(UUID player, Consumer<CustomPacketPayload> sink) {
        INTERCEPTORS.put(player, sink);
    }
}
