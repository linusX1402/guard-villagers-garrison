package io.github.linusx1402.garrison;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server config. Values are read at use time with {@code .get()}; nothing is cached. */
public final class GarrisonConfig {
    public static final ModConfigSpec SPEC;

    // Reputation and rank
    public static final ModConfigSpec.DoubleValue REPUTATION_THRESHOLD;
    public static final ModConfigSpec.DoubleValue REPUTATION_MIN;
    public static final ModConfigSpec.DoubleValue REPUTATION_MAX;
    public static final ModConfigSpec.DoubleValue REWARD_TRADE;
    public static final ModConfigSpec.DoubleValue REWARD_HOSTILE_KILL;
    public static final ModConfigSpec.DoubleValue REWARD_CURE;
    public static final ModConfigSpec.DoubleValue REWARD_RAID;
    public static final ModConfigSpec.DoubleValue PENALTY_HURT;
    public static final ModConfigSpec.DoubleValue PENALTY_KILL;

    // Diminishing returns: factor applied per action, recovery per in-game day
    public static final ModConfigSpec.DoubleValue DECAY_TRADE;
    public static final ModConfigSpec.DoubleValue RECOVERY_TRADE;
    public static final ModConfigSpec.DoubleValue DECAY_KILL;
    public static final ModConfigSpec.DoubleValue RECOVERY_KILL;
    public static final ModConfigSpec.DoubleValue DECAY_CURE;
    public static final ModConfigSpec.DoubleValue RECOVERY_CURE;
    public static final ModConfigSpec.DoubleValue DECAY_RAID;
    public static final ModConfigSpec.DoubleValue RECOVERY_RAID;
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

    // Distances
    public static final ModConfigSpec.IntValue HOME_RADIUS;
    public static final ModConfigSpec.IntValue SETTLEMENT_RADIUS;
    public static final ModConfigSpec.IntValue MAX_RETURN_DISTANCE;

    // Village buildings (weights in the vanilla village house pools, read when a server starts)
    public static final ModConfigSpec.IntValue WEIGHT_BARRACKS;
    public static final ModConfigSpec.IntValue WEIGHT_GUARD_TOWER;
    public static final ModConfigSpec.IntValue WEIGHT_ARMOURY;

    // Guards placed by world generation
    public static final ModConfigSpec.IntValue VILLAGE_GUARDS;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();

        b.comment("Commander rank and reputation").push("reputation");
        REPUTATION_THRESHOLD = b.comment("Reputation needed (together with service) to become a commander. The rank is permanent.")
                .defineInRange("threshold", 100.0, 1.0, 1000.0);
        REPUTATION_MIN = b.comment("Lowest possible reputation.")
                .defineInRange("min", -200.0, -10000.0, 0.0);
        REPUTATION_MAX = b.comment("Highest possible reputation.")
                .defineInRange("max", 1000.0, 1.0, 10000.0);
        REWARD_TRADE = b.comment("Reputation for one villager trade.")
                .defineInRange("rewardTrade", 2.0, 0.0, 100.0);
        REWARD_HOSTILE_KILL = b.comment("Reputation for killing a hostile mob inside a settlement.")
                .defineInRange("rewardHostileKill", 2.0, 0.0, 100.0);
        REWARD_CURE = b.comment("Reputation for curing a zombie villager.")
                .defineInRange("rewardCure", 15.0, 0.0, 500.0);
        REWARD_RAID = b.comment("Reputation for winning a raid.")
                .defineInRange("rewardRaid", 60.0, 0.0, 1000.0);
        PENALTY_HURT = b.comment("Reputation lost for hurting a villager or guard (stored as a positive number).")
                .defineInRange("penaltyHurt", 5.0, 0.0, 1000.0);
        PENALTY_KILL = b.comment("Reputation lost for killing a villager or guard (stored as a positive number).")
                .defineInRange("penaltyKill", 25.0, 0.0, 1000.0);
        b.pop();

        b.comment("Diminishing returns. 'decay' multiplies the reward weight after every action of that kind;",
                "'recovery' is how much the repeat counter drops per in-game day.").push("repeats");
        DECAY_TRADE = decay(b, "decayTrade", 0.95);
        RECOVERY_TRADE = recovery(b, "recoveryTrade", 12.0);
        DECAY_KILL = decay(b, "decayKill", 0.93);
        RECOVERY_KILL = recovery(b, "recoveryKill", 10.0);
        DECAY_CURE = decay(b, "decayCure", 0.70);
        RECOVERY_CURE = recovery(b, "recoveryCure", 1.0);
        DECAY_RAID = decay(b, "decayRaid", 0.25);
        RECOVERY_RAID = recovery(b, "recoveryRaid", 0.1);
        DECAY_VILLAGE_HELP = decay(b, "decayVillageHelp", 0.99);
        RECOVERY_VILLAGE_HELP = recovery(b, "recoveryVillageHelp", 20.0);
        DECAY_FLOOR = b.comment("Smallest reward weight; rewards never drop below this fraction.")
                .defineInRange("floor", 0.01, 0.0, 1.0);
        b.pop();

        b.comment("Service requirement for the commander rank").push("service");
        KILLS_FOR_SERVICE = b.comment("Hostile kills inside settlements that count as service (one raid win also counts).")
                .defineInRange("killsForService", 25, 1, 10000);
        b.pop();

        b.comment("How far beyond its territory a guard chases a target before dropping it").push("chase");
        CHASE_AREA = chase(b, "area", 24);
        CHASE_HOME = chase(b, "home", 24);
        CHASE_POST = chase(b, "post", 8);
        CHASE_PATROL = chase(b, "patrol", 24);
        b.pop();

        b.comment("Distances in blocks").push("distances");
        HOME_RADIUS = b.comment("Radius around the settlement centre in which home guards stay.")
                .defineInRange("homeRadius", 32, 4, 128);
        SETTLEMENT_RADIUS = b.comment("Horizontal distance from a settlement centre that still belongs to the settlement.")
                .defineInRange("settlementRadius", 96, 16, 512);
        MAX_RETURN_DISTANCE = b.comment("A dismissed guard farther than this from its home takes the spot as its new home (home guards) or waits there (assigned guards).")
                .defineInRange("maxReturnDistance", 160, 16, 1024);
        b.pop();

        b.comment("Weights of the garrison buildings in the house pools of new villages (plains, desert, savanna, taiga, snowy).",
                "A vanilla house pool weighs 68 to 87 in total and most vanilla houses weigh 2. 0 turns a building off.",
                "Read when a world or server starts; only newly generated villages are affected.").push("villageBuildings");
        WEIGHT_BARRACKS = weight(b, "barracks", 2);
        WEIGHT_GUARD_TOWER = weight(b, "guardTower", 1);
        WEIGHT_ARMOURY = weight(b, "armoury", 1);
        b.pop();

        b.comment("Guards placed by world generation (only newly generated villages are affected).").push("worldgenGuards");
        VILLAGE_GUARDS = b.comment("Guards that spawn around the town centre of every plains, desert, savanna, taiga and snowy village",
                        "(not zombie villages). Replaces the base mod's own village guards, which it only placed in the first",
                        "village of each server run. 0 turns village guards off. Garrison buildings always add 2 guards each.")
                .defineInRange("villageGuards", 6, 0, 32);
        b.pop();

        SPEC = b.build();
    }

    private static ModConfigSpec.DoubleValue decay(ModConfigSpec.Builder b, String name, double def) {
        return b.defineInRange(name, def, 0.0, 1.0);
    }

    private static ModConfigSpec.DoubleValue recovery(ModConfigSpec.Builder b, String name, double def) {
        return b.defineInRange(name, def, 0.0, 1000.0);
    }

    private static ModConfigSpec.IntValue chase(ModConfigSpec.Builder b, String name, int def) {
        return b.defineInRange(name, def, 0, 128);
    }

    private static ModConfigSpec.IntValue weight(ModConfigSpec.Builder b, String name, int def) {
        return b.defineInRange(name, def, 0, 50);
    }

    private GarrisonConfig() {}
}
