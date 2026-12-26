package io.github.linusx1402.garrison.client.highlight;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.client.GarrisonClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Client-only outline glow for guards. It never touches the vanilla glowing effect, teams or any server state: the
 * entity renderer asks {@link #outlineColor} while it extracts the render state and sets the outline itself.
 * {@link #highlight} glows for the configured time ({@code highlightSeconds}) and restarts when called again;
 * {@link #hold} glows until {@link #release} (aimed-at and selected guards, and the horse a selected guard would mount). Ids that are unknown or no longer
 * exist do nothing. Everything is forgotten on logout and when the level changes.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.CLIENT)
public final class GuardHighlight {
    /** Opaque outline colour: a warm gold that reads on grass, stone and at night. */
    public static final int OUTLINE_RGB = 0xFFD24A;

    private static final HighlightTracker TRACKER = new HighlightTracker();
    private static long clock;
    private static @Nullable ClientLevel level;

    private GuardHighlight() {}

    /** Outlines the entity for {@code highlightSeconds}; calling again restarts the time. */
    public static void highlight(int entityId) {
        TRACKER.highlight(entityId, clock, GarrisonClientConfig.HIGHLIGHT_SECONDS.get() * 20);
    }

    /** Outlines the entity until {@link #release}. */
    public static void hold(int entityId) {
        TRACKER.hold(entityId);
    }

    public static void release(int entityId) {
        TRACKER.release(entityId);
    }

    public static void clear() {
        TRACKER.clear();
    }

    public static boolean isGlowing(int entityId) {
        return !TRACKER.isEmpty() && TRACKER.isGlowing(entityId, clock);
    }

    /** The outline colour for this entity (opaque ARGB), or 0 if it does not glow because of us. */
    public static int outlineColor(int entityId) {
        return isGlowing(entityId) ? 0xFF000000 | OUTLINE_RGB : 0;
    }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != level) {
            level = mc.level;
            TRACKER.clear();
            FollowMarkers.setFollowers(java.util.List.of());
        }
        if (mc.isPaused()) return;
        clock++;
        if ((clock & 15) == 0) TRACKER.prune(clock);
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        TRACKER.clear();
        level = null;
        FollowMarkers.setFollowers(java.util.List.of());
    }
}
