package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.highlight.FollowMarkers;
import io.github.linusx1402.garrison.client.screen.widget.Swatch;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * A list row: optional icon and up to three lines. Lines hold names of unbounded length, so they are cut to the
 * row and the full text is in the tooltip. Rows sit on the inset sprite (card sprite when hovered); the selected row
 * has a gold outline.
 */
final class RowButton extends Button.Plain {
    private static final int FOLLOW_ICON = 10;
    private static final int MOUNT_ICON = 10;
    private static final ItemStack SADDLE = new ItemStack(Items.SADDLE);
    /** Washes out the saddle of a guard that is not loaded. */
    private static final int MOUNT_GREY = 0xA0505050;

    private final Font font;
    private final List<Component> lines;
    private final @Nullable Identifier icon;
    private final @Nullable ItemStack item;
    private final @Nullable Component badge;
    private final boolean selected;
    private final Swatch.@Nullable Shape swatchShape;
    private final int swatchColour;
    private final boolean dim;
    private final boolean following;
    private final boolean mounted;
    private final boolean locked;
    private final boolean header;
    private final List<ScrollList.Bar> bars;
    /** The height of the whole row; the widget itself is lower when the row is cut at the edge of its list. */
    private int fullHeight;
    private int cutTop;

    RowButton(int x, int y, int width, int height, ScrollList.Row row, Font font, OnPress onPress) {
        super(x, y, width, height, row.narration(), onPress, DEFAULT_NARRATION);
        this.font = font;
        this.fullHeight = height;
        this.lines = row.lines();
        this.icon = row.icon();
        this.item = row.item();
        this.badge = row.badge();
        this.selected = row.selected();
        this.swatchShape = row.swatchShape();
        this.swatchColour = row.swatch();
        this.dim = row.dim();
        this.following = row.following();
        this.mounted = row.mounted();
        this.locked = row.locked();
        this.header = row.header();
        this.bars = row.bars();
        Component all = Component.empty();
        for (int i = 0; i < row.tooltip().size(); i++) {
            if (i > 0) all = all.copy().append("\n");
            all = all.copy().append(row.tooltip().get(i));
        }
        setTooltip(Tooltip.create(all));
    }

    /** This widget is only a part of a row {@code fullHeight} high, with {@code cutTop} pixels cut off above it. */
    RowButton partOf(int fullHeight, int cutTop) {
        this.fullHeight = fullHeight;
        this.cutTop = cutTop;
        return this;
    }

    /** The top of the whole row, above the widget when the row is cut there. */
    private int rowY() {
        return getY() - cutTop;
    }

    private int textY() {
        return rowY() + (fullHeight - 8) / 2;
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics) {
        if (getHeight() == fullHeight) {
            extractRow(graphics);
            return;
        }
        graphics.enableScissor(getX(), getY(), getX() + getWidth(), getY() + getHeight());
        extractRow(graphics);
        graphics.disableScissor();
    }

    private void extractRow(GuiGraphicsExtractor graphics) {
        graphics.blitSprite(GuiPipeline.TEXTURED, active && isHighlighted() ? Theme.CARD.get(true, true) : Theme.INSET, getX(), rowY(), getWidth(), fullHeight);
        int left = getX() + 3;
        boolean single = lines.size() == 1;
        // A one-line row centres its content; rows with several lines start at the top.
        int iconY = single ? rowY() + (fullHeight - 12) / 2 : rowY() + 2;
        if (selected) {
            graphics.outline(getX(), rowY(), getWidth(), fullHeight, Theme.SELECTED);
            graphics.outline(getX() + 1, rowY() + 1, getWidth() - 2, fullHeight - 2, Theme.SELECTED);
        }
        if (item != null) {
            var pose = graphics.pose();
            pose.pushMatrix();
            pose.translate(left, iconY);
            pose.scale(0.75f, 0.75f);
            graphics.item(item, 0, 0);
            pose.popMatrix();
        } else if (icon != null) {
            graphics.blitSprite(GuiPipeline.TEXTURED, icon, left, iconY, 12, 12);
        }
        if (swatchShape != null) {
            Swatch.draw(graphics, swatchShape, left, single ? rowY() + (fullHeight - Swatch.SIZE) / 2 : rowY() + 2, swatchColour);
        }
        left += swatchShape != null ? Swatch.SIZE + 4 : header ? 0 : 15;
        int full = getX() + getWidth() - 3 - left;
        if (locked) {
            graphics.blitSprite(GuiPipeline.TEXTURED, Theme.LOCK, getX() + getWidth() - 3 - 9, single ? rowY() + (fullHeight - 9) / 2 : rowY() + 1, 9, 9);
        }
        int lockW = locked ? 9 + 3 : 0; // the lock sits at the right edge of the first line; follow icon and badge go left of it
        int firstRoom = full - lockW;
        if (following) {
            // The follow icon sits at the right edge of the first line, left of the badge.
            graphics.blitSprite(GuiPipeline.TEXTURED, FollowMarkers.ICON, getX() + getWidth() - 3 - lockW - FOLLOW_ICON, single ? rowY() + (fullHeight - FOLLOW_ICON) / 2 : rowY() + 1, FOLLOW_ICON, FOLLOW_ICON);
            firstRoom -= FOLLOW_ICON + 3;
        }
        int followW = following ? FOLLOW_ICON + 3 : 0;
        if (mounted) {
            // The saddle sits left of the follow icon.
            int mx = getX() + getWidth() - 3 - lockW - followW - MOUNT_ICON;
            int my = single ? rowY() + (fullHeight - MOUNT_ICON) / 2 : rowY() + 1;
            var pose = graphics.pose();
            pose.pushMatrix();
            pose.translate(mx, my);
            pose.scale(MOUNT_ICON / 16f, MOUNT_ICON / 16f);
            graphics.item(SADDLE, 0, 0);
            pose.popMatrix();
            if (dim && !locked) graphics.fill(mx, my, mx + MOUNT_ICON, my + MOUNT_ICON, MOUNT_GREY);
            followW += MOUNT_ICON + 3;
            firstRoom -= MOUNT_ICON + 3;
        }
        if (badge != null) {
            int bw = font.width(badge);
            graphics.text(font, badge.getVisualOrderText(), getX() + getWidth() - 3 - lockW - bw - followW, single ? textY() : rowY() + 2, Theme.MUTED, false);
            firstRoom -= bw + 4;
        }
        drawBars(graphics);
        for (int i = 0; i < lines.size(); i++) {
            graphics.text(font, Ui.fit(lines.get(i), font, i == 0 ? firstRoom : full), left, (single ? textY() : rowY() + 2) + i * 10, i == 0 && active && !dim ? Theme.TEXT : Theme.MUTED, false);
        }
    }

    /** Health bars along the bottom edge: one full width, or several side by side with a gap (a camel pair). */
    private void drawBars(GuiGraphicsExtractor graphics) {
        if (bars.isEmpty()) return;
        int by = rowY() + fullHeight - 5;
        int from = getX() + 3;
        int total = getWidth() - 6;
        int gap = 2;
        int each = (total - gap * (bars.size() - 1)) / bars.size();
        for (int i = 0; i < bars.size(); i++) {
            int bx = from + i * (each + gap);
            ScrollList.Bar bar = bars.get(i);
            graphics.fill(bx, by, bx + each, by + 3, dim ? 0xFF8A8070 : 0xFF2B2118);
            int filled = Math.round(each * Math.max(0f, Math.min(1f, bar.fraction())));
            if (filled > 0) graphics.fill(bx, by, bx + filled, by + 3, dim ? 0xFFB0A590 : bar.colour());
        }
    }
}
