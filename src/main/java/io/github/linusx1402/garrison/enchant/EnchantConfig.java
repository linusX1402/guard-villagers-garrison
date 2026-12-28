package io.github.linusx1402.garrison.enchant;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Enchantment tuning. Values are read at use time with {@code .get()}; nothing is cached. */
public final class EnchantConfig {
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.DoubleValue FORCEFUL_VELOCITY_PER_LEVEL;
    public static final ModConfigSpec.DoubleValue ARMOUR_PIERCING_PER_LEVEL;

    public static final ModConfigSpec.DoubleValue CONCUSSIVE_CHANCE_BASE;
    public static final ModConfigSpec.DoubleValue CONCUSSIVE_CHANCE_PER_LEVEL;
    public static final ModConfigSpec.IntValue CONCUSSIVE_STUN_TICKS_BASE;
    public static final ModConfigSpec.IntValue CONCUSSIVE_STUN_TICKS_PER_LEVEL;
    public static final ModConfigSpec.DoubleValue CONCUSSIVE_SHIELD_DISABLE_SECONDS;
    public static final ModConfigSpec.DoubleValue STUN_IMMUNITY_SECONDS;
    public static final ModConfigSpec.DoubleValue CONCUSSIVE_KNOCKBACK;

    public static final ModConfigSpec.DoubleValue BRACE_DAMAGE_PER_LEVEL;
    public static final ModConfigSpec.DoubleValue BRACE_SPEED_STEP;
    public static final ModConfigSpec.DoubleValue BRACE_CAP_PER_LEVEL;
    public static final ModConfigSpec.DoubleValue IMPALING_CHARGE_BONUS_PER_LEVEL;

    public static final ModConfigSpec.DoubleValue WAR_BARDING_KNOCKBACK_RESIST_PER_LEVEL;
    public static final ModConfigSpec.DoubleValue WAR_BARDING_CHARGE_REDUCTION_PER_LEVEL_ABOVE_FIRST;
    public static final ModConfigSpec.DoubleValue WAR_BARDING_CHARGE_MIN_SPEED;

    public static final ModConfigSpec.DoubleValue RAID_PILLAGER_EXTRA_ENCHANT_CHANCE;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();

        b.comment("Crossbow enchantments").push("crossbow");
        FORCEFUL_VELOCITY_PER_LEVEL = b.comment("Forceful: extra bolt velocity per level, as a fraction (0.20 = +20% per level).")
                .defineInRange("forcefulVelocityPerLevel", 0.20, 0.0, 2.0);
        ARMOUR_PIERCING_PER_LEVEL = b.comment("Armour Piercing: armour points ignored per level.")
                .defineInRange("armourPiercingPerLevel", 2.0, 0.0, 20.0);
        b.pop();

        b.comment("Shield enchantments").push("shield");
        CONCUSSIVE_CHANCE_BASE = b.comment("Concussive Guard: chance to stun the attacker when a melee hit is blocked, at level I.")
                .defineInRange("concussiveChanceBase", 0.25, 0.0, 1.0);
        CONCUSSIVE_CHANCE_PER_LEVEL = b.comment("Concussive Guard: extra chance per level above the first (L1 25%, L2 40%, L3 55%).")
                .defineInRange("concussiveChancePerLevel", 0.15, 0.0, 1.0);
        CONCUSSIVE_STUN_TICKS_BASE = b.comment("Concussive Guard: stun duration in ticks at level I (8 = 0.4 s).")
                .defineInRange("concussiveStunTicksBase", 8, 1, 600);
        CONCUSSIVE_STUN_TICKS_PER_LEVEL = b.comment("Concussive Guard: extra stun ticks per level above the first.")
                .defineInRange("concussiveStunTicksPerLevel", 6, 0, 600);
        CONCUSSIVE_SHIELD_DISABLE_SECONDS = b.comment("Concussive Guard: seconds the shield is disabled after it triggered.")
                .defineInRange("concussiveShieldDisableSeconds", 2.0, 0.0, 60.0);
        STUN_IMMUNITY_SECONDS = b.comment("Seconds a stunned target cannot be stunned again.")
                .defineInRange("stunImmunitySeconds", 1.5, 0.0, 60.0);
        CONCUSSIVE_KNOCKBACK = b.comment("Concussive Guard: knockback applied to the stunned attacker.")
                .defineInRange("concussiveKnockback", 0.8, 0.0, 5.0);
        b.pop();

        b.comment("Spear enchantments").push("spear");
        BRACE_DAMAGE_PER_LEVEL = b.comment("Brace: bonus damage per level for every speed step of the target closing in on the wielder.")
                .defineInRange("braceDamagePerLevel", 0.5, 0.0, 20.0);
        BRACE_SPEED_STEP = b.comment("Brace: size of one speed step, in blocks per tick.")
                .defineInRange("braceSpeedStep", 0.1, 0.001, 5.0);
        BRACE_CAP_PER_LEVEL = b.comment("Brace: largest bonus damage per level.")
                .defineInRange("braceCapPerLevel", 3.0, 0.0, 50.0);
        IMPALING_CHARGE_BONUS_PER_LEVEL = b.comment("Impaling Charge: extra Brace bonus per level, as a fraction (0.25 = +25% per level).")
                .defineInRange("impalingChargeBonusPerLevel", 0.25, 0.0, 10.0);
        b.pop();

        b.comment("Horse armour enchantments").push("horse");
        WAR_BARDING_KNOCKBACK_RESIST_PER_LEVEL = b.comment("War Barding: knockback resistance per level (the total is capped at 1).")
                .defineInRange("warBardingKnockbackResistPerLevel", 0.2, 0.0, 1.0);
        WAR_BARDING_CHARGE_REDUCTION_PER_LEVEL_ABOVE_FIRST = b.comment("War Barding: damage reduction while charging, per level above the first (II -10%, III -20%).")
                .defineInRange("warBardingChargeReductionPerLevelAboveFirst", 0.1, 0.0, 1.0);
        WAR_BARDING_CHARGE_MIN_SPEED = b.comment("War Barding: horizontal speed in blocks per tick from which a ridden horse counts as charging.")
                .defineInRange("warBardingChargeMinSpeed", 0.3, 0.0, 5.0);
        b.pop();

        b.comment("Mobs").push("mobs");
        RAID_PILLAGER_EXTRA_ENCHANT_CHANCE = b.comment("Extra chance that a raid pillager's weapon is enchanted.")
                .defineInRange("raidPillagerExtraEnchantChance", 0.10, 0.0, 1.0);
        b.pop();

        SPEC = b.build();
    }

    private EnchantConfig() {}
}
