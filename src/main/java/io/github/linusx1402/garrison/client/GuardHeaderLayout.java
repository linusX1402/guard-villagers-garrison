package io.github.linusx1402.garrison.client;

/**
 * The fixed measures of a guard's details header: the block under the name line that holds the role, the hearts and the guard type
 * on the left and the 3D preview on the right. Pure, so the sizes can be tested. They never depend on the guard, so the preview has
 * the same size for every duty.
 */
public final class GuardHeaderLayout {
    private GuardHeaderLayout() {}

    /** Ten hearts: 9 px for the first, 8 px for each of the other nine. */
    public static final int LEFT_COLUMN_W = 81;
    /** Space between the hearts' column and the preview. */
    public static final int PREVIEW_GAP = 6;
    /** A column narrower than this shows no preview. */
    public static final int MIN_COLUMN_FOR_PREVIEW = 150;
    /** Windows lower than this (GUI pixels) use the short block. */
    public static final int LOW_WINDOW = 300;
    public static final int BLOCK_H = 70;
    public static final int BLOCK_H_LOW = 48;

    public static int blockHeight(int guiHeight) {
        return guiHeight < LOW_WINDOW ? BLOCK_H_LOW : BLOCK_H;
    }

    public static boolean showsPreview(boolean hostShowsPreview, int columnW) {
        return hostShowsPreview && columnW >= MIN_COLUMN_FOR_PREVIEW;
    }

    /** Width of the preview: from the hearts' column plus the gap to the right edge. */
    public static int previewWidth(int columnW) {
        return columnW - LEFT_COLUMN_W - PREVIEW_GAP;
    }

    /** y of the guard type line inside the block: below the role line and two rows of hearts (extra ones, absorption). */
    public static final int KIND_LINE = 12 + 21;

    /** Hearts rows the fixed layout has room for; every row beyond this pushes the rest of the header down. */
    public static final int FREE_ROWS = 2;

    /** Extra height for the hearts rows beyond {@link #FREE_ROWS}: one {@code rowPitch} each. */
    public static int extraHeight(int heartRows, int rowPitch) {
        return Math.max(0, heartRows - FREE_ROWS) * rowPitch;
    }

    /** y of the guard type line inside the block for this many hearts rows. */
    public static int kindLine(int heartRows, int rowPitch) {
        return KIND_LINE + extraHeight(heartRows, rowPitch);
    }

    /** Height of the block: the fixed one plus the extra hearts rows. The 3D preview keeps {@link #blockHeight}. */
    public static int blockHeight(int guiHeight, int heartRows, int rowPitch) {
        return blockHeight(guiHeight) + extraHeight(heartRows, rowPitch);
    }
}
