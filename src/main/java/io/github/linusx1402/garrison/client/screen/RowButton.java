package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.highlight.FollowMarkers;
import io.github.linusx1402.garrison.client.screen.widget.Swatch;
import io.github.linusx1402.garrison.client.RowWidths;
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
    private final ScrollList.@Nullable Compact compact;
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
        this.compact = row.compact();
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
        if (compact != null) {
            extractCompact(graphics);
            return;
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
        for (int i = 0; i < lines.size(); i++) {
            graphics.text(font, Ui.fit(lines.get(i), font, i == 0 ? firstRoom : full), left, (single ? textY() : rowY() + 2) + i * 10, i == 0 && active && !dim ? Theme.TEXT : Theme.MUTED, false);
        }
    }

    private static final int BAR_W = 26;
    private static final int WARN_W = 6;

    /**
     * The one-line compact guard row: role icon, name, place, then at the right stuck mark, follow and saddle icons, lock and the
     * health bar(s). Widths come from {@link RowWidths}; texts are cut with an ellipsis and never run under the icons.
     */
    private void extractCompact(GuiGraphicsExtractor graphics) {
        ScrollList.Compact c = compact;
        int cy = rowY() + fullHeight / 2;
        int left = getX() + 3;
        if (item != null) {
            var pose = graphics.pose();
            pose.pushMatrix();
            pose.translate(left, cy - 6);
            pose.scale(0.75f, 0.75f);
            graphics.item(item, 0, 0);
            pose.popMatrix();
        } else if (icon != null) {
            graphics.blitSprite(GuiPipeline.TEXTURED, icon, left, cy - 6, 12, 12);
        }
        left += 15;
        int right = getX() + getWidth() - 3;
        if (!c.bars().isEmpty()) {
            int n = c.bars().size();
            int bh = n == 1 ? 4 : 3;
            int total = n * bh + (n - 1) * 2;
            int top = cy - total / 2;
            for (int i = 0; i < n; i++) {
                ScrollList.Bar bar = c.bars().get(i);
                int by = top + i * (bh + 2);
                int bx = right - BAR_W;
                graphics.fill(bx, by, bx + BAR_W, by + bh, dim ? 0xFF8A8070 : 0xFF2B2118);
                int filled = Math.round(BAR_W * Math.max(0f, Math.min(1f, bar.fraction())));
                if (filled > 0) graphics.fill(bx, by, bx + filled, by + bh, dim ? 0xFFB0A590 : bar.colour());
            }
            right -= BAR_W + 3;
        }
        if (locked) {
            graphics.blitSprite(GuiPipeline.TEXTURED, Theme.LOCK, right - 9, cy - 4, 9, 9);
            right -= 9 + 3;
        }
        if (mounted) {
            int mx = right - MOUNT_ICON;
            var pose = graphics.pose();
            pose.pushMatrix();
            pose.translate(mx, cy - MOUNT_ICON / 2);
            pose.scale(MOUNT_ICON / 16f, MOUNT_ICON / 16f);
            graphics.item(SADDLE, 0, 0);
            pose.popMatrix();
            if (dim && !locked) graphics.fill(mx, cy - MOUNT_ICON / 2, mx + MOUNT_ICON, cy + MOUNT_ICON / 2, MOUNT_GREY);
            right -= MOUNT_ICON + 3;
        }
        if (following) {
            graphics.blitSprite(GuiPipeline.TEXTURED, FollowMarkers.ICON, right - FOLLOW_ICON, cy - FOLLOW_ICON / 2, FOLLOW_ICON, FOLLOW_ICON);
            right -= FOLLOW_ICON + 3;
        }
        if (c.stuck()) {
            graphics.text(font, "!", right - WARN_W + 1, cy - 4, Theme.WARNING, false);
            right -= WARN_W + 3;
        }
        int free = right - left;
        int sepW = font.width(" & ");
        int[] needs = new int[c.names().size()];
        for (int i = 0; i < needs.length; i++) needs[i] = font.width(c.names().get(i));
        int nameNeed = 0;
        for (int need : needs) nameNeed += need;
        nameNeed += sepW * (needs.length - 1);
        RowWidths.Split split = RowWidths.split(free, nameNeed, font.width(c.place()), 4);
        int textColour = active && !dim ? Theme.TEXT : Theme.MUTED;
        int ty = cy - 4;
        if (needs.length == 1) {
            graphics.text(font, Ui.fit(c.names().get(0), font, split.name()), left, ty, textColour, false);
        } else {
            int[] parts = RowWidths.evenShares(split.name() - sepW * (needs.length - 1), needs);
            int x = left;
            for (int i = 0; i < needs.length; i++) {
                if (i > 0) {
                    graphics.text(font, " & ", x, ty, Theme.MUTED, false);
                    x += sepW;
                }
                graphics.text(font, Ui.fit(c.names().get(i), font, parts[i]), x, ty, textColour, false);
                x += parts[i];
            }
        }
        if (split.place() > 0) {
            graphics.text(font, Ui.fit(c.place(), font, split.place()), left + split.name() + 4, ty, Theme.MUTED, false);
        }
    }
}
