package io.github.linusx1402.garrison.client.screen.widget;

import io.github.linusx1402.garrison.network.GuardVitals;
import io.github.linusx1402.garrison.rules.HeartLayout;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * A guard's health as hearts like the player HUD: red, golden for absorption, green when poisoned, black when withered.
 * Health, maximum, absorption and style are read afresh each frame. The height is fixed at creation for the rows
 * the values need then; {@link #outgrown} tells the screen to lay itself out again when that changes.
 * The exact numbers are the tooltip and the narration.
 */
public class HeartRow extends AbstractWidget {
    public static final int HEART = 9;
    public static final int PITCH = 8;
    public static final int ROW_PITCH = 10;
    private static final String K = "screen.guardvillagersgarrison.guard.";

    private static final Identifier CONTAINER = sprite("container");
    private final int maxRows;
    private final Supplier<Float> health;
    private final Supplier<Float> maxHealth;
    private final Supplier<Float> absorption;
    private final IntSupplier style;
    private final java.util.function.DoubleFunction<String> numberFormat;
    private Component lastText = Component.empty();

    /** @param number formats a value for the tooltip (Ui.number) */
    public HeartRow(int x, int y, int width, Supplier<Float> health, Supplier<Float> maxHealth, Supplier<Float> absorption, IntSupplier style,
                    java.util.function.DoubleFunction<String> number) {
        super(x, y, width, height(health.get(), maxHealth.get(), absorption.get(), columns(width)), Component.empty());
        this.maxRows = HeartLayout.rows(health.get(), maxHealth.get(), absorption.get(), columns(width));
        this.health = health;
        this.maxHealth = maxHealth;
        this.absorption = absorption;
        this.style = style;
        this.numberFormat = number;
        this.active = false;
    }

    /** The hearts now need more or fewer rows than this widget was made for, e.g. after a golden apple or a totem. */
    public boolean outgrown() {
        return HeartLayout.rows(health.get(), maxHealth.get(), absorption.get(), columns(width)) != maxRows;
    }

    /** Hearts per row: 10 when they fit, else as many as fit (at least 1). */
    public static int columns(int width) {
        return Math.max(1, Math.min(HeartLayout.COLUMNS, (width + PITCH - HEART) / PITCH));
    }

    /** The height of the row for these values, so a caller can lay out what follows. */
    public static int height(float health, float maxHealth, float absorption, int columns) {
        int rows = Math.max(1, HeartLayout.rows(health, maxHealth, absorption, columns));
        return (rows - 1) * ROW_PITCH + HEART;
    }

    private static Identifier sprite(String name) {
        return Identifier.withDefaultNamespace("hud/heart/" + name);
    }

    private static Identifier sprite(int style, boolean half) {
        String prefix = switch (style) {
            case GuardVitals.POISON -> "poisoned_";
            case GuardVitals.WITHER -> "withered_";
            default -> "";
        };
        return sprite(prefix.isEmpty() ? (half ? "half" : "full") : prefix + (half ? "half" : "full"));
    }

    private Component text(float hp, float max, float abs) {
        Component line = Component.translatable(K + "heart_tooltip", numberFormat.apply(hp), numberFormat.apply(max));
        return abs > 0f ? Component.empty().append(line).append("\n")
                .append(Component.translatable(K + "heart_tooltip.absorption", numberFormat.apply(abs))) : line;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
        float hp = health.get(), max = maxHealth.get(), abs = absorption.get();
        int style = this.style.getAsInt();
        Component text = text(hp, max, abs);
        if (!text.equals(lastText)) {
            lastText = text;
            setMessage(Component.translatable(K + "health_narration", numberFormat.apply(hp), numberFormat.apply(max)));
            setTooltip(Tooltip.create(text));
        }
        int cols = columns(width);
        for (HeartLayout.Cell cell : HeartLayout.compute(hp, max, abs, cols)) {
            if (cell.row() >= maxRows) continue;
            int cx = getX() + cell.col() * PITCH, cy = getY() + cell.row() * ROW_PITCH;
            switch (cell.kind()) {
                case ABS_FULL -> blit(graphics, sprite("absorbing_full"), cx, cy);
                case ABS_HALF -> blit(graphics, sprite("absorbing_half"), cx, cy);
                case FULL -> {
                    blit(graphics, CONTAINER, cx, cy);
                    blit(graphics, sprite(style, false), cx, cy);
                }
                case HALF -> {
                    blit(graphics, CONTAINER, cx, cy);
                    blit(graphics, sprite(style, true), cx, cy);
                }
                case EMPTY -> blit(graphics, CONTAINER, cx, cy);
            }
        }
    }

    private static void blit(GuiGraphicsExtractor graphics, Identifier id, int x, int y) {
        graphics.blitSprite(GuiPipeline.TEXTURED, id, x, y, HEART, HEART);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
    }
}
