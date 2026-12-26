package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.linusx1402.garrison.rules.ReleaseRule.Target;
import org.junit.jupiter.api.Test;

class ReleaseRuleTest {
    @Test
    void backToTheOriginWhenItExistsHereAndHasRoom() {
        assertEquals(Target.ORIGIN, ReleaseRule.target(true, true, true, false));
    }

    @Test
    void aMemberOfItsOriginStays() {
        assertEquals(Target.STAY_MEMBER, ReleaseRule.target(true, true, true, true));
        assertEquals(Target.STAY_MEMBER, ReleaseRule.target(true, true, false, true), "it already has its slot, even when full");
    }

    @Test
    void otherwiseAStray() {
        assertEquals(Target.STRAY, ReleaseRule.target(false, false, false, false), "no origin, or the origin is gone");
        assertEquals(Target.STRAY, ReleaseRule.target(false, true, true, false), "a gone origin ignores the rest");
        assertEquals(Target.STRAY, ReleaseRule.target(true, true, false, false), "the origin is full");
        assertEquals(Target.STRAY, ReleaseRule.target(true, false, true, false), "the origin is in another dimension");
        assertEquals(Target.STRAY, ReleaseRule.target(true, false, false, false));
    }

    @Test
    void aMemberWithoutAnOriginStaysMember() {
        assertEquals(Target.STAY_MEMBER, ReleaseRule.target(false, false, false, false, true));
        assertEquals(Target.STAY_MEMBER, ReleaseRule.target(false, true, true, false, true), "a gone origin counts as none");
    }

    @Test
    void neitherOriginNorSettlementIsAStray() {
        assertEquals(Target.STRAY, ReleaseRule.target(false, false, false, false, false));
        assertEquals(Target.STRAY, ReleaseRule.target(false, true, true, false, false));
    }

    @Test
    void theOriginPathsIgnoreMemberOfAny() {
        assertEquals(Target.ORIGIN, ReleaseRule.target(true, true, true, false, true));
        assertEquals(Target.STAY_MEMBER, ReleaseRule.target(true, true, false, true, true));
        assertEquals(Target.STRAY, ReleaseRule.target(true, true, false, false, true), "the origin is full");
        assertEquals(Target.STRAY, ReleaseRule.target(true, false, true, false, true), "the origin is in another dimension");
    }
}
