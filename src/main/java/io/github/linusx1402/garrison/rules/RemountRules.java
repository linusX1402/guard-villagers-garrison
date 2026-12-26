package io.github.linusx1402.garrison.rules;

/** The remount window after an unseat, counted from the unseat itself (not from the end of a fight). */
public final class RemountRules {
    private RemountRules() {}

    /** True while {@code now} is within {@code timeout} ticks of a real unseat ({@code unseatedAt > 0}). */
    public static boolean inWindow(long now, long unseatedAt, long timeout) {
        return unseatedAt > 0 && now >= unseatedAt && now - unseatedAt <= timeout;
    }
}
