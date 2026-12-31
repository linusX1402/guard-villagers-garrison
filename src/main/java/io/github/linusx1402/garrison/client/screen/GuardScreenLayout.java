package io.github.linusx1402.garrison.client.screen;

/** The vertical arithmetic of the guard inventory screen: the right box ends on the line where the player inventory ends. */
final class GuardScreenLayout {
    /** Panel padding under the last inventory slot frame. */
    static final int BOTTOM_PAD = 8;
    private static final int STATUS_GAP = 6;
    private static final int STATUS_UP = 17;

    private GuardScreenLayout() {}

    /** The y where the player inventory (and so the right box) ends. */
    static int bottomLine(int top, int imageHeight) {
        return top + imageHeight - BOTTOM_PAD;
    }

    /** Where the status text starts, only meaningful while a status is shown. */
    static int statusY(int bottomLine) {
        return bottomLine - STATUS_UP;
    }

    /** The y where the scrolling content ends: on the bottom line, above the ride button and the status when shown. */
    static int contentBottom(int bottomLine, boolean hasStatus, int rideButtonH) {
        int bottom = hasStatus ? statusY(bottomLine) - STATUS_GAP : bottomLine;
        return bottom - (rideButtonH > 0 ? rideButtonH + 2 : 0);
    }
}
