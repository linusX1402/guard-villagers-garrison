package io.github.linusx1402.garrison.client.screen;

import net.minecraft.network.chat.Component;

/** Pure text and count helpers of the effect row. */
public final class EffectRowText {
    private EffectRowText() {}

    /** Time left as {@code m:ss} (minutes are not capped); a part of a second rounds up. */
    public static String time(int ticksLeft) {
        int seconds = (Math.max(0, ticksLeft) + 19) / 20;
        return seconds / 60 + ":" + String.format("%02d", seconds % 60);
    }

    /** The level for an amplifier like vanilla: nothing for level 1, a roman numeral up to X, else the number. */
    public static Component level(int amplifier) {
        if (amplifier <= 0) return Component.empty();
        if (amplifier <= 9) return Component.translatable("enchantment.level." + (amplifier + 1));
        return Component.literal(Integer.toString(amplifier + 1));
    }

    /** How many effects get their own icon: all when they fit, else one cell less so "+N" has room. */
    public static int shown(int total, int capacity) {
        return total <= capacity ? total : Math.max(0, capacity - 1);
    }
}
