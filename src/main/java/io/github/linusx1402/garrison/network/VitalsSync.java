package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.menu.GuardMenu;
import io.github.linusx1402.garrison.network.GuardVitalsPayload.EffectView;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Sends {@link GuardVitalsPayload} to a player whose {@link GuardMenu} is open: on open and whenever something visible
 * changed, and now and then while an effect runs out. The guard comes from the menu the server created, never from the client. Nothing is sent when the menu closes;
 * the client drops the cache with its screen.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class VitalsSync {
    private static final int CHECK_INTERVAL = 10;
    /** A time left this far off from counting down the last sent value means the effect was refreshed. */
    static final int REFRESH_TOLERANCE = 20;

    /** While an effect counts down, send it again this often: the client counts in real time, a lagging server slower. */
    static final int RESEND_INTERVAL = 100;

    /** What a player got last: for which menu, and when in game time and in player ticks (those run on when the game is frozen). */
    record Sent(int containerId, GuardVitalsPayload payload, long gameTime, int playerTick) {}

    private static final Map<UUID, Sent> LAST = new HashMap<>();

    private VitalsSync() {}

    @SubscribeEvent
    static void onPlayerTick(PlayerTickEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer player) check(player);
    }

    /** Sends the vitals of the guard whose screen {@code player} has open, if they are due. */
    public static void check(ServerPlayer player) {
        if (!(player.containerMenu instanceof GuardMenu menu) || menu.guard() == null || !menu.guard().isAlive()) {
            LAST.remove(player.getUUID());
            return;
        }
        Sent last = LAST.get(player.getUUID());
        boolean sameMenu = last != null && last.containerId() == menu.containerId;
        if (sameMenu && player.tickCount % CHECK_INTERVAL != 0) return;
        Sent now = new Sent(menu.containerId, build(menu.guard()), player.level().getGameTime(), player.tickCount);
        if (!due(last, now)) return;
        LAST.put(player.getUUID(), now);
        GarrisonNetwork.send(player, now.payload());
    }

    /** Whether {@code now} must be sent: another menu or guard, a visible change, or a running effect not sent for a while. */
    static boolean due(@Nullable Sent last, Sent now) {
        if (last == null || last.containerId() != now.containerId() || last.payload().guardId() != now.payload().guardId()) return true;
        if (differs(last.payload(), now.payload(), now.gameTime() - last.gameTime())) return true;
        return now.playerTick() - last.playerTick() >= RESEND_INTERVAL
                && now.payload().effects().stream().anyMatch(e -> e.ticksLeft() >= 0);
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST.remove(event.getEntity().getUUID());
    }

    /** The visible state of {@code guard}: effects without hidden icons, sorted by id then amplifier so icons keep their place. */
    public static GuardVitalsPayload build(Guard guard) {
        List<EffectView> effects = new ArrayList<>();
        for (MobEffectInstance e : guard.getActiveEffects()) {
            if (!e.showIcon()) continue;
            @Nullable var key = e.getEffect().unwrapKey().orElse(null);
            if (key == null) continue;
            effects.add(new EffectView(key.identifier(), e.getAmplifier(), e.isInfiniteDuration() ? -1 : e.getDuration()));
        }
        effects.sort(Comparator.comparing((EffectView v) -> v.effect().toString()).thenComparingInt(EffectView::amplifier));
        if (effects.size() > NetLimits.SHOWN_EFFECTS) effects = effects.subList(0, NetLimits.SHOWN_EFFECTS);
        return new GuardVitalsPayload(guard.getId(), guard.getAbsorptionAmount(), GuardVitals.styleOf(guard), effects);
    }

    /**
     * Whether {@code now} must be sent after {@code last}, sent {@code elapsed} ticks ago. Time left alone does not count:
     * it drops every tick and the client counts it down. A change is another absorption or style, an effect added or removed,
     * another amplifier, or a time left more than {@link #REFRESH_TOLERANCE} ticks off from what counting down gives.
     */
    static boolean differs(GuardVitalsPayload last, GuardVitalsPayload now, long elapsed) {
        if (Float.compare(last.absorption(), now.absorption()) != 0 || last.heartStyle() != now.heartStyle()) return true;
        if (last.effects().size() != now.effects().size()) return true;
        for (int i = 0; i < now.effects().size(); i++) {
            EffectView a = last.effects().get(i);
            EffectView b = now.effects().get(i);
            if (!a.effect().equals(b.effect()) || a.amplifier() != b.amplifier()) return true;
            if ((a.ticksLeft() < 0) != (b.ticksLeft() < 0)) return true;
            if (a.ticksLeft() < 0) continue;
            long expected = Math.max(0, a.ticksLeft() - elapsed);
            if (Math.abs(b.ticksLeft() - expected) > REFRESH_TOLERANCE) return true;
        }
        return false;
    }
}
