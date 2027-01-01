package io.github.linusx1402.garrison.client.screen.widget;

import io.github.linusx1402.garrison.client.screen.EffectRowText;
import io.github.linusx1402.garrison.client.screen.LiveVitals;
import io.github.linusx1402.garrison.client.screen.Theme;
import io.github.linusx1402.garrison.network.GuardVitalsPayload.EffectView;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffect;

/**
 * The guard's active effects as a grid of small icons under the preview. It reads {@link LiveVitals#effects} every frame
 * (the time left counts down on its own), so nothing is rebuilt when the server pushes a change. Hovering an icon shows
 * its name, level and time left; when there are more effects than cells, the last cell reads "+N" and its tooltip lists
 * the rest. An effect id this client does not know is skipped.
 */
public final class EffectRow extends AbstractWidget {
    static final String K = "screen.guardvillagersgarrison.guard.";
    public static final int ICON = 12;
    public static final int PITCH = ICON + 1;
    private final Font font;
    private final int guardId;

    public EffectRow(Font font, int x, int y, int width, int height, int guardId) {
        super(x, y, width, height, Component.translatable(K + "effects_narration", ""));
        this.font = font;
        this.guardId = guardId;
        this.active = false; // no click or focus; the hover tooltip is drawn by hand
    }

    private int columns() {
        return Math.max(1, (getWidth() + 1) / PITCH);
    }

    private int capacity() {
        return columns() * Math.max(1, (getHeight() + 1) / PITCH);
    }

    private static Optional<Holder.Reference<MobEffect>> holder(EffectView view) {
        return BuiltInRegistries.MOB_EFFECT.get(view.effect());
    }

    /** The known effects only, so a mod's effect this client lacks cannot crash or leave a blank cell. */
    private List<EffectView> known() {
        List<EffectView> out = new ArrayList<>();
        for (EffectView view : LiveVitals.effects(guardId)) if (holder(view).isPresent()) out.add(view);
        return out;
    }

    private Component line(EffectView view) {
        Component name = holder(view).map(h -> h.value().getDisplayName()).orElse(Component.literal(view.effect().toString()));
        Component level = EffectRowText.level(view.amplifier());
        return level.getString().isEmpty() ? name : Component.translatable(K + "effect_tooltip", name, level);
    }

    private List<Component> tooltip(EffectView view) {
        Component time = view.ticksLeft() < 0 ? Component.translatable(K + "effect_tooltip.infinite")
                : Component.translatable(K + "effect_tooltip.left", EffectRowText.time(view.ticksLeft()));
        return List.of(line(view), time.copy().withColor(Theme.MUTED));
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
        List<EffectView> effects = known();
        if (effects.isEmpty()) return;
        int cap = capacity();
        int shown = EffectRowText.shown(effects.size(), cap);
        int cols = columns();
        int mx = graphics.mouseX(), my = graphics.mouseY();
        List<Component> hover = null;
        for (int i = 0; i < shown; i++) {
            int x = getX() + (i % cols) * PITCH, y = getY() + (i / cols) * PITCH;
            EffectView view = effects.get(i);
            graphics.blitSprite(GuiPipeline.TEXTURED, Hud.getMobEffectSprite(holder(view).orElseThrow()), x, y, ICON, ICON);
            if (mx >= x && mx < x + ICON && my >= y && my < y + ICON) hover = tooltip(view);
        }
        int more = effects.size() - shown;
        if (more > 0) {
            int x = getX() + (shown % cols) * PITCH, y = getY() + (shown / cols) * PITCH;
            String text = "+" + more;
            graphics.text(font, text, x + (ICON - font.width(text)) / 2, y + (ICON - 8) / 2 + 1, Theme.TEXT, false);
            if (mx >= x && mx < x + ICON && my >= y && my < y + ICON) {
                List<Component> rest = new ArrayList<>();
                for (EffectView view : effects.subList(shown, effects.size())) {
                    rest.add(line(view));
                }
                hover = rest;
            }
        }
        if (hover != null) graphics.setComponentTooltipForNextFrame(font, hover, mx, my);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        List<EffectView> effects = known();
        if (effects.isEmpty()) return;
        net.minecraft.network.chat.MutableComponent names = Component.empty();
        for (int i = 0; i < effects.size(); i++) names.append(i == 0 ? line(effects.get(i)) : Component.literal(", ").append(line(effects.get(i))));
        output.add(NarratedElementType.TITLE, Component.translatable(K + "effects_narration", names));
    }
}
