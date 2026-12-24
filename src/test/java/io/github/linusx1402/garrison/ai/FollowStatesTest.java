package io.github.linusx1402.garrison.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.linusx1402.garrison.network.FollowState;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class FollowStatesTest {
    private static final UUID ME = UUID.randomUUID();
    private static final UUID OTHER = UUID.randomUUID();

    @Test
    void notFollowingIsNone() {
        assertEquals(FollowState.NONE, FollowStates.of(false, Optional.empty(), false, false, ME));
        assertEquals(FollowState.NONE, FollowStates.of(false, Optional.of(ME), false, true, ME), "a stale leader without the follow flag");
    }

    @Test
    void followingTheViewer() {
        assertEquals(FollowState.FOLLOWING_YOU, FollowStates.of(true, Optional.of(ME), false, false, ME));
    }

    @Test
    void holdingForTheViewer() {
        assertEquals(FollowState.HOLDING_FOR_YOU, FollowStates.of(true, Optional.of(ME), true, false, ME));
    }

    @Test
    void followingSomeoneElse() {
        assertEquals(FollowState.FOLLOWING_OTHER, FollowStates.of(true, Optional.of(OTHER), false, false, ME));
        assertEquals(FollowState.FOLLOWING_OTHER, FollowStates.of(true, Optional.of(OTHER), true, false, ME), "holding for another leader");
    }

    @Test
    void followingWithoutLeaderIsTheBaseModFollow() {
        assertEquals(FollowState.FOLLOWING_OTHER, FollowStates.of(true, Optional.empty(), false, true, ME));
        assertEquals(FollowState.NONE, FollowStates.of(true, Optional.empty(), false, false, ME), "its owner is gone: the follow ends");
    }
}
