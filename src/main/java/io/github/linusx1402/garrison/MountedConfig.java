package io.github.linusx1402.garrison;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Mounted guard tuning. A separate spec while the unmerged order and UI branches own {@link GarrisonConfig}; the keys
 * move there afterwards. Values are read at use time with {@code .get()}; nothing is cached.
 */
public final class MountedConfig {
    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.BooleanValue MOUNTED_GUARDS_IN_VILLAGES;
    public static final ModConfigSpec.IntValue MOUNTED_GUARDS_PER_VILLAGE;
    public static final ModConfigSpec.IntValue MOUNTED_SPAWN_SEARCH_RADIUS;
    public static final ModConfigSpec.IntValue MOUNT_SEARCH_RADIUS;
    public static final ModConfigSpec.IntValue MOUNT_WALK_TIMEOUT_TICKS;
    public static final ModConfigSpec.IntValue REMOUNT_RADIUS;
    public static final ModConfigSpec.IntValue REMOUNT_TIMEOUT_TICKS;
    public static final ModConfigSpec.DoubleValue MOUNTED_SPEED_BONUS;
    public static final ModConfigSpec.IntValue MOUNTED_FOLLOW_START_DISTANCE;
    public static final ModConfigSpec.IntValue MOUNTED_FOLLOW_STOP_DISTANCE;
    public static final ModConfigSpec.IntValue MOUNTED_CATCH_UP_DISTANCE;
    public static final ModConfigSpec.IntValue MOUNTED_FOLLOW_TELEPORT_DISTANCE;
    public static final ModConfigSpec.DoubleValue MOUNTED_DETOUR_FACTOR;
    public static final ModConfigSpec.IntValue MOUNTED_DETOUR_SLACK;
    public static final ModConfigSpec.DoubleValue MOUNTED_AREA_MIN_SHARE;
    public static final ModConfigSpec.IntValue MOUNTED_CHECK_MAX_DISTANCE;
    public static final ModConfigSpec.IntValue MOUNTED_CHECK_CACHE_TICKS;
    public static final ModConfigSpec.IntValue RIDE_BLOCKERS_HIGHLIGHT_SECONDS;
    public static final ModConfigSpec.IntValue RECRUIT_MOUNTED_SURCHARGE;
    public static final ModConfigSpec.DoubleValue SPAWN_ARMOUR_ENCHANT_CHANCE;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment("Mounted guards").push("mounted");

        MOUNTED_GUARDS_IN_VILLAGES = b.comment("Villages with a horse pen holding a horse get mounted guards.")
                .define("mountedGuardsInVillages", true);
        MOUNTED_GUARDS_PER_VILLAGE = b.comment("Mounted guards per village (one per horse piece, up to this number).")
                .defineInRange("mountedGuardsPerVillage", 1, 0, 16);
        MOUNTED_SPAWN_SEARCH_RADIUS = b.comment("Blocks searched around the pen for a spawn spot.")
                .defineInRange("mountedSpawnSearchRadius", 8, 1, 32);
        MOUNT_SEARCH_RADIUS = b.comment("What counts as nearby for the Mount order, in blocks.")
                .defineInRange("mountSearchRadius", 16, 1, 64);
        MOUNT_WALK_TIMEOUT_TICKS = b.comment("Ticks a guard may walk to its horse before the Mount order is given up.")
                .defineInRange("mountWalkTimeoutTicks", 400, 20, 24000);
        REMOUNT_RADIUS = b.comment("The horse must be this close (blocks) for the self-remount after an unseat.")
                .defineInRange("remountRadius", 6, 1, 32);
        REMOUNT_TIMEOUT_TICKS = b.comment("Ticks of the remount window after an unseat.")
                .defineInRange("remountTimeoutTicks", 200, 1, 24000);
        MOUNTED_SPEED_BONUS = b.comment("Extra horse speed on top of the base mod's compensator.")
                .defineInRange("mountedSpeedBonus", 0.4, 0.0, 5.0);
        MOUNTED_FOLLOW_START_DISTANCE = b.comment("A mounted guard starts following at this distance (blocks).")
                .defineInRange("mountedFollowStartDistance", 10, 1, 128);
        MOUNTED_FOLLOW_STOP_DISTANCE = b.comment("A mounted guard stops following at this distance (blocks).")
                .defineInRange("mountedFollowStopDistance", 5, 1, 128);
        MOUNTED_CATCH_UP_DISTANCE = b.comment("Above this distance (blocks) a mounted follower catches up at higher speed.")
                .defineInRange("mountedCatchUpDistance", 20, 1, 256);
        MOUNTED_FOLLOW_TELEPORT_DISTANCE = b.comment("Above this distance (blocks) the horse and its rider are teleported to the player.")
                .defineInRange("mountedFollowTeleportDistance", 32, 1, 512);
        MOUNTED_DETOUR_FACTOR = b.comment("Path checker: allowed horse path length compared with the foot path.")
                .defineInRange("mountedDetourFactor", 1.5, 1.0, 10.0);
        MOUNTED_DETOUR_SLACK = b.comment("Path checker: extra blocks allowed per leg.")
                .defineInRange("mountedDetourSlack", 8, 0, 128);
        MOUNTED_AREA_MIN_SHARE = b.comment("Path checker: share of an area that must be rideable (0.5 = half).")
                .defineInRange("mountedAreaMinShare", 0.5, 0.0, 1.0);
        MOUNTED_CHECK_MAX_DISTANCE = b.comment("Post check: largest distance (blocks) for the reachability search.")
                .defineInRange("mountedCheckMaxDistance", 96, 8, 512);
        MOUNTED_CHECK_CACHE_TICKS = b.comment("Path checker: how long a result is cached, in ticks.")
                .defineInRange("mountedCheckCacheTicks", 1200, 0, 72000);
        RIDE_BLOCKERS_HIGHLIGHT_SECONDS = b.comment("How long blocks that stop a horse stay highlighted, in seconds.")
                .defineInRange("rideBlockersHighlightSeconds", 30, 1, 600);
        RECRUIT_MOUNTED_SURCHARGE = b.comment("Extra emeralds for recruiting a mounted guard.")
                .defineInRange("recruitMountedSurcharge", 6, 0, 64);
        SPAWN_ARMOUR_ENCHANT_CHANCE = b.comment("Chance that the horse armour of a spawned village mounted guard carries one custom horse armour enchantment (level I). At most 5%.")
                .defineInRange("spawnArmourEnchantChance", 0.05, 0.0, 0.05);

        b.pop();
        SPEC = b.build();
    }

    private MountedConfig() {}
}
