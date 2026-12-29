package io.github.linusx1402.garrison.client.screen.help;

import io.github.linusx1402.garrison.enchant.EnchantConfig;
import java.math.BigDecimal;
import java.math.RoundingMode;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * The numbers on the enchantment cards of the help book. The pure methods only format; {@link #args} reads the values from
 * {@link EnchantConfig}. Values that only exist in the enchantment data files (heavy draw, galloping, leaping, fording, the
 * level count) stay in the lang text; HelpEnchantValuesTest compares that text with the JSON files.
 */
public final class HelpEnchantValues {
    private HelpEnchantValues() {}

    /** At most 2 decimals, no trailing zeros. */
    public static String num(double v) {
        return BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    /** {@code base, base+step, base+2*step} (levels I to III) as "a / b / c". */
    public static String levels(double base, double step, double scale, String suffix) {
        return num((base) * scale) + suffix + " / " + num((base + step) * scale) + suffix + " / " + num((base + 2 * step) * scale) + suffix;
    }

    /** A fraction per level as percent for levels I to III, e.g. 0.2 gives "20% / 40% / 60%". */
    public static String percentPerLevel(double fraction) {
        return levels(fraction, fraction, 100, "%");
    }

    /** A plain amount per level for levels I to III, e.g. 3 gives "3 / 6 / 9". */
    public static String amountPerLevel(double perLevel) {
        return levels(perLevel, perLevel, 1, "");
    }

    /** A chance with a base at level I and a step above, e.g. 0.25 and 0.15 give "25% / 40% / 55%". */
    public static String percentSteps(double base, double stepAbove) {
        return levels(base, stepAbove, 100, "%");
    }

    /** Stun duration for levels I to III from ticks, e.g. 8 and 6 give "0.4 / 0.7 / 1". */
    public static String secondsSteps(int baseTicks, int stepTicks) {
        return levels(baseTicks, stepTicks, 1 / 20.0, "");
    }

    private static double live(ModConfigSpec.DoubleValue v) {
        if (EnchantConfig.SPEC.isLoaded()) {
            try {
                return v.get();
            } catch (IllegalStateException | NullPointerException e) {
                // unloaded between check and read: fall back to the default
            }
        }
        return v.getDefault();
    }

    private static int live(ModConfigSpec.IntValue v) {
        if (EnchantConfig.SPEC.isLoaded()) {
            try {
                return v.get();
            } catch (IllegalStateException | NullPointerException e) {
                // see above
            }
        }
        return v.getDefault();
    }

    /** The format arguments of the card texts of one enchantment ({@code ench.<key>.values} and {@code ench.<key>.tip}). */
    public static Object[] args(String key) {
        return switch (key) {
            case "brace" -> new Object[] {amountPerLevel(live(EnchantConfig.BRACE_CAP_PER_LEVEL))};
            case "impaling_charge" -> new Object[] {percentPerLevel(live(EnchantConfig.IMPALING_CHARGE_BONUS_PER_LEVEL))};
            case "forceful" -> new Object[] {percentPerLevel(live(EnchantConfig.FORCEFUL_VELOCITY_PER_LEVEL))};
            case "armour_piercing" -> new Object[] {amountPerLevel(live(EnchantConfig.ARMOUR_PIERCING_PER_LEVEL))};
            case "concussive_guard" -> new Object[] {
                percentSteps(live(EnchantConfig.CONCUSSIVE_CHANCE_BASE), live(EnchantConfig.CONCUSSIVE_CHANCE_PER_LEVEL)),
                secondsSteps(live(EnchantConfig.CONCUSSIVE_STUN_TICKS_BASE), live(EnchantConfig.CONCUSSIVE_STUN_TICKS_PER_LEVEL)),
                num(live(EnchantConfig.CONCUSSIVE_SHIELD_DISABLE_SECONDS)),
                num(live(EnchantConfig.STUN_IMMUNITY_SECONDS))};
            case "war_barding" -> new Object[] {
                percentPerLevel(live(EnchantConfig.WAR_BARDING_KNOCKBACK_RESIST_PER_LEVEL)),
                levels(0, live(EnchantConfig.WAR_BARDING_CHARGE_REDUCTION_PER_LEVEL_ABOVE_FIRST), 100, "%")};
            default -> new Object[0];
        };
    }
}
