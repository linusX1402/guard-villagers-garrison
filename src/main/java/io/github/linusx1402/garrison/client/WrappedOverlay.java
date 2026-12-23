package io.github.linusx1402.garrison.client;

import io.github.linusx1402.garrison.GarrisonMod;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterHudLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaHudLayers;
import org.jetbrains.annotations.Nullable;

/**
 * The action-bar message, wrapped to the screen. The vanilla overlay message is one line and runs off both edges
 * at the smallest GUI width, so every overlay message (orders hints and server refusals) is drawn here instead:
 * same place (above the hotbar, the last line where vanilla draws its one line), same backdrop and fade, but it
 * wraps with a margin and grows upwards, so it never covers the hotbar, health or the held item name.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.CLIENT)
public final class WrappedOverlay {
    private static final int TICKS = 60;
    private static final int MARGIN = 10;
    private static final int LINE = 9;

    private static @Nullable Component message;
    private static int ticksLeft;

    private WrappedOverlay() {}

    /** Implemented by the Hud through a mixin: drops the vanilla overlay message. */
    public interface VanillaOverlay {
        void garrison$clearVanillaOverlay();
    }

    private static long foreignUntil;
    private static long clock;

    /** A message of ours that must show now (server refusals): it replaces whatever is on the bar. */
    public static void show(Component text, boolean narrate) {
        message = text;
        ticksLeft = TICKS;
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui != null) ((VanillaOverlay) mc.gui.hud).garrison$clearVanillaOverlay();
        if (narrate) mc.getNarrator().saySystemQueued(text);
    }

    /**
     * The orders scroll's periodic status. Does not wipe a foreign message that is still on the bar.
     * @return false when it was held back, so the caller tries again next tick
     */
    public static boolean showStatus(Component text, boolean narrate) {
        if (clock < foreignUntil) return false;
        show(text, narrate);
        return true;
    }

    /** Called when anything else sets a vanilla overlay message: the newest message wins. */
    public static void onForeign() {
        message = null;
        ticksLeft = 0;
        foreignUntil = clock + TICKS;
    }

    public static void clear() {
        message = null;
        ticksLeft = 0;
        foreignUntil = 0;
    }

    @SubscribeEvent
    static void register(RegisterHudLayersEvent event) {
        event.registerAbove(VanillaHudLayers.OVERLAY_MESSAGE, net.minecraft.resources.Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "wrapped_overlay"), WrappedOverlay::render);
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (!Minecraft.getInstance().isPaused()) clock++;
        if (ticksLeft > 0 && !Minecraft.getInstance().isPaused()) ticksLeft--;
    }

    /** Our own overlay messages from the server come here; everything else is left to vanilla and other mods. */
    @SubscribeEvent
    static void onSystemMessage(ClientChatReceivedEvent.System event) {
        if (!event.isOverlay() || !OwnMessages.isOurs(event.getMessage())) return;
        show(event.getMessage(), true); // cancelling skips vanilla's narration, so narrate here
        event.setCanceled(true);
    }

    @SubscribeEvent
    static void onLogout(net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    private static void render(GuiGraphicsExtractor graphics) {
        Component text = message;
        Minecraft mc = Minecraft.getInstance();
        if (text == null || ticksLeft <= 0) return;
        float t = ticksLeft - graphics.deltaTracker().getGameTimeDeltaPartialTick(false);
        int alpha = Math.min(255, (int) (t * 255.0F / 20.0F));
        if (alpha <= 0) return;
        var font = mc.font;
        List<FormattedCharSequence> lines = font.split(text, Math.max(40, graphics.guiWidth() - 2 * MARGIN - 4));
        if (lines.isEmpty()) return;
        int widest = 0;
        for (FormattedCharSequence line : lines) widest = Math.max(widest, font.width(line));
        int yShift = Math.max(mc.gui.hud.leftHeight, mc.gui.hud.rightHeight) + (68 - 59);
        int baseY = graphics.guiHeight() - Math.max(yShift, 68);
        int top = baseY - 4 - LINE * (lines.size() - 1);
        int left = graphics.guiWidth() / 2 - widest / 2;
        graphics.nextStratum();
        int color = ARGB.white(alpha);
        int background = mc.options.getBackgroundColor(0.0F);
        if (background != 0) {
            graphics.fill(left - 2, top - 2, left + widest + 2, top + LINE * lines.size() + 1, ARGB.multiply(background, color));
        }
        for (int i = 0; i < lines.size(); i++) {
            FormattedCharSequence line = lines.get(i);
            graphics.text(font, line, graphics.guiWidth() / 2 - font.width(line) / 2, top + LINE * i, color, true);
        }
    }
}
