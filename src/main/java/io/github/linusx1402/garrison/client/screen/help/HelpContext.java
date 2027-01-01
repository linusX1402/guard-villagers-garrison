package io.github.linusx1402.garrison.client.screen.help;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.config.LiveConfig;
import io.github.linusx1402.garrison.land.SettlementLevel;
import io.github.linusx1402.garrison.reputation.RankProgress;
import io.github.linusx1402.garrison.rules.SettlementLevels;
import io.github.linusx1402.garrison.rules.SettlementLevels.LevelSpec;
import io.github.linusx1402.garrison.rules.SettlementLevels.LevelTable;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.jspecify.annotations.Nullable;

/**
 * What some sections need from the screen that shows them. The rank figures come from the player's own progress when
 * the screen has it (the board's snapshot), otherwise from the live config. Every other number a help text quotes is read
 * from the live (synced) config here, never written into the lang file.
 */
public record HelpContext(@Nullable RankProgress rank) {
    public static final HelpContext EMPTY = new HelpContext(null);

    /** Reputation needed for the commander rank, as shown. */
    public String threshold() {
        return rank != null ? io.github.linusx1402.garrison.client.screen.Ui.whole(rank.threshold()) : LiveConfig.number(GarrisonConfig.REPUTATION_THRESHOLD);
    }

    public int requiredKills() {
        return rank != null ? rank.requiredKills() : LiveConfig.get(GarrisonConfig.KILLS_FOR_SERVICE);
    }

    /** Failed tries after which a guard counts as stuck. */
    public String stuckAfter() {
        return LiveConfig.number(GarrisonConfig.STUCK_AFTER_FAILURES);
    }

    /** Minutes between two tries of a stuck guard. */
    public String stuckRetryMinutes() {
        return LiveConfig.minutes(GarrisonConfig.STUCK_RETRY_TICKS);
    }

    /** Minutes a following guard waits for a leader who is gone. */
    public String holdMinutes() {
        return LiveConfig.minutes(GarrisonConfig.FOLLOW_HOLD_TIMEOUT_TICKS);
    }

    /** Blocks from its duty beyond which a guard pulled away settles where it is. */
    public String returnDistance() {
        return LiveConfig.number(GarrisonConfig.MAX_RETURN_DISTANCE);
    }

    /** Largest gap in blocks between two neighbouring route points. */
    public String patrolSpacing() {
        return LiveConfig.number(GarrisonConfig.MAX_PATROL_SPACING);
    }

    /** Blocks within which a guard takes orders from the scroll. */
    public String scrollOrderRange() {
        return LiveConfig.number(GarrisonConfig.SCROLL_ORDER_RANGE);
    }

    /** Blocks around its home in which a home guard stays. */
    public String homeRadius() {
        return LiveConfig.number(GarrisonConfig.HOME_RADIUS);
    }

    /** In-game days a roster guard may go unseen before it is forgotten. */
    public String rosterStaleDays() {
        return LiveConfig.number(GarrisonConfig.ROSTER_STALE_DAYS);
    }

    /** The chunk limit, guard limit and upgrade reputation of one settlement level, as numbers for lang text. */
    public record Level(String chunks, String guards, String reputation) {}

    /** The limits of {@code level} from the config (an Outpost comes with founding, so its reputation is 0). */
    public Level level(SettlementLevel level) {
        LevelSpec spec = SettlementLevels.spec(level, new LevelTable(
                spec(GarrisonConfig.OUTPOST_MAX_CHUNKS, GarrisonConfig.OUTPOST_MAX_GUARDS, null),
                spec(GarrisonConfig.HAMLET_MAX_CHUNKS, GarrisonConfig.HAMLET_MAX_GUARDS, GarrisonConfig.HAMLET_REPUTATION),
                spec(GarrisonConfig.VILLAGE_MAX_CHUNKS, GarrisonConfig.VILLAGE_MAX_GUARDS, GarrisonConfig.VILLAGE_REPUTATION),
                spec(GarrisonConfig.TOWN_MAX_CHUNKS, GarrisonConfig.TOWN_MAX_GUARDS, GarrisonConfig.TOWN_REPUTATION),
                spec(GarrisonConfig.CASTLE_MAX_CHUNKS, GarrisonConfig.CASTLE_MAX_GUARDS, GarrisonConfig.CASTLE_REPUTATION)));
        return new Level(Integer.toString(spec.maxChunks()), Integer.toString(spec.maxGuards()),
                io.github.linusx1402.garrison.client.screen.Ui.whole(spec.reputation()));
    }

    private static LevelSpec spec(ModConfigSpec.IntValue chunks, ModConfigSpec.IntValue guards, ModConfigSpec.DoubleValue reputation) {
        return new LevelSpec(LiveConfig.get(chunks), LiveConfig.get(guards), reputation == null ? 0.0 : LiveConfig.get(reputation));
    }

    /** The guard caps of the lowest and the highest settlement level (Outpost and Castle). */
    public record Range(int min, int max) {}

    /** Most guards a settlement holds, from Outpost to Castle. */
    public Range settlementGuardCaps() {
        return new Range(LiveConfig.get(GarrisonConfig.OUTPOST_MAX_GUARDS), LiveConfig.get(GarrisonConfig.CASTLE_MAX_GUARDS));
    }

    /** Most personal guards a player keeps. */
    public String personalGuardCap() {
        return LiveConfig.number(GarrisonConfig.PERSONAL_GUARD_CAP);
    }

    /** Reputation needed to recruit a village guard. */
    public String recruitMinReputation() {
        return LiveConfig.number(GarrisonConfig.RECRUIT_MIN_REPUTATION);
    }

    /** Emeralds the first guard recruited from a settlement costs. */
    public String recruitBaseCost() {
        return LiveConfig.number(GarrisonConfig.RECRUIT_BASE_COST);
    }

    /** Extra emeralds per guard already recruited from the same settlement. */
    public String recruitCostStep() {
        return LiveConfig.number(GarrisonConfig.RECRUIT_COST_STEP);
    }

    /** Emeralds a stray costs (flat). */
    public String strayRecruitCost() {
        return LiveConfig.number(GarrisonConfig.STRAY_RECRUIT_COST);
    }

    /** Blocks from a village centre within which a stray drifts toward it. */
    public String strayVillageRange() {
        return LiveConfig.number(GarrisonConfig.STRAY_VILLAGE_RANGE);
    }

    /** Reputation needed to turn a villager into a guard. */
    public String convertMinReputation() {
        return LiveConfig.number(GarrisonConfig.CONVERT_MIN_REPUTATION);
    }

    /** Blocks from the camp centre within which its area and posts must lie. */
    public String campMaxRadius() {
        return LiveConfig.number(GarrisonConfig.CAMP_MAX_RADIUS);
    }

    /** Most posts a camp has. */
    public String campMaxPosts() {
        return LiveConfig.number(GarrisonConfig.CAMP_MAX_POSTS);
    }

    /** Whether villages are registered automatically. */
    public boolean autoDetectVillages() {
        return LiveConfig.get(GarrisonConfig.AUTO_DETECT_VILLAGES);
    }

    /** Percent of the recruit price added per armour piece of iron quality. */
    public String gearArmourPercent() {
        return LiveConfig.number(GarrisonConfig.RECRUIT_GEAR_ARMOUR_PERCENT);
    }

    /** Percent of the recruit price added for the main-hand weapon. */
    public String gearWeaponPercent() {
        return LiveConfig.number(GarrisonConfig.RECRUIT_GEAR_WEAPON_PERCENT);
    }

    /** Percent of the recruit price added for a shield. */
    public String gearOffhandPercent() {
        return LiveConfig.number(GarrisonConfig.RECRUIT_GEAR_OFFHAND_PERCENT);
    }

    /** Durability percent below which a guard goes to repair its gear. */
    public String repairThresholdPercent() {
        return Long.toString(Math.round(LiveConfig.get(GarrisonConfig.GUARD_REPAIR_THRESHOLD) * 100));
    }

    /** Durability percent a grindstone visit gives back per worn-out item. */
    public String repairAmountPercent() {
        return Long.toString(Math.round(LiveConfig.get(GarrisonConfig.GUARD_REPAIR_AMOUNT) * 100));
    }

    /** Blocks within which a guard looks for a grindstone. */
    public String repairRange() {
        return LiveConfig.number(GarrisonConfig.GUARD_REPAIR_RANGE);
    }

    /** Minutes between two repair visits. */
    public String repairCooldownMinutes() {
        return LiveConfig.minutes(GarrisonConfig.GUARD_REPAIR_COOLDOWN_TICKS);
    }

    /** Most settlements one player can own. */
    public String ownedLimit() {
        return LiveConfig.number(GarrisonConfig.OWNED_SETTLEMENT_LIMIT);
    }

    /** Emeralds claiming an unowned settlement costs. */
    public String claimPrice() {
        return LiveConfig.number(GarrisonConfig.CLAIM_PRICE);
    }

    /** Whether managers may take out or release guards another player moved into the settlement. */
    public boolean managersMayRemoveGuards() {
        return LiveConfig.get(GarrisonConfig.MANAGERS_MAY_REMOVE_GUARDS);
    }

    /** Extra emeralds for recruiting a mounted guard. */
    public String recruitMountedSurcharge() {
        return LiveConfig.number(GarrisonConfig.RECRUIT_MOUNTED_SURCHARGE);
    }

    /** Blocks around a guard the Mount order looks for a horse. */
    public String mountSearchRadius() {
        return LiveConfig.number(GarrisonConfig.MOUNT_SEARCH_RADIUS);
    }

    /** Blocks within which an unseated guard remounts by itself. */
    public String remountRadius() {
        return LiveConfig.number(GarrisonConfig.REMOUNT_RADIUS);
    }

    /** Seconds an unseated guard has to remount. */
    public String remountSeconds() {
        return LiveConfig.seconds(GarrisonConfig.REMOUNT_TIMEOUT_TICKS);
    }

    /** How many times as long as on foot a horse path may be. */
    public String detourFactor() {
        return LiveConfig.number(GarrisonConfig.MOUNTED_DETOUR_FACTOR);
    }

    /** Extra blocks a horse path may take per leg. */
    public String detourSlack() {
        return LiveConfig.number(GarrisonConfig.MOUNTED_DETOUR_SLACK);
    }

    /** Distance at which a mounted guard starts following. */
    public String mountedFollowStart() {
        return LiveConfig.number(GarrisonConfig.MOUNTED_FOLLOW_START_DISTANCE);
    }

    /** Distance at which a mounted guard stops following. */
    public String mountedFollowStop() {
        return LiveConfig.number(GarrisonConfig.MOUNTED_FOLLOW_STOP_DISTANCE);
    }

    /** Distance above which a mounted follower speeds up. */
    public String mountedCatchUp() {
        return LiveConfig.number(GarrisonConfig.MOUNTED_CATCH_UP_DISTANCE);
    }

    /** Distance above which horse and rider are teleported. */
    public String mountedTeleport() {
        return LiveConfig.number(GarrisonConfig.MOUNTED_FOLLOW_TELEPORT_DISTANCE);
    }

    /** Weight of the stable among the garrison buildings. */
    public String stableWeight() {
        return LiveConfig.number(GarrisonConfig.WEIGHT_STABLE);
    }

    /** Mounted guards per village, from the config. */
    public String mountedGuardsPerVillage() {
        return LiveConfig.number(GarrisonConfig.MOUNTED_GUARDS_PER_VILLAGE);
    }
}
