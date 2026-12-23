package io.github.linusx1402.garrison.model;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.serialization.JsonOps;
import io.github.linusx1402.garrison.data.GarrisonData;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ActivityLogTest {
    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final UUID VILLAGE = UUID.fromString("00000000-0000-0000-0000-0000000000c1");

    @Test
    void sameKindWithinWindowMerges() {
        GarrisonData data = new GarrisonData();
        data.recordActivity(PLAYER, VILLAGE, LogKind.TRADE, 2, 100);
        data.recordActivity(PLAYER, VILLAGE, LogKind.TRADE, 1.5, 100 + LogEntry.MERGE_WINDOW - 1);
        assertEquals(List.of(new LogEntry(LogKind.TRADE, 2, 3.5, 100 + LogEntry.MERGE_WINDOW - 1)), data.recentActivity(PLAYER, VILLAGE));
    }

    @Test
    void otherKindOrOldEntryPrepends() {
        GarrisonData data = new GarrisonData();
        data.recordActivity(PLAYER, VILLAGE, LogKind.TRADE, 2, 0);
        data.recordActivity(PLAYER, VILLAGE, LogKind.CURE, 5, 10);
        data.recordActivity(PLAYER, VILLAGE, LogKind.CURE, 5, 10 + LogEntry.MERGE_WINDOW);
        List<LogEntry> log = data.recentActivity(PLAYER, VILLAGE);
        assertEquals(3, log.size());
        assertEquals(LogKind.CURE, log.get(0).kind());
        assertEquals(10 + LogEntry.MERGE_WINDOW, log.get(0).lastGameTime());
        assertEquals(LogKind.CURE, log.get(1).kind());
        assertEquals(LogKind.TRADE, log.get(2).kind());
    }

    @Test
    void capsAtLimitNewestFirst() {
        GarrisonData data = new GarrisonData();
        for (int i = 0; i < 12; i++) {
            data.recordActivity(PLAYER, VILLAGE, i % 2 == 0 ? LogKind.TRADE : LogKind.CURE, i, i * 10_000L);
        }
        List<LogEntry> log = data.recentActivity(PLAYER, VILLAGE);
        assertEquals(Limits.ACTIVITY_LOG, log.size());
        assertEquals(11 * 10_000L, log.getFirst().lastGameTime());
        assertEquals(4 * 10_000L, log.getLast().lastGameTime());
    }

    @Test
    void keyedByPlayerAndSettlement() {
        GarrisonData data = new GarrisonData();
        data.recordActivity(PLAYER, VILLAGE, LogKind.RAID, 1, 0);
        assertTrue(data.recentActivity(OTHER, VILLAGE).isEmpty());
        assertTrue(data.recentActivity(PLAYER, OTHER).isEmpty());
    }

    @Test
    void codecRoundTripAndOldSavesLoad() {
        GarrisonData data = new GarrisonData();
        data.recordActivity(PLAYER, VILLAGE, LogKind.KILL_GUARD, -20, 77);
        data.recordActivity(PLAYER, VILLAGE, LogKind.TRADE, 2, 90);
        var json = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow();
        GarrisonData back = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(data.recentActivity(PLAYER, VILLAGE), back.recentActivity(PLAYER, VILLAGE));

        var old = json.getAsJsonObject().deepCopy();
        old.remove("activity_log");
        GarrisonData loaded = GarrisonData.CODEC.parse(JsonOps.INSTANCE, old).getOrThrow();
        assertTrue(loaded.recentActivity(PLAYER, VILLAGE).isEmpty());
    }
}
