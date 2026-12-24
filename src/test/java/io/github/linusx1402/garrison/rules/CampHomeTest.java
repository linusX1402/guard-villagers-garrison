package io.github.linusx1402.garrison.rules;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class CampHomeTest {
    private static final GlobalPos CENTRE = GlobalPos.of(Level.OVERWORLD, new BlockPos(100, 64, 100));

    @Test
    void nearHomeIsKept() {
        GlobalPos moved = GlobalPos.of(Level.OVERWORLD, new BlockPos(110, 64, 95));
        assertEquals(moved, CampHome.pick(Optional.of(moved), CENTRE, 160));
        assertEquals(CENTRE, CampHome.pick(Optional.of(CENTRE), CENTRE, 160));
    }

    @Test
    void homeAtTheLimitIsKeptAndBeyondIsNot() {
        GlobalPos edge = GlobalPos.of(Level.OVERWORLD, new BlockPos(260, 64, 100));
        GlobalPos past = GlobalPos.of(Level.OVERWORLD, new BlockPos(261, 64, 100));
        assertEquals(edge, CampHome.pick(Optional.of(edge), CENTRE, 160));
        assertEquals(CENTRE, CampHome.pick(Optional.of(past), CENTRE, 160));
    }

    @Test
    void farHomeGivesWayToTheCentre() {
        GlobalPos old = GlobalPos.of(Level.OVERWORLD, new BlockPos(5_000, 64, -3_000));
        assertEquals(CENTRE, CampHome.pick(Optional.of(old), CENTRE, 160));
    }

    @Test
    void otherDimensionGivesWayToTheCentre() {
        GlobalPos nether = GlobalPos.of(Level.NETHER, new BlockPos(100, 64, 100));
        assertEquals(CENTRE, CampHome.pick(Optional.of(nether), CENTRE, 160));
    }

    @Test
    void noStoredHomeGivesTheCentre() {
        assertEquals(CENTRE, CampHome.pick(Optional.empty(), CENTRE, 160));
    }
}
