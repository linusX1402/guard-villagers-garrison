package io.github.linusx1402.garrison.client.screen;

/**
 * Where the player wants a scrolling page to be, apart from where it is shown. A layout that has less to scroll for a moment
 * (a status line gone, a shorter page between two rebuilds) cuts the shown offset back but not the wanted one, so the page
 * returns to where the player left it. Only the player scrolling, or a change of page or tab, changes the wanted offset.
 * Pure, so the rules can be tested.
 */
final class ScrollIntent {
    /** A screen reopened for the same thing within this time gets the old offset back. */
    static final long REMEMBER_MS = 3000;

    private static String rememberedKey;
    private static int rememberedScroll;
    private static long rememberedAt;

    private int wanted;
    private int shown;

    /** Lays out with the room there is: the shown offset is the wanted one cut to {@code 0..max}. */
    int apply(int max) {
        shown = Math.max(0, Math.min(max, wanted));
        return shown;
    }

    /** The player scrolled by {@code delta} from what they see. */
    void scrollBy(int delta) {
        wanted = Math.max(0, shown + delta);
    }

    /** A change of page or tab: start at the top. */
    void reset() {
        wanted = 0;
        shown = 0;
    }

    /** Set from outside (a picker that restores its place); applied on the next layout. */
    void set(int scroll) {
        wanted = Math.max(0, scroll);
    }

    int shown() {
        return shown;
    }

    int wanted() {
        return wanted;
    }

    /** Remembers the wanted offset for {@code key}, for a new screen instance of the same thing. */
    void remember(String key, long now) {
        rememberedKey = key;
        rememberedScroll = wanted;
        rememberedAt = now;
    }

    /** Takes back the remembered offset when it was stored for {@code key} a moment ago. */
    void recall(String key, long now) {
        if (key.equals(rememberedKey) && now - rememberedAt <= REMEMBER_MS) wanted = rememberedScroll;
    }

    static void forgetRemembered() {
        rememberedKey = null;
    }
}
