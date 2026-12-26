package io.github.linusx1402.garrison.config;

import io.github.linusx1402.garrison.GarrisonConfig;
import java.math.BigDecimal;
import java.math.RoundingMode;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Config values for text shown to players (help, tooltips). Reads the live value when the config is loaded (in a world;
 * on a remote server these are the server's values, synced on join) and falls back to the default otherwise, for
 * example in the main menu, where {@code .get()} would throw.
 */
public final class LiveConfig {
    private LiveConfig() {}

    /** The live value, or the default when the config is not loaded. */
    public static <T> T get(ModConfigSpec.ConfigValue<T> value) {
        if (GarrisonConfig.SPEC.isLoaded()) {
            try {
                return value.get();
            } catch (IllegalStateException | NullPointerException e) {
                // not loaded after all (unloaded between the check and the read): use the default
            }
        }
        return value.getDefault();
    }

    /** A whole number as text, e.g. 25 → "25". */
    public static String number(ModConfigSpec.IntValue value) {
        return Integer.toString(get(value));
    }

    /** A decimal value without trailing zeros, e.g. 100.0 → "100", 0.25 → "0.25". */
    public static String number(ModConfigSpec.DoubleValue value) {
        return format(get(value), 2);
    }

    /** A tick count in seconds, e.g. 2400 → "120", 30 → "1.5". */
    public static String seconds(ModConfigSpec.IntValue ticks) {
        return format(get(ticks) / 20.0, 1);
    }

    /** A tick count in minutes, e.g. 2400 → "2", 6000 → "5", 3000 → "2.5". */
    public static String minutes(ModConfigSpec.IntValue ticks) {
        return format(get(ticks) / 1200.0, 1);
    }

    /** At most {@code decimals} decimals, no trailing zeros, '.' as separator. */
    static String format(double v, int decimals) {
        return BigDecimal.valueOf(v).setScale(decimals, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }
}
