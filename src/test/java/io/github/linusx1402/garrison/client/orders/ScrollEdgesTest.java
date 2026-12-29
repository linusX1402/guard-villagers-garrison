package io.github.linusx1402.garrison.client.orders;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.land.LandGeometry;
import java.util.Set;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

/** Which zone the scroll's status line names. */
class ScrollEdgesTest {
    @Test
    void zoneTextKey() {
        Set<ChunkPos> land = LandGeometry.square(new ChunkPos(0, 0), 1);
        assertEquals("inside", PreviewScenes.zoneKey(land, 8, 8));
        assertEquals("inside", PreviewScenes.zoneKey(land, -16, 24));
        assertEquals("inside", PreviewScenes.zoneKey(land, 31.9, 31.9));
        assertEquals("outskirts", PreviewScenes.zoneKey(land, 32.1, 0.5));
        assertEquals("outskirts", PreviewScenes.zoneKey(land, -16.1, 0.5));
        assertEquals("outskirts", PreviewScenes.zoneKey(Set.of(), 0.5, 0.5));
    }
}
