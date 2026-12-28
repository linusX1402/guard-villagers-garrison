package io.github.linusx1402.garrison.client;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.network.ClientHooks;
import io.github.linusx1402.garrison.network.ClientListener;
import io.github.linusx1402.garrison.network.SettlementBannerPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.ARGB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterHudLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaHudLayers;
import org.jetbrains.annotations.Nullable;

/**
 * The name of a settlement, shown at the top centre when the player walks into it: the name in parchment gold, a thin
 * ornamental line with a small diamond at each end that grows outward, and a muted line below. Fades in, holds, fades out;
 * a new banner replaces the running one. Drawn with fills and text only. Switched off with the {@code settlementBanner}
 * client setting; hidden with F1.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.CLIENT)
public final class SettlementBanner {
    static final float FADE_IN = 10, HOLD = 50, FADE_OUT = 20;
    static final float TOTAL = FADE_IN + HOLD + FADE_OUT;
    private static final int GOLD = 0xFFF2D58A;
    private static final int GOLD_DARK = 0xFFB98A3E;
    private static final int MUTED = 0xFFC9B68A;
    private static final int SHADOW = 0xFF2B1D0E;
    private static final float NAME_SCALE = 2.0F;
    private static final int MARGIN = 20;

    private static @Nullable Component name;
    private static @Nullable Component subtitle;
    private static float age;

    private SettlementBanner() {}

    /** Opacity 0..1 after {@code ticks} ticks: linear in, full, linear out; 0 outside the banner's life. */
    static float alpha(float ticks) {
        if (ticks < 0 || ticks >= TOTAL) return 0.0F;
        if (ticks < FADE_IN) return ticks / FADE_IN;
        return ticks < FADE_IN + HOLD ? 1.0F : (TOTAL - ticks) / FADE_OUT;
    }

    /** How far the line has grown, 0..1: reached when the fade-in ends. */
    static float growth(float ticks) {
        return Math.max(0.0F, Math.min(1.0F, ticks / FADE_IN));
    }

    /** Scale that fits a text of {@code width} (at scale 1) into {@code available}, never above {@code max}. */
    static float fit(int width, int available, float max) {
        return width <= 0 ? max : Math.min(max, (float) available / width);
    }

    static Component subtitleOf(SettlementKind kind, String owner) {
        if (!owner.isEmpty()) return Component.translatable("banner.guardvillagersgarrison.settlement.owned", owner);
        return Component.translatable(kind == SettlementKind.VILLAGE
                ? "banner.guardvillagersgarrison.settlement.village" : "banner.guardvillagersgarrison.settlement.free");
    }

    private static void show(SettlementBannerPayload banner) {
        if (!GarrisonClientConfig.SETTLEMENT_BANNER.get()) return;
        name = Component.literal(banner.name());
        subtitle = subtitleOf(banner.kind(), banner.owner());
        age = 0;
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(net.minecraft.core.Holder.direct(SoundEvents.AMETHYST_BLOCK_CHIME), 0.7F, 0.35F));
    }

    @SubscribeEvent
    static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> ClientHooks.addListener(new ClientListener() {
            @Override
            public void onSettlementBanner(SettlementBannerPayload banner) {
                show(banner);
            }
        }));
    }

    @SubscribeEvent
    static void register(RegisterHudLayersEvent event) {
        event.registerAbove(VanillaHudLayers.OVERLAY_MESSAGE, Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "settlement_banner"), SettlementBanner::render);
    }

    @SubscribeEvent
    static void tick(ClientTickEvent.Post event) {
        if (name != null && !Minecraft.getInstance().isPaused() && ++age >= TOTAL) clear();
    }

    @SubscribeEvent
    static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    private static void clear() {
        name = null;
        subtitle = null;
    }

    private static void render(GuiGraphicsExtractor graphics) {
        Component title = name;
        Component sub = subtitle;
        Minecraft mc = Minecraft.getInstance();
        if (title == null || sub == null || mc.gui.hud.isHidden()) return;
        float t = age + (mc.isPaused() ? 0.0F : graphics.deltaTracker().getGameTimeDeltaPartialTick(false));
        float a = alpha(t);
        if (a <= 0.0F) return;
        var font = mc.font;
        int cx = graphics.guiWidth() / 2;
        int top = graphics.guiHeight() / 5;
        graphics.nextStratum();

        float scale = fit(font.width(title), graphics.guiWidth() - 2 * MARGIN, NAME_SCALE);
        int titleH = Math.round(font.lineHeight * scale);
        var pose = graphics.pose();
        pose.pushMatrix();
        pose.translate(cx, top);
        pose.scale(scale, scale);
        int x = -font.width(title) / 2;
        graphics.text(font, title, x + 1, 1, ARGB.color(Math.round(a * 255), SHADOW), false);
        graphics.text(font, title, x, 0, ARGB.color(Math.round(a * 255), GOLD), false);
        pose.popMatrix();

        int lineY = top + titleH + 4;
        int half = Math.round(Math.min(graphics.guiWidth() / 2 - MARGIN, Math.max(40, font.width(title) * scale / 2 + 24)) * growth(t));
        int gold = ARGB.color(Math.round(a * 255), GOLD_DARK);
        if (half > 6) {
            graphics.fill(cx - half + 5, lineY, cx + half - 5, lineY + 1, gold);
            diamond(graphics, cx - half, lineY, ARGB.color(Math.round(a * 255), GOLD));
            diamond(graphics, cx + half, lineY, ARGB.color(Math.round(a * 255), GOLD));
        }
        graphics.text(font, sub, cx - font.width(sub) / 2, lineY + 6, ARGB.color(Math.round(a * 255), MUTED), true);
    }

    /** A small diamond centred on (x, y), 5 pixels across. */
    private static void diamond(GuiGraphicsExtractor graphics, int x, int y, int colour) {
        graphics.fill(x, y - 2, x + 1, y + 3, colour);
        graphics.fill(x - 1, y - 1, x + 2, y + 2, colour);
        graphics.fill(x - 2, y, x + 3, y + 1, colour);
    }
}
