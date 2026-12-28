package io.github.linusx1402.garrison.settlement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.model.ShapeReach;
import io.github.linusx1402.garrison.settlement.ZoneLogic.Candidate;
import io.github.linusx1402.garrison.settlement.ZoneLogic.Zone;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ZoneLogicTest {
    @Test
    void insideOutskirtsOutside() {
        assertEquals(Zone.INSIDE, ZoneLogic.zoneOf(96, 96, 128));
        assertEquals(Zone.OUTSKIRTS, ZoneLogic.zoneOf(96.5, 96, 128));
        assertEquals(Zone.OUTSKIRTS, ZoneLogic.zoneOf(128, 96, 128));
        assertEquals(Zone.NONE, ZoneLogic.zoneOf(128.1, 96, 128));
    }

    @Test
    void deskReachesFartherThanVillage() {
        int village = ShapeReach.reach(SettlementKind.VILLAGE, 96, 32, 192);
        int desk = ShapeReach.reach(SettlementKind.BOARD, 96, 32, 192);
        assertEquals(Zone.NONE, ZoneLogic.zoneOf(150, 96, village));
        assertEquals(Zone.OUTSKIRTS, ZoneLogic.zoneOf(150, 96, desk));
    }

    @Test
    void insideAnyWinsOverNearerOutskirts() {
        var found = ZoneLogic.find(List.of(new Candidate<>("a", 100, 96, 192), new Candidate<>("b", 90, 96, 128)));
        assertEquals("b", found.id());
        assertEquals(Zone.INSIDE, found.zone());
        var two = ZoneLogic.find(List.of(new Candidate<>("a", 150, 96, 192), new Candidate<>("b", 110, 96, 128)));
        assertEquals("b", two.id());
        assertEquals(Zone.OUTSKIRTS, two.zone());
        var both = ZoneLogic.find(List.of(new Candidate<>("a", 80, 96, 192), new Candidate<>("b", 60, 96, 128)));
        assertEquals("b", both.id());
    }

    @Test
    void nothingNear() {
        assertNull(ZoneLogic.find(List.of(new Candidate<>("a", 300, 96, 192))));
        assertNull(ZoneLogic.find(List.<Candidate<String>>of()));
    }

    @Test
    void warningRepeatsEveryTenSeconds() {
        assertTrue(ZoneLogic.warnNow(true, 5, 5));
        assertFalse(ZoneLogic.warnNow(false, 100, 0));
        assertFalse(ZoneLogic.warnNow(false, 199, 0));
        assertTrue(ZoneLogic.warnNow(false, 200, 0));
    }

    @Test
    void bannerCooldownPerSettlement() {
        Map<String, Long> left = new HashMap<>();
        assertTrue(ZoneLogic.bannerAllowed(left, "a", 0), "first visit");
        left.put("a", 5000L);
        assertFalse(ZoneLogic.bannerAllowed(left, "a", 6199), "back within a minute, however long the visit was");
        assertTrue(left.isEmpty(), "entering clears the timer");
        left.put("a", 7000L);
        assertTrue(ZoneLogic.bannerAllowed(left, "b", 7100), "another settlement");
        assertTrue(ZoneLogic.bannerAllowed(left, "a", 8200), "a full minute away");
    }
}
