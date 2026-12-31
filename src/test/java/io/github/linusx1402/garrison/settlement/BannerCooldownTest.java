package io.github.linusx1402.garrison.settlement;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class BannerCooldownTest {
    @Test
    void warningRepeatsEveryTenSeconds() {
        assertTrue(BannerCooldown.warnNow(true, 5, 5));
        assertFalse(BannerCooldown.warnNow(false, 100, 0));
        assertFalse(BannerCooldown.warnNow(false, 199, 0));
        assertTrue(BannerCooldown.warnNow(false, 200, 0));
    }

    @Test
    void bannerCooldownPerSettlement() {
        Map<String, Long> left = new HashMap<>();
        assertTrue(BannerCooldown.bannerAllowed(left, "a", 0), "first visit");
        left.put("a", 5000L);
        assertFalse(BannerCooldown.bannerAllowed(left, "a", 6199), "back within a minute, however long the visit was");
        assertTrue(left.isEmpty(), "entering clears the timer");
        left.put("a", 7000L);
        assertTrue(BannerCooldown.bannerAllowed(left, "b", 7100), "another settlement");
        assertTrue(BannerCooldown.bannerAllowed(left, "a", 8200), "a full minute away");
    }
}
