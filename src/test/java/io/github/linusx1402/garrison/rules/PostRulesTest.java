package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.rules.PostRules.Claim;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class PostRulesTest {
    private static final UUID G1 = UUID.randomUUID();
    private static final UUID G2 = UUID.randomUUID();
    private static final UUID G3 = UUID.randomUUID();
    private static final UUID TERRITORY = UUID.randomUUID();
    private static final UUID POST = UUID.randomUUID();
    private static final UUID ROUTE = UUID.randomUUID();
    private static final UUID CAMP = UUID.randomUUID();

    private static Claim claim(UUID guard, GuardRole role, UUID post, UUID route) {
        return new Claim(guard, role, role.isCamp() ? Optional.empty() : Optional.of(TERRITORY), Optional.ofNullable(post), Optional.ofNullable(route));
    }

    @Test
    void oneHolderPerPostExceptTheGuardItself() {
        List<Claim> claims = List.of(claim(G1, GuardRole.POST, POST, null), claim(G2, GuardRole.AREA, null, null));
        assertEquals(Optional.of(G1), PostRules.holder(claims, POST, G2));
        assertEquals(Optional.empty(), PostRules.holder(claims, POST, G1), "the holder is no obstacle to itself");
        assertEquals(Optional.of(G1), PostRules.holder(claims, POST, null));
        assertEquals(Optional.empty(), PostRules.holder(claims, UUID.randomUUID(), G2));
    }

    @Test
    void onlyPostRolesHoldAPost() {
        for (GuardRole role : GuardRole.values()) {
            boolean holds = role == GuardRole.POST || role == GuardRole.CAMP_POST;
            assertEquals(holds, PostRules.holder(List.of(claim(G1, role, POST, null)), POST, null).isPresent(), role.name());
        }
    }

    @Test
    void anOldDoubleBlocksEachOfThemAndEveryoneElse() {
        List<Claim> two = List.of(claim(G1, GuardRole.POST, POST, null), claim(G2, GuardRole.POST, POST, null));
        assertEquals(Optional.of(G2), PostRules.holder(two, POST, G1));
        assertEquals(Optional.of(G1), PostRules.holder(two, POST, G3));
        assertEquals(List.of(G1, G2), PostRules.tally(two, null).get(POST));
    }

    @Test
    void tallyCountsPerShape() {
        Map<UUID, List<UUID>> t = PostRules.tally(List.of(claim(G1, GuardRole.PATROL, null, ROUTE), claim(G2, GuardRole.PATROL, null, ROUTE),
                claim(G3, GuardRole.AREA, null, null), claim(UUID.randomUUID(), GuardRole.HOME, POST, ROUTE)), CAMP);
        assertEquals(Map.of(ROUTE, List.of(G1, G2), TERRITORY, List.of(G3)), t);
        assertEquals(Map.of(CAMP, List.of(G1), POST, List.of(G2)), PostRules.tally(List.of(claim(G1, GuardRole.CAMP, null, null),
                claim(G2, GuardRole.CAMP_POST, POST, null)), CAMP));
        assertEquals(Map.of(), PostRules.tally(List.of(claim(G1, GuardRole.CAMP, null, null)), null));
    }
}
