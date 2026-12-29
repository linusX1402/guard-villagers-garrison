package io.github.linusx1402.garrison.client.screen.help;

/**
 * The size maths of the help widgets, with no Minecraft types so it can be unit tested. The widgets ({@link HelpWidgets},
 * {@link HelpEnchantCard}) pass in what the font measured (line counts, pixel widths) and get sizes back.
 */
public final class HelpLayout {
    /** Height of one text line in pixels (same as the ink text widget). */
    public static final int LINE = 10;
    /** Gap below a block, in pixels (what Ui.text adds). */
    public static final int GAP_BELOW = 2;
    /** Item icon size in an icon row. */
    public static final int ICON = 16;
    /** Space between a left column (icon, number, key cap) and the text. */
    public static final int COLUMN_GAP = 4;
    /** Padding inside an inset frame. */
    public static final int INSET_PAD = 6;
    /** Side of the enchanted book on a card. */
    public static final int CARD_ICON = 24;
    /** Padding left and right of a key name inside its cap. */
    public static final int CAP_PAD = 3;
    /** Height of a key cap. */
    public static final int CAP_H = 12;
    /** Width reserved for the bullet in a bullet list. */
    public static final int BULLET_W = 8;

    private HelpLayout() {}

    /** Height of {@code lines} wrapped lines (at least one). */
    public static int textHeight(int lines) {
        return Math.max(1, lines) * LINE;
    }

    /** Width left for the text of a row whose left column is {@code left} wide. */
    public static int textWidth(int total, int left) {
        return Math.max(1, total - left - COLUMN_GAP);
    }

    /** Height of an icon row: the bold label line(s) plus the text, but never less than the icon. */
    public static int iconRowHeight(int labelLines, int textLines) {
        return Math.max(ICON, textHeight(labelLines) + (textLines > 0 ? textHeight(textLines) : 0));
    }

    /** Height of one numbered step or key row given its wrapped line count and the minimum height of its left column. */
    public static int rowHeight(int textLines, int minHeight) {
        return Math.max(minHeight, textHeight(textLines));
    }

    /** Width of the number column of a list of {@code count} steps ("10." is wider than "9."). */
    public static int numberColumn(int count, int digitWidth, int dotWidth) {
        return String.valueOf(Math.max(1, count)).length() * digitWidth + dotWidth;
    }

    /** Width of the key cap column: the widest key name plus padding, never more than half of the total width. */
    public static int keyColumn(int widestKeyText, int total) {
        return Math.min(widestKeyText + 2 * CAP_PAD, Math.max(CAP_PAD * 2 + 1, total / 2));
    }

    /** Height of an inset frame around content that is {@code content} high. */
    public static int insetHeight(int content) {
        return content + 2 * INSET_PAD;
    }

    /** Width available inside an inset of width {@code total}. */
    public static int insetInner(int total) {
        return Math.max(1, total - 2 * INSET_PAD);
    }

    /** Height of an enchantment card: the book and text side by side, then the values underneath, plus padding. */
    public static int cardHeight(int textLines, int valueLines) {
        int top = Math.max(CARD_ICON, textHeight(textLines));
        return insetHeight(top + (valueLines > 0 ? 2 + valueLines * LINE : 0));
    }
}
