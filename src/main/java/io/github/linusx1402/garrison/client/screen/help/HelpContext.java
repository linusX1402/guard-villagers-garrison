package io.github.linusx1402.garrison.client.screen.help;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.config.LiveConfig;
import io.github.linusx1402.garrison.reputation.RankProgress;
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
}
