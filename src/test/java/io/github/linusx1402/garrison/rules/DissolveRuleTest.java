package io.github.linusx1402.garrison.rules;

import static io.github.linusx1402.garrison.rules.DissolveRule.Outcome.PERSONAL;
import static io.github.linusx1402.garrison.rules.DissolveRule.Outcome.STRAY;
import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.rules.DissolveRule.Member;
import io.github.linusx1402.garrison.rules.DissolveRule.Outcome;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DissolveRuleTest {
    private static final UUID A = UUID.randomUUID();
    private static final UUID B = UUID.randomUUID();

    private static Member owned(UUID owner, long since) {
        return new Member(UUID.randomUUID(), Optional.of(owner), since);
    }

    private static Member village(long since) {
        return new Member(UUID.randomUUID(), Optional.empty(), since);
    }

    @Test
    void unownedBecomeStrays() {
        Member v1 = village(10);
        Member v2 = village(0);
        Map<UUID, Outcome> out = DissolveRule.decide(List.of(v1, v2), Map.of(), 8);
        assertEquals(STRAY, out.get(v1.guard()));
        assertEquals(STRAY, out.get(v2.guard()));
    }

    @Test
    void oldestTakeTheFreeSlots() {
        Member newest = owned(A, 30);
        Member oldest = owned(A, 10);
        Member middle = owned(A, 20);
        Map<UUID, Outcome> out = DissolveRule.decide(List.of(newest, oldest, middle), Map.of(A, 1), 3);
        assertEquals(PERSONAL, out.get(oldest.guard()));
        assertEquals(PERSONAL, out.get(middle.guard()));
        assertEquals(STRAY, out.get(newest.guard()), "a returned guard uses up a slot for the next one");
        assertEquals(List.of(newest.guard(), oldest.guard(), middle.guard()), new ArrayList<>(out.keySet()), "input order");
    }

    @Test
    void ownerAtOrOverCapGetsNothingBack() {
        Member m1 = owned(A, 10);
        Member m2 = owned(A, 20);
        Map<UUID, Outcome> over = DissolveRule.decide(List.of(m1, m2), Map.of(A, 9), 8);
        assertEquals(STRAY, over.get(m1.guard()));
        assertEquals(STRAY, over.get(m2.guard()));
        Map<UUID, Outcome> full = DissolveRule.decide(List.of(m1), Map.of(A, 8), 8);
        assertEquals(STRAY, full.get(m1.guard()));
        Map<UUID, Outcome> zeroCap = DissolveRule.decide(List.of(m1), Map.of(), 0);
        assertEquals(STRAY, zeroCap.get(m1.guard()));
    }

    @Test
    void ownersHaveSeparateSlots() {
        Member a1 = owned(A, 10);
        Member a2 = owned(A, 20);
        Member b1 = owned(B, 30);
        Member v = village(5);
        Map<UUID, Outcome> out = DissolveRule.decide(List.of(a1, b1, a2, v), Map.of(A, 1, B, 1), 2);
        assertEquals(PERSONAL, out.get(a1.guard()));
        assertEquals(STRAY, out.get(a2.guard()));
        assertEquals(PERSONAL, out.get(b1.guard()), "B's slot is not used up by A's guards");
        assertEquals(STRAY, out.get(v.guard()));
    }

    @Test
    void unknownMemberSinceCountsAsOldestAndTiesGoByUuid() {
        Member known = owned(A, 5);
        Member unknown = owned(A, 0);
        Map<UUID, Outcome> out = DissolveRule.decide(List.of(known, unknown), Map.of(), 1);
        assertEquals(PERSONAL, out.get(unknown.guard()), "memberSince 0 is the oldest");
        assertEquals(STRAY, out.get(known.guard()));

        List<Member> tied = new ArrayList<>();
        for (int i = 0; i < 6; i++) tied.add(owned(A, 100));
        UUID smallest = tied.stream().map(Member::guard).min(UUID::compareTo).orElseThrow();
        for (int round = 0; round < 5; round++) {
            Collections.shuffle(tied);
            Map<UUID, Outcome> t = DissolveRule.decide(tied, Map.of(), 1);
            assertEquals(PERSONAL, t.get(smallest), "the smallest uuid wins a tie, whatever the order");
            assertEquals(5, t.values().stream().filter(o -> o == STRAY).count());
        }
    }

    @Test
    void emptyInput() {
        assertTrue(DissolveRule.decide(List.of(), Map.of(A, 3), 8).isEmpty());
    }

    @Test
    void fallbackWithoutSavedOutcome() {
        assertEquals(STRAY, DissolveRule.fallback(false, 0, 8), "unowned");
        assertEquals(PERSONAL, DissolveRule.fallback(true, 7, 8), "a free slot");
        assertEquals(STRAY, DissolveRule.fallback(true, 8, 8), "full");
        assertEquals(STRAY, DissolveRule.fallback(true, 9, 8), "over");
    }
}
