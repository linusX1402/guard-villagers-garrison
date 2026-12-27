package io.github.linusx1402.garrison.support;

import io.github.linusx1402.garrison.GarrisonConfig;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

/** Server-side glue for clerics healing in raids; see the base-mod mixins {@code HealGuardAndHeroMixin} and {@code VillagerHelpMixin}. */
public final class ClericRaid {
    /** Game time of each cleric's last raid heal. Weak, so unloaded or removed clerics (and their world) are not kept alive. */
    private static final Map<Entity, Long> LAST_HEAL = new WeakHashMap<>();

    private ClericRaid() {}

    /** A raid at the position that is running: getRaidAt also returns one that is already won or lost (celebration). */
    public static boolean ongoing(ServerLevel level, net.minecraft.core.BlockPos pos) {
        net.minecraft.world.entity.raid.Raid raid = level.getRaidAt(pos);
        return raid != null && raid.isActive() && !raid.isOver();
    }

    /** True while the raid rules apply to this cleric: server side, feature on, and a running raid at its position. */
    public static boolean active(Entity cleric) {
        if (!(cleric.level() instanceof ServerLevel level)) return false;
        int seconds = GarrisonConfig.CLERIC_RAID_HEAL_SECONDS.get();
        return ClericRaidRules.applies(ongoing(level, cleric.blockPosition()), seconds);
    }

    public static int limit(Entity cleric, int original) {
        return active(cleric) ? Integer.MAX_VALUE : original;
    }

    public static boolean ready(Entity cleric) {
        long last = LAST_HEAL.getOrDefault(cleric, ClericRaidRules.NEVER);
        return ClericRaidRules.ready(last, cleric.level().getGameTime(), GarrisonConfig.CLERIC_RAID_HEAL_SECONDS.get());
    }

    public static void recordHeal(Entity cleric) {
        LAST_HEAL.put(cleric, cleric.level().getGameTime());
    }
}
