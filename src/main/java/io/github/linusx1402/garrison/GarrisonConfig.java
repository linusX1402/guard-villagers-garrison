package io.github.linusx1402.garrison;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Gameplay config, registered as a SYNCED config (NeoForge's server config, sent to every client that joins). Values
 * are read at use time with {@code .get()}; nothing is cached. Outside a running world the spec is not loaded and
 * {@code .get()} throws, so help text reads values through {@link io.github.linusx1402.garrison.config.LiveConfig}.
 * Every value and section has a translation key {@code guardvillagersgarrison.configuration.<section>[.<name>]} for
 * NeoForge's config screen (Mods list, Config).
 */
public final class GarrisonConfig {
    /** Prefix of every translation key of this config. */
    public static final String LANG_PREFIX = "guardvillagersgarrison.configuration.";

    public static final ModConfigSpec SPEC;

    // Reputation and rank
    public static final ModConfigSpec.DoubleValue REPUTATION_THRESHOLD;
    public static final ModConfigSpec.DoubleValue REPUTATION_MIN;
    public static final ModConfigSpec.DoubleValue HOSTILE_REPUTATION;
    public static final ModConfigSpec.DoubleValue REPUTATION_MAX;
    public static final ModConfigSpec.DoubleValue REWARD_TRADE;
    public static final ModConfigSpec.DoubleValue REWARD_HOSTILE_KILL;
    public static final ModConfigSpec.DoubleValue REWARD_CURE;
    public static final ModConfigSpec.DoubleValue REWARD_RAID_FIRST;
    public static final ModConfigSpec.DoubleValue REWARD_RAID_PER_LEVEL;
    public static final ModConfigSpec.DoubleValue PENALTY_HURT;
    public static final ModConfigSpec.DoubleValue PENALTY_KILL;

    // Diminishing returns: factor applied per action, recovery per in-game day
    public static final ModConfigSpec.DoubleValue DECAY_TRADE;
    public static final ModConfigSpec.DoubleValue RECOVERY_TRADE;
    public static final ModConfigSpec.DoubleValue DECAY_KILL;
    public static final ModConfigSpec.DoubleValue RECOVERY_KILL;
    public static final ModConfigSpec.DoubleValue DECAY_CURE;
    public static final ModConfigSpec.DoubleValue RECOVERY_CURE;
    public static final ModConfigSpec.DoubleValue DECAY_RAID_SAME_VILLAGE;
    public static final ModConfigSpec.DoubleValue DECAY_RAID_ELSEWHERE;
    public static final ModConfigSpec.DoubleValue RECOVERY_RAID_PER_DAY;
    public static final ModConfigSpec.DoubleValue DECAY_VILLAGE_HELP;
    public static final ModConfigSpec.DoubleValue RECOVERY_VILLAGE_HELP;
    public static final ModConfigSpec.DoubleValue DECAY_FLOOR;

    // Service requirement
    public static final ModConfigSpec.IntValue KILLS_FOR_SERVICE;

    // Chase limits (blocks beyond the territory before a guard drops its target)
    public static final ModConfigSpec.IntValue CHASE_AREA;
    public static final ModConfigSpec.IntValue CHASE_HOME;
    public static final ModConfigSpec.IntValue CHASE_POST;
    public static final ModConfigSpec.IntValue CHASE_PATROL;
    public static final ModConfigSpec.BooleanValue HELP_ENABLED;
    public static final ModConfigSpec.IntValue HELP_RANGE;
    public static final ModConfigSpec.IntValue HELP_MAX_HELPERS;
    public static final ModConfigSpec.IntValue HELP_COOLDOWN_TICKS;
    public static final ModConfigSpec.IntValue HELP_DURATION_TICKS;
    public static final ModConfigSpec.IntValue HELP_ARRIVE_DISTANCE;
    public static final ModConfigSpec.BooleanValue HORN_ENABLED;
    public static final ModConfigSpec.BooleanValue HORN_EFFECTS;
    public static final ModConfigSpec.IntValue HORN_EFFECT_SECONDS;
    public static final ModConfigSpec.IntValue SMITH_GUARDS_PER_DAY;
    public static final ModConfigSpec.DoubleValue SMITH_SHARE_NOVICE;
    public static final ModConfigSpec.DoubleValue SMITH_SHARE_APPRENTICE;
    public static final ModConfigSpec.DoubleValue SMITH_SHARE_JOURNEYMAN;
    public static final ModConfigSpec.DoubleValue SMITH_SHARE_EXPERT;
    public static final ModConfigSpec.DoubleValue SMITH_SHARE_MASTER;
    public static final ModConfigSpec.IntValue HORN_RANGE;
    public static final ModConfigSpec.IntValue HORN_COOLDOWN_TICKS;
    public static final ModConfigSpec.IntValue HORN_MAX_HELPERS;
    public static final ModConfigSpec.DoubleValue HORN_SPAWN_CHANCE;
    public static final ModConfigSpec.BooleanValue RETREAT_ENABLED;
    public static final ModConfigSpec.IntValue RETREAT_BELOW_PERCENT;
    public static final ModConfigSpec.IntValue RETREAT_RETURN_PERCENT;
    public static final ModConfigSpec.IntValue RETREAT_MAX_DISTANCE;
    public static final ModConfigSpec.IntValue RETREAT_LEASH;
    public static final ModConfigSpec.IntValue RETREAT_GIVE_UP_SECONDS;
    public static final ModConfigSpec.BooleanValue TARGET_SWITCHING;
    public static final ModConfigSpec.BooleanValue CASTER_FOCUS;
    public static final ModConfigSpec.BooleanValue COMBAT_POTIONS;
    public static final ModConfigSpec.BooleanValue FIRE_RESISTANCE_POTIONS;
    public static final ModConfigSpec.IntValue REPLENISH_MIN_DAYS;
    public static final ModConfigSpec.IntValue REPLENISH_MAX_DAYS;
    public static final ModConfigSpec.IntValue REPLENISH_CLEAR_RADIUS;

    // Distances
    public static final ModConfigSpec.IntValue HOME_RADIUS;
    public static final ModConfigSpec.IntValue CLAIM_LONG_TRIP_CHANCE;
    public static final ModConfigSpec.BooleanValue AUTO_DETECT_VILLAGES;
    public static final ModConfigSpec.IntValue OWNED_SETTLEMENT_LIMIT;
    public static final ModConfigSpec.IntValue CLAIM_PRICE;
    public static final ModConfigSpec.BooleanValue MANAGERS_MAY_REMOVE_GUARDS;
    public static final ModConfigSpec.IntValue MAX_RETURN_DISTANCE;
    public static final ModConfigSpec.IntValue SCROLL_ORDER_RANGE;
    public static final ModConfigSpec.IntValue CROSSBOW_RANGE;

    // Duty: stuck guards, followers without a leader, patrol spacing
    public static final ModConfigSpec.IntValue STUCK_AFTER_FAILURES;
    public static final ModConfigSpec.IntValue STUCK_RETRY_TICKS;
    public static final ModConfigSpec.IntValue FOLLOW_HOLD_TIMEOUT_TICKS;
    public static final ModConfigSpec.IntValue MAX_PATROL_SPACING;
    public static final ModConfigSpec.IntValue MAX_PATH_SEARCHES_PER_TICK;
    public static final ModConfigSpec.DoubleValue GUARD_TOP_SPEED;
    public static final ModConfigSpec.DoubleValue GUARD_REPAIR_THRESHOLD;
    public static final ModConfigSpec.DoubleValue GUARD_REPAIR_AMOUNT;
    public static final ModConfigSpec.IntValue GUARD_REPAIR_RANGE;
    public static final ModConfigSpec.IntValue GUARD_REPAIR_COOLDOWN_TICKS;

    // Saved data and caches
    public static final ModConfigSpec.IntValue TOMBSTONE_DAYS;
    public static final ModConfigSpec.IntValue NO_VILLAGE_CACHE_TICKS;
    public static final ModConfigSpec.IntValue ROSTER_STALE_DAYS;
    public static final ModConfigSpec.IntValue ROSTER_UPDATE_TICKS;

    // Settlement levels
    public static final ModConfigSpec.IntValue OUTPOST_MAX_CHUNKS;
    public static final ModConfigSpec.IntValue OUTPOST_MAX_GUARDS;
    public static final ModConfigSpec.IntValue HAMLET_MAX_CHUNKS;
    public static final ModConfigSpec.IntValue HAMLET_MAX_GUARDS;
    public static final ModConfigSpec.DoubleValue HAMLET_REPUTATION;
    public static final ModConfigSpec.IntValue VILLAGE_MAX_CHUNKS;
    public static final ModConfigSpec.IntValue VILLAGE_MAX_GUARDS;
    public static final ModConfigSpec.DoubleValue VILLAGE_REPUTATION;
    public static final ModConfigSpec.IntValue TOWN_MAX_CHUNKS;
    public static final ModConfigSpec.IntValue TOWN_MAX_GUARDS;
    public static final ModConfigSpec.DoubleValue TOWN_REPUTATION;
    public static final ModConfigSpec.IntValue CASTLE_MAX_CHUNKS;
    public static final ModConfigSpec.IntValue CASTLE_MAX_GUARDS;
    public static final ModConfigSpec.DoubleValue CASTLE_REPUTATION;

    // Guard caps, recruiting, converting and strays
    public static final ModConfigSpec.DoubleValue GUARD_HEALTH;
    public static final ModConfigSpec.DoubleValue GUARD_HEALTH_HARD_BONUS;
    public static final ModConfigSpec.IntValue REGEN_DELAY_SECONDS;
    public static final ModConfigSpec.IntValue REGEN_INTERVAL_SECONDS;
    public static final ModConfigSpec.IntValue CLERIC_RAID_HEAL_SECONDS;
    public static final ModConfigSpec.IntValue BELL_BUFF_SECONDS;
    public static final ModConfigSpec.IntValue BELL_BUFF_LEVEL;
    public static final ModConfigSpec.IntValue BELL_BUFF_RADIUS;
    public static final ModConfigSpec.IntValue BELL_BUFF_HOSTILE_RADIUS;
    public static final ModConfigSpec.IntValue BELL_BUFF_COOLDOWN_SECONDS;
    public static final ModConfigSpec.BooleanValue AVOID_PORTALS;
    public static final ModConfigSpec.IntValue PERSONAL_GUARD_CAP;
    public static final ModConfigSpec.DoubleValue RECRUIT_MIN_REPUTATION;
    public static final ModConfigSpec.IntValue RECRUIT_BASE_COST;
    public static final ModConfigSpec.IntValue RECRUIT_COST_STEP;
    public static final ModConfigSpec.IntValue STRAY_RECRUIT_COST;
    public static final ModConfigSpec.IntValue RECRUIT_GEAR_ARMOUR_PERCENT;
    public static final ModConfigSpec.IntValue RECRUIT_GEAR_WEAPON_PERCENT;
    public static final ModConfigSpec.IntValue RECRUIT_GEAR_OFFHAND_PERCENT;
    public static final ModConfigSpec.DoubleValue CONVERT_MIN_REPUTATION;
    public static final ModConfigSpec.IntValue STRAY_SCAN_TICKS;
    public static final ModConfigSpec.IntValue STRAY_VILLAGE_RANGE;
    public static final ModConfigSpec.IntValue FLETCHER_ARROWS_PER_DAY;
    public static final ModConfigSpec.BooleanValue STORE_PICKUP;

    // Camp (Phase 4)
    public static final ModConfigSpec.IntValue CAMP_MAX_RADIUS;
    public static final ModConfigSpec.IntValue CAMP_MAX_POSTS;

    // Village buildings (read when a server starts)
    public static final ModConfigSpec.IntValue COUNT_0;
    public static final ModConfigSpec.IntValue COUNT_1;
    public static final ModConfigSpec.IntValue COUNT_2;
    public static final ModConfigSpec.IntValue COUNT_3;
    public static final ModConfigSpec.IntValue GARRISON_STREET_WEIGHT;
    public static final ModConfigSpec.DoubleValue GARRISON_STREET_PROMOTE;
    public static final ModConfigSpec.IntValue WEIGHT_BARRACKS;
    public static final ModConfigSpec.IntValue WEIGHT_GUARD_TOWER;
    public static final ModConfigSpec.IntValue WEIGHT_ARMOURY;
    public static final ModConfigSpec.IntValue WEIGHT_STABLE;

    // Guards placed by world generation
    public static final ModConfigSpec.IntValue VILLAGE_GUARDS;
    public static final ModConfigSpec.BooleanValue MOUNTED_GUARDS_IN_VILLAGES;
    public static final ModConfigSpec.IntValue MOUNTED_GUARDS_PER_VILLAGE;
    public static final ModConfigSpec.BooleanValue STABLE_GUARD_MOUNTED;
    public static final ModConfigSpec.IntValue MOUNTED_SPAWN_SEARCH_RADIUS;
    public static final ModConfigSpec.IntValue MOUNT_SEARCH_RADIUS;
    public static final ModConfigSpec.IntValue MOUNT_WALK_TIMEOUT_TICKS;
    public static final ModConfigSpec.IntValue REMOUNT_RADIUS;
    public static final ModConfigSpec.IntValue REMOUNT_TIMEOUT_TICKS;
    public static final ModConfigSpec.DoubleValue MOUNTED_SPEED_FACTOR;
    public static final ModConfigSpec.DoubleValue CAMEL_SPEED_FACTOR;
    public static final ModConfigSpec.DoubleValue CAMEL_CHARGE_FACTOR;
    public static final ModConfigSpec.IntValue MOUNTED_RANGED_DISTANCE;
    public static final ModConfigSpec.IntValue MOUNTED_FIGHT_ROOM;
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

    /** Section being built; only used while the static initialiser runs. */
    private static String section = "";

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();

        enter(b, "reputation", "Commander rank and reputation");
        REPUTATION_THRESHOLD = key(b, "threshold").comment("Reputation needed (together with service) to become a commander. The rank is permanent.")
                .defineInRange("threshold", 100.0, 1.0, 1000.0);
        REPUTATION_MIN = key(b, "min").comment("Lowest possible reputation.")
                .defineInRange("min", -200.0, -10000.0, 0.0);
        REPUTATION_MAX = key(b, "max").comment("Highest possible reputation.")
                .defineInRange("max", 1000.0, 1.0, 10000.0);
        HOSTILE_REPUTATION = key(b, "hostileReputation").comment("A player at or below this reputation who hits a settlement's guard is attacked by all its guards nearby, blacklisted or not.")
                .defineInRange("hostileReputation", -50.0, -10000.0, 0.0);
        REWARD_TRADE = key(b, "rewardTrade").comment("Reputation for one villager trade.")
                .defineInRange("rewardTrade", 2.0, 0.0, 100.0);
        REWARD_HOSTILE_KILL = key(b, "rewardHostileKill").comment("Reputation for killing a hostile mob inside a settlement.")
                .defineInRange("rewardHostileKill", 2.0, 0.0, 100.0);
        REWARD_CURE = key(b, "rewardCure").comment("Reputation for curing a zombie villager.")
                .defineInRange("rewardCure", 15.0, 0.0, 500.0);
        REWARD_RAID_FIRST = key(b, "rewardRaidFirst").comment("Reputation for winning a raid of Bad Omen level 1.")
                .defineInRange("rewardRaidFirst", 40.0, 0.0, 1000.0);
        REWARD_RAID_PER_LEVEL = key(b, "rewardRaidPerLevel").comment("Extra reputation for each further Bad Omen level of a raid won.")
                .defineInRange("rewardRaidPerLevel", 15.0, 0.0, 500.0);
        PENALTY_HURT = key(b, "penaltyHurt").comment("Reputation lost for hurting a villager or guard (stored as a positive number).")
                .defineInRange("penaltyHurt", 5.0, 0.0, 1000.0);
        PENALTY_KILL = key(b, "penaltyKill").comment("Reputation lost for killing a villager or guard (stored as a positive number).")
                .defineInRange("penaltyKill", 25.0, 0.0, 1000.0);
        b.pop();

        enter(b, "repeats", "Diminishing returns. 'decay' multiplies the reward weight after every action of that kind;",
                "'recovery' is how much the repeat counter drops per in-game day.");
        DECAY_TRADE = decay(b, "decayTrade", 0.95);
        RECOVERY_TRADE = recovery(b, "recoveryTrade", 12.0);
        DECAY_KILL = decay(b, "decayKill", 0.93);
        RECOVERY_KILL = recovery(b, "recoveryKill", 10.0);
        DECAY_CURE = decay(b, "decayCure", 0.70);
        RECOVERY_CURE = recovery(b, "recoveryCure", 1.0);
        DECAY_RAID_SAME_VILLAGE = decay(b, "decayRaidSameVillage", 0.5);
        DECAY_RAID_ELSEWHERE = key(b, "decayRaidElsewhere").comment("Factor a won raid is multiplied by for each recent raid you won in ANOTHER village (a raid in the same village uses decayRaidSameVillage).")
                .defineInRange("decayRaidElsewhere", 0.75, 0.0, 1.0);
        RECOVERY_RAID_PER_DAY = recovery(b, "recoveryRaidPerDay", 0.2);
        DECAY_VILLAGE_HELP = decay(b, "decayVillageHelp", 0.99);
        RECOVERY_VILLAGE_HELP = recovery(b, "recoveryVillageHelp", 20.0);
        DECAY_FLOOR = key(b, "floor").comment("Smallest reward weight; rewards never drop below this fraction.")
                .defineInRange("floor", 0.01, 0.0, 1.0);
        b.pop();

        enter(b, "service", "Service requirement for the commander rank");
        KILLS_FOR_SERVICE = key(b, "killsForService").comment("Hostile kills inside settlements that count as service (one raid win also counts).")
                .defineInRange("killsForService", 25, 1, 10000);
        b.pop();

        enter(b, "chase", "How far beyond the territory a guard chases a target before dropping it");
        CHASE_AREA = chase(b, "area", "Blocks beyond the area that a guard on an area chases a target.", 24);
        CHASE_HOME = chase(b, "home", "Blocks beyond the home radius (or the settlement's claimed land) that a home guard chases a target.", 24);
        CHASE_POST = chase(b, "post", "Blocks from the post that a posted guard chases a target.", 8);
        CHASE_PATROL = chase(b, "patrol", "Blocks from the route that a patrolling guard chases a target.", 24);
        b.pop();

        enter(b, "help", "Guards of a settlement coming to help each other against a threat");
        HELP_ENABLED = key(b, "enabled").comment("Home and area guards of a settlement go to help when a guard or villager of it is attacked.")
                .define("enabled", true);
        HELP_RANGE = key(b, "range").comment("Blocks from the threat within which guards answer a call for help, even past their normal chase limit.")
                .defineInRange("range", 48, 8, 128);
        HELP_MAX_HELPERS = key(b, "maxHelpers").comment("Most guards called to one fight (2 for one enemy, one more per further enemy).")
                .defineInRange("maxHelpers", 6, 1, 12);
        HELP_COOLDOWN_TICKS = key(b, "cooldownTicks").comment("Ticks before another call for help can be made for the same fight.")
                .defineInRange("cooldownTicks", 100, 20, 2400);
        HELP_DURATION_TICKS = key(b, "durationTicks").comment("Ticks after which a call for help ends, whether or not the guard arrived.")
                .defineInRange("durationTicks", 600, 100, 6000);
        HELP_ARRIVE_DISTANCE = key(b, "arriveDistance").comment("Blocks from the threat at which a helper counts as arrived and fights on its own.")
                .defineInRange("arriveDistance", 16, 4, 32);
        b.pop();

        enter(b, "horn", "Guards with a goat horn calling every free guard to a serious fight");
        HORN_ENABLED = key(b, "enabled").comment("A guard with a goat horn blows it in a serious fight (three or more enemies near, or one strong one) and calls free guards. It steps back a little first when an enemy is close.")
                .define("enabled", true);
        HORN_RANGE = key(b, "range").comment("Blocks from the guard within which guards answer a horn.")
                .defineInRange("range", 96, 16, 256);
        HORN_COOLDOWN_TICKS = key(b, "cooldownTicks").comment("Ticks before a settlement's guards may blow a horn again (a guard without a settlement: ticks for that guard). Default 600 (30 s).")
                .defineInRange("cooldownTicks", 600, 100, 24000);
        HORN_MAX_HELPERS = key(b, "maxHelpers").comment("Most guards one horn call brings.")
                .defineInRange("maxHelpers", 12, 1, 32);
        HORN_SPAWN_CHANCE = key(b, "spawnChance").comment("Chance that a newly spawned guard carries a goat horn. Existing guards never get one.")
                .defineInRange("spawnChance", 0.10, 0.0, 1.0);
        HORN_EFFECTS = key(b, "effects").comment("A blown horn gives the blower, the guards it calls and the guards of its settlement within 32 blocks a short effect. It depends on the horn.")
                .define("effects", true);
        HORN_EFFECT_SECONDS = key(b, "effectSeconds").comment("Seconds a horn effect lasts.")
                .defineInRange("effectSeconds", 30, 1, 600);
        b.pop();

        enter(b, "smith", "Smiths repairing the gear of guards");
        SMITH_GUARDS_PER_DAY = key(b, "guardsPerDay").comment("Guards one smith repairs per day. Only items at or below half durability are repaired.")
                .defineInRange("guardsPerDay", 3, 1, 10);
        SMITH_SHARE_NOVICE = key(b, "shareNovice").comment("Share of an item's maximum durability a novice smith restores in one visit.")
                .defineInRange("shareNovice", 0.20, 0.01, 1.0);
        SMITH_SHARE_APPRENTICE = key(b, "shareApprentice").comment("Share restored by an apprentice smith.")
                .defineInRange("shareApprentice", 0.25, 0.01, 1.0);
        SMITH_SHARE_JOURNEYMAN = key(b, "shareJourneyman").comment("Share restored by a journeyman smith.")
                .defineInRange("shareJourneyman", 0.30, 0.01, 1.0);
        SMITH_SHARE_EXPERT = key(b, "shareExpert").comment("Share restored by an expert smith.")
                .defineInRange("shareExpert", 0.40, 0.01, 1.0);
        SMITH_SHARE_MASTER = key(b, "shareMaster").comment("Share restored by a master smith.")
                .defineInRange("shareMaster", 0.50, 0.01, 1.0);
        b.pop();

        enter(b, "retreat", "Badly hurt guards falling back from a fight and coming back once healed");
        RETREAT_ENABLED = key(b, "enabled").comment("Guards below the health limit run to a cleric, the bell or a healthy guard instead of fighting on.")
                .define("enabled", true);
        RETREAT_BELOW_PERCENT = key(b, "belowPercent").comment("A guard in a fight retreats once the guard's health is below this percentage.")
                .defineInRange("belowPercent", 30, 1, 90);
        RETREAT_RETURN_PERCENT = key(b, "returnPercent").comment("A retreating guard goes back to duty at this health percentage (at least one above belowPercent).")
                .defineInRange("returnPercent", 70, 10, 100);
        RETREAT_MAX_DISTANCE = key(b, "maxDistance").comment("Farthest blocks a guard runs to a cleric, the bell or a healthy guard.")
                .defineInRange("maxDistance", 48, 8, 128);
        RETREAT_LEASH = key(b, "leash").comment("A fleeing guard tries to stay within this many blocks of its duty zone (where the retreat began, without a zone). It goes farther only if nothing inside works.")
                .defineInRange("leash", 32, 8, 128);
        RETREAT_GIVE_UP_SECONDS = key(b, "giveUpSeconds").comment("Seconds a guard may stay in danger while retreating before giving up and fighting. The guard does not retreat again for as long.")
                .defineInRange("giveUpSeconds", 30, 5, 600);
        b.pop();

        enter(b, "combat", "How guards pick their targets and use potions in a fight");
        TARGET_SWITCHING = key(b, "targetSwitching").comment("Guards switch to a more dangerous or closer enemy during a fight and fight vexes last.")
                .define("targetSwitching", true);
        CASTER_FOCUS = key(b, "casterFocus").comment("Some guards of a group go for witches and evokers first.")
                .define("casterFocus", true);
        COMBAT_POTIONS = key(b, "combatPotions").comment("Guards drink a strength, swiftness or turtle master potion from their pouch before a serious fight.")
                .define("combatPotions", true);
        FIRE_RESISTANCE_POTIONS = key(b, "fireResistance").comment("Burning guards drink a fire resistance potion from their pouch when fire is a real danger.")
                .define("fireResistance", true);
        b.pop();

        enter(b, "replenish", "Guards of barracks, guard towers and armouries that died or were recruited come back");
        REPLENISH_MIN_DAYS = key(b, "minDays").comment("Fewest in-game days until a village that lost a building guard gets one back (0 turns this off).")
                .defineInRange("minDays", 1, 0, 30);
        REPLENISH_MAX_DAYS = key(b, "maxDays").comment("Most in-game days until a village gets one back (0 turns this off; if below minDays the two swap).")
                .defineInRange("maxDays", 2, 0, 30);
        REPLENISH_CLEAR_RADIUS = key(b, "playerClearRadius").comment("A guard only appears when no player is within this many blocks of the spot (0 = no check).")
                .defineInRange("playerClearRadius", 16, 0, 64);
        b.pop();

        enter(b, "distances", "Distances in blocks");
        HOME_RADIUS = key(b, "homeRadius").comment("Radius around a home set by a player in which the guard stays. Guards without one roam the whole settlement.")
                .defineInRange("homeRadius", 16, 4, 128);
        CLAIM_LONG_TRIP_CHANCE = key(b, "claimLongTripChance").comment("A home guard without a home of its own takes a long trip to a random loaded chunk of its settlement on average once per this many stroll rounds.")
                .defineInRange("claimLongTripChance", 8, 1, 100);
        MAX_RETURN_DISTANCE = key(b, "maxReturnDistance").comment("A dismissed guard farther than this from the guard's home takes the spot as the new home (home guards) or waits there (assigned guards).")
                .defineInRange("maxReturnDistance", 160, 16, 1024);
        SCROLL_ORDER_RANGE = key(b, "scrollOrderRange").comment("Farthest a guard may be from the player to follow or mount a horse with the Garrison Orders scroll.",
                        "Moving a home and assigning to an area, post or route has no limit: the guard only has to be loaded.", "Other orders for guards farther away go through a Scribe's Desk or the orders screen.")
                .defineInRange("scrollOrderRange", 32, 4, 64);
        CROSSBOW_RANGE = key(b, "guardCrossbowRange").comment("Distance in blocks from which guards with a crossbow open fire (bow guards use 15).",
                        "If the Guard Villagers setting guardCrossbowAttackRadius is higher, that one applies.")
                .defineInRange("guardCrossbowRange", 15, 4, 32);
        b.pop();

        enter(b, "settlements", "How villages are found");
        AUTO_DETECT_VILLAGES = key(b, "autoDetectVillages").comment("Whether villages are registered automatically when guards or reputation first meet them.",
                        "When false only already known settlements are used; a village is then only registered when a player uses a Scribe's Desk in it.")
                .define("autoDetectVillages", true);
        OWNED_SETTLEMENT_LIMIT = key(b, "ownedSettlementLimit").comment("Most settlements one player can own (founded, claimed or received by transfer). Operators setting an owner ignore it.")
                .defineInRange("ownedSettlementLimit", 3, 0, 1000);
        CLAIM_PRICE = key(b, "claimPrice").comment("Emeralds claiming an unowned settlement costs. Taken from the player's inventory; creative players pay nothing.")
                .defineInRange("claimPrice", 64, 0, 2304);
        MANAGERS_MAY_REMOVE_GUARDS = key(b, "managersMayRemoveGuards").comment("Whether the owner and whitelisted players may take out or release a guard another player moved into the settlement.",
                        "Off: only the guard's own player can. On: the guard then goes back to the owning player under the normal personal-slot rule.")
                .define("managersMayRemoveGuards", false);
        b.pop();

        enter(b, "duty", "Guards on duty: stuck guards, followers whose leader is gone, patrol routes, path searches");
        AVOID_PORTALS = key(b, "avoidPortals").comment("Guards walk around nether portal blocks (except while following a player).")
                .define("avoidPortals", true);
        STUCK_AFTER_FAILURES = key(b, "stuckAfterFailures").comment("Failed attempts to reach a post, home or area after which a guard stays in place,",
                        "fights back when attacked and is shown as stuck.")
                .defineInRange("stuckAfterFailures", 5, 1, 100);
        STUCK_RETRY_TICKS = key(b, "stuckRetryTicks").comment("Ticks between two tries of a stuck guard to reach the duty (20 ticks = 1 second).")
                .defineInRange("stuckRetryTicks", 2400, 100, 72000);
        FOLLOW_HOLD_TIMEOUT_TICKS = key(b, "followHoldTimeoutTicks").comment("Ticks a following guard waits for a leader who went offline or to another dimension",
                        "before it returns to its duty or home (6000 = 5 minutes).")
                .defineInRange("followHoldTimeoutTicks", 6000, 200, 144000);
        MAX_PATROL_SPACING = key(b, "maxPatrolSpacing").comment("Largest distance in blocks between two neighbouring points of a patrol route.")
                .defineInRange("maxPatrolSpacing", 64, 8, 256);
        MAX_PATH_SEARCHES_PER_TICK = key(b, "maxPathSearchesPerTick").comment("Path searches of guards on duty per dimension and tick. Guards over the limit try again on the next tick.",
                        "Lower it if many guards slow the server down; they then take a little longer to set out.")
                .defineInRange("maxPathSearchesPerTick", 6, 1, 64);
        GUARD_TOP_SPEED = key(b, "guardTopSpeed").comment("Top movement speed of guards on foot. 0.35 is the speed of a vindicator, 0.23 that of a zombie.",
                        "Small changes matter: the real speed grows with about the square of this. Strolling guards go slower, followers that fell behind a little faster.")
                .defineInRange("guardTopSpeed", 0.35, 0.1, 1.0);
        GUARD_REPAIR_THRESHOLD = key(b, "guardRepairThreshold").comment("Fraction of durability below which a guard walks to a grindstone to repair a weapon or worn armour piece (0.25 = 25%).")
                .defineInRange("guardRepairThreshold", 0.25, 0.01, 1.0);
        GUARD_REPAIR_AMOUNT = key(b, "guardRepairAmount").comment("Fraction of an item's maximum durability a grindstone visit restores, per worn-out item (0.25 = 25%). Free.")
                .defineInRange("guardRepairAmount", 0.25, 0.01, 1.0);
        GUARD_REPAIR_RANGE = key(b, "guardRepairRange").comment("Distance in blocks within which a guard looks for a grindstone to repair gear.")
                .defineInRange("guardRepairRange", 16, 4, 48);
        GUARD_REPAIR_COOLDOWN_TICKS = key(b, "guardRepairCooldownTicks").comment("Ticks a guard waits after a repair before visiting a grindstone again (20 ticks = 1 second; 6000 = 5 minutes).")
                .defineInRange("guardRepairCooldownTicks", 6000, 200, 72000);
        b.pop();

        enter(b, "data", "Saved data and caches");
        TOMBSTONE_DAYS = key(b, "tombstoneDays").comment("In-game days a deleted territory is remembered, so unloaded guards that were assigned to it",
                        "go to the settlement centre when they load again.")
                .defineInRange("tombstoneDays", 30, 1, 3650);
        NO_VILLAGE_CACHE_TICKS = key(b, "noVillageCacheTicks").comment("Ticks a chunk where no village was found is not searched again (20 ticks = 1 second).")
                .defineInRange("noVillageCacheTicks", 6000, 0, 72000);
        ROSTER_STALE_DAYS = key(b, "rosterStaleDays").comment("In-game days a guard listed on a roster may go unseen before being forgotten. Guards that are loaded are never forgotten.")
                .defineInRange("rosterStaleDays", 30, 1, 3650);
        ROSTER_UPDATE_TICKS = key(b, "rosterUpdateTicks").comment("Ticks between roster updates of a loaded guard (20 ticks = 1 second); changes to orders are saved at once.")
                .defineInRange("rosterUpdateTicks", 200, 20, 6000);
        b.pop();

        enter(b, "levels", "Settlement levels: how much land and how many guards each level allows, and the reputation to upgrade to it");
        OUTPOST_MAX_CHUNKS = key(b, "outpostMaxChunks").comment("Most chunks a outpost can claim.")
                .defineInRange("outpostMaxChunks", 16, 1, 1024);
        OUTPOST_MAX_GUARDS = key(b, "outpostMaxGuards").comment("Most guards a outpost holds as members, owned or not.",
                        "Guards already over the limit stay; no new guard joins until the settlement is below it.")
                .defineInRange("outpostMaxGuards", 8, 0, 1024);
        HAMLET_MAX_CHUNKS = key(b, "hamletMaxChunks").comment("Most chunks a hamlet can claim.")
                .defineInRange("hamletMaxChunks", 36, 1, 1024);
        HAMLET_MAX_GUARDS = key(b, "hamletMaxGuards").comment("Most guards a hamlet holds as members, owned or not.",
                        "Guards already over the limit stay; no new guard joins until the settlement is below it.")
                .defineInRange("hamletMaxGuards", 16, 0, 1024);
        HAMLET_REPUTATION = key(b, "hamletReputation").comment("Global reputation needed to upgrade a settlement to hamlet.")
                .defineInRange("hamletReputation", 150.0, 0.0, 10000.0);
        VILLAGE_MAX_CHUNKS = key(b, "villageMaxChunks").comment("Most chunks a village can claim.")
                .defineInRange("villageMaxChunks", 64, 1, 1024);
        VILLAGE_MAX_GUARDS = key(b, "villageMaxGuards").comment("Most guards a village holds as members, owned or not.",
                        "Guards already over the limit stay; no new guard joins until the settlement is below it.")
                .defineInRange("villageMaxGuards", 32, 0, 1024);
        VILLAGE_REPUTATION = key(b, "villageReputation").comment("Global reputation needed to upgrade a settlement to village.")
                .defineInRange("villageReputation", 200.0, 0.0, 10000.0);
        TOWN_MAX_CHUNKS = key(b, "townMaxChunks").comment("Most chunks a town can claim.")
                .defineInRange("townMaxChunks", 100, 1, 1024);
        TOWN_MAX_GUARDS = key(b, "townMaxGuards").comment("Most guards a town holds as members, owned or not.",
                        "Guards already over the limit stay; no new guard joins until the settlement is below it.")
                .defineInRange("townMaxGuards", 48, 0, 1024);
        TOWN_REPUTATION = key(b, "townReputation").comment("Global reputation needed to upgrade a settlement to town.")
                .defineInRange("townReputation", 250.0, 0.0, 10000.0);
        CASTLE_MAX_CHUNKS = key(b, "castleMaxChunks").comment("Most chunks a castle can claim.")
                .defineInRange("castleMaxChunks", 144, 1, 1024);
        CASTLE_MAX_GUARDS = key(b, "castleMaxGuards").comment("Most guards a castle holds as members, owned or not.",
                        "Guards already over the limit stay; no new guard joins until the settlement is below it.")
                .defineInRange("castleMaxGuards", 64, 0, 1024);
        CASTLE_REPUTATION = key(b, "castleReputation").comment("Global reputation needed to upgrade a settlement to castle.")
                .defineInRange("castleReputation", 300.0, 0.0, 10000.0);
        b.pop();

        enter(b, "guards", "Guard caps, recruiting, converting and strays");
        PERSONAL_GUARD_CAP = key(b, "personalGuardCap").comment("Most personal guards a player can own (owned guards that belong to no settlement).",
                        "Guards already over the cap stay; the player gets no new personal guard until below it.")
                .defineInRange("personalGuardCap", 8, 0, 256);
        RECRUIT_MIN_REPUTATION = key(b, "recruitMinReputation").comment("Global reputation a player needs to recruit a village guard (no commander rank needed).")
                .defineInRange("recruitMinReputation", 150.0, -10000.0, 10000.0);
        RECRUIT_BASE_COST = key(b, "recruitBaseCost").comment("Emeralds the first village guard recruited from a settlement costs. Taken from the player's inventory.")
                .defineInRange("recruitBaseCost", 8, 0, 2304);
        GUARD_HEALTH = key(b, "guardHealth").comment("Maximum health of a guard (30 = 15 hearts). Overrides the base mod's startup \"Guard health\" setting.")
                .defineInRange("guardHealth", 30.0, 1.0, 1024.0);
        GUARD_HEALTH_HARD_BONUS = key(b, "guardHealthHardBonus").comment("Extra maximum health of guards on Hard difficulty. 0 turns it off.")
                .defineInRange("guardHealthHardBonus", 5.0, 0.0, 1024.0);
        REGEN_DELAY_SECONDS = key(b, "regenDelaySeconds").comment("Seconds a guard must go without fighting before regeneration starts.")
                .defineInRange("regenDelaySeconds", 30, 1, 600);
        REGEN_INTERVAL_SECONDS = key(b, "regenIntervalSeconds").comment("Seconds between the single health points a resting guard regains. 0 turns regeneration off.")
                .defineInRange("regenIntervalSeconds", 2, 0, 600);
        RECRUIT_COST_STEP = key(b, "recruitCostStep").comment("Extra emeralds per guard the player already owns that was recruited from the same settlement.")
                .defineInRange("recruitCostStep", 4, 0, 576);
        STRAY_RECRUIT_COST = key(b, "strayRecruitCost").comment("Emeralds recruiting a stray costs (flat, no reputation needed). Taken from the player's inventory.",
                        "The player also needs a free personal guard slot.")
                .defineInRange("strayRecruitCost", 6, 0, 2304);
        RECRUIT_GEAR_ARMOUR_PERCENT = key(b, "recruitGearArmourPercent").comment("Percent of the recruit price added per armour piece of iron quality the guard wears (leather counts half, diamond 1.5 times, netherite twice).",
                        "Applies to village guards and strays. 4 iron pieces and an iron sword with the defaults add 50%.")
                .defineInRange("recruitGearArmourPercent", 10, 0, 100);
        RECRUIT_GEAR_WEAPON_PERCENT = key(b, "recruitGearWeaponPercent").comment("Percent of the recruit price added for the weapon in the guard's main hand (iron quality or a bow or crossbow; better material costs more).")
                .defineInRange("recruitGearWeaponPercent", 10, 0, 100);
        RECRUIT_GEAR_OFFHAND_PERCENT = key(b, "recruitGearOffhandPercent").comment("Percent of the recruit price added for a shield in the guard's off hand.")
                .defineInRange("recruitGearOffhandPercent", 5, 0, 100);
        CONVERT_MIN_REPUTATION = key(b, "convertMinReputation").comment("Global reputation a player needs to turn a villager into a guard (sneak and right-click it with a sword or crossbow).",
                        "The player also needs a free personal guard slot. Creative players are checked too.")
                .defineInRange("convertMinReputation", 200.0, -10000.0, 10000.0);
        STRAY_SCAN_TICKS = key(b, "strayScanTicks").comment("Ticks between two looks of a stray for a village to drift to (20 ticks = 1 second). Each stray looks at its own moment.")
                .defineInRange("strayScanTicks", 1200, 20, 72000);
        STRAY_VILLAGE_RANGE = key(b, "strayVillageRange").comment("Blocks from a stray to a village centre within which the stray drifts toward that village (the nearest with room below its guard cap) and joins it.",
                        "Only while the stray is loaded; no chunk is loaded for it. 0 turns drifting off.")
                .defineInRange("strayVillageRange", 512, 0, 4096);
        FLETCHER_ARROWS_PER_DAY = key(b, "fletcherArrowsPerDay").comment("Tipped arrows a fletcher gives a ranged guard per day, put in the guard's pouch. 0 turns it off.")
                .defineInRange("fletcherArrowsPerDay", 4, 0, 16);
        STORE_PICKUP = key(b, "storePickup").comment("Guards pick up food and tipped arrows lying nearby and keep them in their pouch.")
                .define("storePickup", true);
        b.pop();

        enter(b, "camp", "Each player's camp: one guard area and a few posts their personal guards can guard, in any dimension");
        CAMP_MAX_RADIUS = key(b, "campMaxRadius").comment("Horizontal blocks from the camp centre that every part of the camp area and every camp post must stay within.",
                        "Lowering it keeps existing camps as they are; the next change to a camp is checked against the new value.")
                .defineInRange("campMaxRadius", 24, 4, 64);
        CAMP_MAX_POSTS = key(b, "campMaxPosts").comment("Most guard posts a camp can have. 0 allows none (the camp area only).")
                .defineInRange("campMaxPosts", 2, 0, 8);
        b.pop();

        enter(b, "villageBuildings", "Garrison buildings in new villages (plains, desert, savanna, taiga, snowy; not zombie villages).",
                "They stand on their own garrison streets, in addition to the normal houses, and never take a house slot.",
                "A village gets at most three of them: one barracks, one guard tower, one armoury and, in plains villages, one stable.",
                "Read when a world or server starts; only newly generated villages are affected.");
        COUNT_0 = key(b, "count0").worldRestart().comment("Chance that a village gets no garrison building, as a weight against count1 to count3 (the defaults add",
                "up to 100, so they read as percentages). A village can only get as many buildings as it has room for,",
                "so the number actually reached can be slightly lower than rolled.")
                .defineInRange("count0", 30, 0, 1000);
        COUNT_1 = key(b, "count1").worldRestart().comment("Relative chance of exactly one garrison building.").defineInRange("count1", 55, 0, 1000);
        COUNT_2 = key(b, "count2").worldRestart().comment("Relative chance of exactly two garrison buildings.").defineInRange("count2", 13, 0, 1000);
        COUNT_3 = key(b, "count3").worldRestart().comment("Relative chance of three garrison buildings.").defineInRange("count3", 2, 0, 1000);
        GARRISON_STREET_WEIGHT = key(b, "garrisonStreetWeight").worldRestart().comment("Weight of each garrison street in the village street pool of a style.",
                        "Vanilla streets weigh 3 or 4 each. 0 removes the garrison streets, and with them every garrison building.")
                .defineInRange("garrisonStreetWeight", 4, 0, 50);
        GARRISON_STREET_PROMOTE = key(b, "garrisonStreetPromote").worldRestart().comment("Chance that a garrison street is tried first whenever the village has fewer garrison streets",
                        "than it was rolled for. Higher puts the garrison closer to the village centre and makes it more likely",
                        "that the rolled number of buildings is reached.")
                .defineInRange("garrisonStreetPromote", 0.3, 0.0, 1.0);
        WEIGHT_BARRACKS = weight(b, "barracks", "Weight of the barracks in the garrison pool, the buildings a garrison street offers.",
                "0 removes it. A garrison street is only added while its village still has a type and a count slot free.", 2);
        WEIGHT_GUARD_TOWER = weight(b, "guardTower", "Weight of the guard tower in the garrison pool. 0 removes it.", null, 1);
        WEIGHT_ARMOURY = weight(b, "armoury", "Weight of the armoury in the garrison pool. 0 removes it.", null, 1);
        WEIGHT_STABLE = weight(b, "stable", "Weight of the stable in the garrison pool of plains villages (only plains has one). 0 removes it.",
                "It is too big for about half of the lots, so with the default about 20% of the garrison streets there get one.", 3);
        b.pop();

        enter(b, "worldgenGuards", "Guards placed by world generation (only newly generated villages are affected).");
        VILLAGE_GUARDS = key(b, "villageGuards").comment("Guards that spawn around the town centre of every plains, desert, savanna, taiga and snowy village",
                        "(not zombie villages). Replaces the base mod's own village guards, which it only placed in the first",
                        "village of each server run. 0 turns village guards off. Garrison buildings always add their own guards.")
                .defineInRange("villageGuards", 6, 0, 32);
        b.pop();

        enter(b, "mounted", "Mounted guards: horse and spear guards, the Mount order, the ride check and following on horseback.");
        MOUNTED_GUARDS_IN_VILLAGES = key(b, "mountedGuardsInVillages").comment("Villages with a horse pen holding a horse get mounted guards.")
                .define("mountedGuardsInVillages", true);
        MOUNTED_GUARDS_PER_VILLAGE = key(b, "mountedGuardsPerVillage").comment("Mounted guards per village: one per horse pen, then one camel pair (counts once) per desert camel yard, up to this number. The pair of a desert garrison stable counts as one too.")
                .defineInRange("mountedGuardsPerVillage", 2, 0, 16);
        STABLE_GUARD_MOUNTED = key(b, "stableGuardMounted").comment("The guard of a village stable rides: a horse in the plains stable, a camel pair (driver and gunner) in the desert stable.",
                "If false, a normal guard on foot stands there instead (two in the desert stable).",
                "Independent of mountedGuardsInVillages, which is only about horse pens.")
                .define("stableGuardMounted", true);
        MOUNTED_SPAWN_SEARCH_RADIUS = key(b, "mountedSpawnSearchRadius").comment("Blocks searched around the pen for a spawn spot.")
                .defineInRange("mountedSpawnSearchRadius", 8, 1, 32);
        MOUNT_SEARCH_RADIUS = key(b, "mountSearchRadius").comment("What counts as nearby for the Mount order, in blocks.")
                .defineInRange("mountSearchRadius", 16, 1, 64);
        MOUNT_WALK_TIMEOUT_TICKS = key(b, "mountWalkTimeoutTicks").comment("Ticks a guard may walk to the horse before the Mount order is given up.")
                .defineInRange("mountWalkTimeoutTicks", 400, 20, 24000);
        REMOUNT_RADIUS = key(b, "remountRadius").comment("The horse must be this close (blocks) for the self-remount after an unseat.")
                .defineInRange("remountRadius", 6, 1, 32);
        REMOUNT_TIMEOUT_TICKS = key(b, "remountTimeoutTicks").comment("Ticks of the remount window after an unseat.")
                .defineInRange("remountTimeoutTicks", 200, 1, 24000);
        MOUNTED_SPEED_FACTOR = key(b, "mountedSpeedFactor").comment("Speed of a mounted guard at full pace, as a multiple of what a player gets riding the same horse (1.0 = as fast as a player rides it).")
                .defineInRange("mountedSpeedFactor", 1.0, 0.1, 3.0);
        CAMEL_SPEED_FACTOR = key(b, "camelSpeedFactor").comment("Speed of a mounted guard on a camel at full pace, as a multiple of what a player gets riding the same camel (1.0 = as fast as a player rides it).",
                        "The default makes a camel about as fast as a guard on foot.")
                .defineInRange("camelSpeedFactor", 1.4, 0.1, 3.0);
        CAMEL_CHARGE_FACTOR = key(b, "camelChargeFactor").comment("Speed of a guard that drives a camel in a spear fight (approach, charge, ride away) and when the guard catches up with the one followed,",
                        "as a multiple of the guard's travel speed on that camel.")
                .defineInRange("camelChargeFactor", 1.6, 1.0, 3.0);
        MOUNTED_RANGED_DISTANCE = key(b, "mountedRangedDistance").comment("Distance in blocks a mounted guard with a bow or crossbow tries to keep from all enemies around.",
                        "Never more than the shooting range.")
                .defineInRange("mountedRangedDistance", 12, 3, 32);
        MOUNTED_FIGHT_ROOM = key(b, "mountedFightRoom").comment("Blocks beyond the chase limit that a mounted guard on Stay or a post keeps fighting the enemy that attacks the guard, the mount or the partner.",
                        "A charge rides away from the enemy; this much room keeps that from counting as leaving the post. An enemy that lures the guard further is given up.")
                .defineInRange("mountedFightRoom", 16, 0, 64);
        MOUNTED_FOLLOW_START_DISTANCE = key(b, "mountedFollowStartDistance").comment("A mounted guard starts following at this distance (blocks).")
                .defineInRange("mountedFollowStartDistance", 10, 1, 128);
        MOUNTED_FOLLOW_STOP_DISTANCE = key(b, "mountedFollowStopDistance").comment("A mounted guard stops following at this distance (blocks).")
                .defineInRange("mountedFollowStopDistance", 5, 1, 128);
        MOUNTED_CATCH_UP_DISTANCE = key(b, "mountedCatchUpDistance").comment("Above this distance (blocks) a mounted follower catches up at higher speed.")
                .defineInRange("mountedCatchUpDistance", 20, 1, 256);
        MOUNTED_FOLLOW_TELEPORT_DISTANCE = key(b, "mountedFollowTeleportDistance").comment("Above this distance (blocks) the horse and its rider are teleported to the player.")
                .defineInRange("mountedFollowTeleportDistance", 32, 1, 512);
        MOUNTED_DETOUR_FACTOR = key(b, "mountedDetourFactor").comment("Path checker: allowed horse path length compared with the foot path.")
                .defineInRange("mountedDetourFactor", 1.5, 1.0, 10.0);
        MOUNTED_DETOUR_SLACK = key(b, "mountedDetourSlack").comment("Path checker: extra blocks allowed per leg.")
                .defineInRange("mountedDetourSlack", 8, 0, 128);
        MOUNTED_AREA_MIN_SHARE = key(b, "mountedAreaMinShare").comment("Path checker: share of an area that must be rideable (0.5 = half).")
                .defineInRange("mountedAreaMinShare", 0.5, 0.0, 1.0);
        MOUNTED_CHECK_MAX_DISTANCE = key(b, "mountedCheckMaxDistance").comment("Post check: largest distance (blocks) for the reachability search.")
                .defineInRange("mountedCheckMaxDistance", 96, 8, 512);
        MOUNTED_CHECK_CACHE_TICKS = key(b, "mountedCheckCacheTicks").comment("Path checker: how long a result is cached, in ticks.")
                .defineInRange("mountedCheckCacheTicks", 1200, 0, 72000);
        RIDE_BLOCKERS_HIGHLIGHT_SECONDS = key(b, "rideBlockersHighlightSeconds").comment("How long blocks that stop a horse stay highlighted, in seconds.")
                .defineInRange("rideBlockersHighlightSeconds", 30, 1, 600);
        RECRUIT_MOUNTED_SURCHARGE = key(b, "recruitMountedSurcharge").comment("Extra emeralds for recruiting a mounted guard.")
                .defineInRange("recruitMountedSurcharge", 6, 0, 64);
        SPAWN_ARMOUR_ENCHANT_CHANCE = key(b, "spawnArmourEnchantChance").comment("Chance that the horse armour of a spawned village mounted guard carries one custom horse armour enchantment (level I). At most 5%.")
                .defineInRange("spawnArmourEnchantChance", 0.05, 0.0, 0.05);

        b.pop();

        enter(b, "support", "Clerics in raids and the bell");
        CLERIC_RAID_HEAL_SECONDS = key(b, "clericRaidHealSeconds").comment("During a raid a cleric heals a guard once per this many seconds, replacing the base mod's limit of 3 heals per day.",
                        "0 keeps the base rules.")
                .defineInRange("clericRaidHealSeconds", 15, 0, 600);
        BELL_BUFF_SECONDS = key(b, "bellBuffSeconds").comment("Seconds of Resistance that guards near a rung bell get. Only during a raid or with hostile mobs near. 0 turns it off.")
                .defineInRange("bellBuffSeconds", 15, 0, 600);
        BELL_BUFF_LEVEL = key(b, "bellBuffLevel").comment("Level of the bell's Resistance effect (1 = Resistance I).")
                .defineInRange("bellBuffLevel", 1, 1, 5);
        BELL_BUFF_RADIUS = key(b, "bellBuffRadius").comment("Blocks around a rung bell within which guards get the effect.")
                .defineInRange("bellBuffRadius", 48, 1, 128);
        BELL_BUFF_HOSTILE_RADIUS = key(b, "bellBuffHostileRadius").comment("Outside a raid, a hostile mob must be within this many blocks of the bell for the effect to apply.")
                .defineInRange("bellBuffHostileRadius", 32, 1, 128);
        BELL_BUFF_COOLDOWN_SECONDS = key(b, "bellBuffCooldownSeconds").comment("Seconds before the same bell can give the effect again.")
                .defineInRange("bellBuffCooldownSeconds", 60, 0, 3600);
        b.pop();

        SPEC = b.build();
    }

    /** Translation key of a section ({@code name} null) or of a value in a section. */
    public static String translationKey(String sectionName, String name) {
        return LANG_PREFIX + sectionName + (name == null ? "" : "." + name);
    }

    private static void enter(ModConfigSpec.Builder b, String name, String... comment) {
        section = name;
        b.comment(comment).translation(translationKey(name, null)).push(name);
    }

    private static ModConfigSpec.Builder key(ModConfigSpec.Builder b, String name) {
        return b.translation(translationKey(section, name));
    }

    private static ModConfigSpec.DoubleValue decay(ModConfigSpec.Builder b, String name, double def) {
        return key(b, name).comment("Factor the reward weight is multiplied by after every action of this kind.")
                .defineInRange(name, def, 0.0, 1.0);
    }

    private static ModConfigSpec.DoubleValue recovery(ModConfigSpec.Builder b, String name, double def) {
        return key(b, name).comment("How much the repeat counter of this kind drops per in-game day.")
                .defineInRange(name, def, 0.0, 1000.0);
    }

    private static ModConfigSpec.IntValue chase(ModConfigSpec.Builder b, String name, String comment, int def) {
        return key(b, name).comment(comment).defineInRange(name, def, 0, 128);
    }

    private static ModConfigSpec.IntValue weight(ModConfigSpec.Builder b, String name, String comment, String more, int def) {
        key(b, name).worldRestart();
        if (more != null) b.comment(comment, more); else b.comment(comment);
        return b.defineInRange(name, def, 0, 50);
    }

    private GarrisonConfig() {}
}
