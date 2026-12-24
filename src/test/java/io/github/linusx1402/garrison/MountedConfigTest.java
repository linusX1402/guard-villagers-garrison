package io.github.linusx1402.garrison;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class MountedConfigTest {
    @Test
    void defaultsMatchSpecTable() {
        assertEquals(true, MountedConfig.MOUNTED_GUARDS_IN_VILLAGES.getDefault());
        assertEquals(1, MountedConfig.MOUNTED_GUARDS_PER_VILLAGE.getDefault());
        assertEquals(8, MountedConfig.MOUNTED_SPAWN_SEARCH_RADIUS.getDefault());
        assertEquals(16, MountedConfig.MOUNT_SEARCH_RADIUS.getDefault());
        assertEquals(400, MountedConfig.MOUNT_WALK_TIMEOUT_TICKS.getDefault());
        assertEquals(6, MountedConfig.REMOUNT_RADIUS.getDefault());
        assertEquals(200, MountedConfig.REMOUNT_TIMEOUT_TICKS.getDefault());
        assertEquals(0.4, MountedConfig.MOUNTED_SPEED_BONUS.getDefault());
        assertEquals(10, MountedConfig.MOUNTED_FOLLOW_START_DISTANCE.getDefault());
        assertEquals(5, MountedConfig.MOUNTED_FOLLOW_STOP_DISTANCE.getDefault());
        assertEquals(20, MountedConfig.MOUNTED_CATCH_UP_DISTANCE.getDefault());
        assertEquals(32, MountedConfig.MOUNTED_FOLLOW_TELEPORT_DISTANCE.getDefault());
        assertEquals(1.5, MountedConfig.MOUNTED_DETOUR_FACTOR.getDefault());
        assertEquals(8, MountedConfig.MOUNTED_DETOUR_SLACK.getDefault());
        assertEquals(0.5, MountedConfig.MOUNTED_AREA_MIN_SHARE.getDefault());
        assertEquals(96, MountedConfig.MOUNTED_CHECK_MAX_DISTANCE.getDefault());
        assertEquals(1200, MountedConfig.MOUNTED_CHECK_CACHE_TICKS.getDefault());
        assertEquals(30, MountedConfig.RIDE_BLOCKERS_HIGHLIGHT_SECONDS.getDefault());
        assertEquals(6, MountedConfig.RECRUIT_MOUNTED_SURCHARGE.getDefault());
        assertEquals(0.05, MountedConfig.SPAWN_ARMOUR_ENCHANT_CHANCE.getDefault());
    }
}
