package io.github.linusx1402.garrison.client.screen.widget;

import io.github.linusx1402.garrison.client.screen.Theme;
import io.github.linusx1402.garrison.model.LogEntry;
import io.github.linusx1402.garrison.model.LogKind;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ComponentRenderUtils;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * One line of the recent-activity list: an item icon for the kind, the label (cut with "..." when long) and below it
 * the age in muted ink on the left and the reputation change on the right, "+6.0" in green or "-25.0" in red. The sign
 * carries the meaning as well as the colour. Hovering shows the whole label and what the age is measured in.
 */
public class ActivityRow extends AbstractWidget {
    public static final int HEIGHT = 20;
    /** Vertical distance between two rows. */
    public static final int ROW_PITCH = HEIGHT + 2;
    private static final String K = "screen.guardvillagersgarrison.board.activity.";
    private static final int ICON = 16;
    private static final int GAP = 4;
    /** Space left of the amount so it never touches a scroll arrow. */
    private static final int GUTTER = 4;
    /** Game ticks in a minute and in a day; the age is in game time. */
    static final long MINUTE = 1200;
    static final long DAY = 24000;

    private final Font font;
    private final LogEntry entry;
    private final ItemStack icon;
    private final Component label;
    private final String amountText;
    private final int amountColour;

    public ActivityRow(Font font, int x, int y, int width, LogEntry entry) {
        super(x, y, width, HEIGHT, label(entry));
        this.font = font;
        this.entry = entry;
        this.icon = new ItemStack(item(entry.kind()));
        this.label = getMessage();
        this.amountText = amount(entry.amount());
        this.amountColour = entry.amount() > 0 ? Theme.POSITIVE : entry.amount() < 0 ? Theme.NEGATIVE : Theme.MUTED;
        setTooltip(Tooltip.create(Component.empty().append(label).append("\n").append(Component.translatable(K + "age_hint"))));
    }

    public static net.minecraft.world.item.Item item(LogKind kind) {
        return switch (kind) {
            case TRADE -> Items.EMERALD;
            case CURE -> Items.GOLDEN_APPLE;
            case HOSTILE_KILL -> Items.IRON_SWORD;
            case RAID -> Items.CROSSBOW;
            case HURT_VILLAGER -> Items.REDSTONE;
            case KILL_VILLAGER -> Items.SKELETON_SKULL;
            case KILL_GUARD -> Items.IRON_HELMET;
        };
    }

    /** "Traded with a villager", with " x3" when several events merged. */
    public static Component label(LogEntry entry) {
        Component base = Component.translatable(K + entry.kind().name().toLowerCase(Locale.ROOT));
        return entry.count() > 1 ? Component.translatable(K + "times", base, entry.count()) : base;
    }

    /** "+6.0" or "-25.0"; zero stays "0.0" (a reward the diminishing returns cut to nothing). */
    public static String amount(double value) {
        String text = String.format(Locale.ROOT, "%.1f", Math.abs(value));
        return value > 0 ? "+" + text : value < 0 ? "-" + text : text;
    }

    /** Which age phrase a span of game ticks reads as, and its number: just now, minutes, or days. */
    public record Age(String key, long n) {}

    public static Age age(long ticks) {
        long t = Math.max(0, ticks);
        if (t < MINUTE) return new Age("age.now", 0);
        if (t < DAY) return new Age("age.minutes", t / MINUTE);
        long days = t / DAY;
        return days == 1 ? new Age("age.day", 1) : new Age("age.days", days);
    }

    private Component ageText() {
        var level = Minecraft.getInstance().level;
        long now = level == null ? entry.lastGameTime() : level.getGameTime();
        Age age = age(now - entry.lastGameTime());
        return age.n() == 0 && age.key().equals("age.now") ? Component.translatable(K + age.key()) : Component.translatable(K + age.key(), age.n());
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
        graphics.item(icon, getX(), getY() + 2);
        int tx = getX() + ICON + GAP;
        int room = getWidth() - ICON - GAP;
        var text = font.width(label) <= room ? label.getVisualOrderText() : ComponentRenderUtils.clipText(label, font, room);
        graphics.text(font, text, tx, getY() + 1, Theme.TEXT, false);
        graphics.text(font, ageText(), tx, getY() + 11, Theme.MUTED, false);
        graphics.text(font, amountText, getX() + getWidth() - GUTTER - font.width(amountText), getY() + 11, amountColour, false);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, Component.translatable(K + "narration", label, amountText, ageText()));
    }
}
