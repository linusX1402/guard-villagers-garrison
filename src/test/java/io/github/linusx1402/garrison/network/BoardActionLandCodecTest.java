package io.github.linusx1402.garrison.network;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.model.Limits;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

/** The land board actions: round trip, bounded lists, nothing left over. */
class BoardActionLandCodecTest {
    private static BoardAction roundTrip(BoardAction action) {
        ByteBuf buf = Unpooled.buffer();
        BoardAction.STREAM_CODEC.encode(buf, action);
        BoardAction out = BoardAction.STREAM_CODEC.decode(buf);
        assertEquals(0, buf.readableBytes(), "the whole packet is read");
        return out;
    }

    private static List<Long> chunks(int n) {
        List<Long> out = new ArrayList<>();
        for (int i = 0; i < n; i++) out.add(ChunkPos.pack(i - 3, -i));
        return out;
    }

    @Test
    void applyLandRoundTrips() {
        BoardAction a = new BoardAction.ApplyLand(chunks(5), List.of(ChunkPos.pack(-1_000_000, 1_000_000)));
        assertEquals(a, roundTrip(a));
        BoardAction empty = new BoardAction.ApplyLand(List.of(), List.of());
        assertEquals(empty, roundTrip(empty));
    }

    @Test
    void applyLandKeepsPackedPositions() {
        BoardAction.ApplyLand a = (BoardAction.ApplyLand) roundTrip(new BoardAction.ApplyLand(List.of(ChunkPos.pack(-7, 12)), List.of()));
        ChunkPos c = ChunkPos.unpack(a.claim().get(0));
        assertEquals(-7, c.x());
        assertEquals(12, c.z());
    }

    @Test
    void upgradeRoundTrips() {
        assertEquals(new BoardAction.UpgradeLevel(), roundTrip(new BoardAction.UpgradeLevel()));
    }

    @Test
    void fullBatchesAreAccepted() {
        BoardAction a = new BoardAction.ApplyLand(chunks(Limits.LAND_BATCH), chunks(Limits.LAND_BATCH));
        assertEquals(a, roundTrip(a));
    }

    @Test
    void oversizeListsAreRejectedOnEncodeAndDecode() {
        BoardAction big = new BoardAction.ApplyLand(chunks(Limits.LAND_BATCH + 1), List.of());
        assertThrows(RuntimeException.class, () -> BoardAction.STREAM_CODEC.encode(Unpooled.buffer(), big));
        BoardAction bigRelease = new BoardAction.ApplyLand(List.of(), chunks(Limits.LAND_BATCH + 1));
        assertThrows(RuntimeException.class, () -> BoardAction.STREAM_CODEC.encode(Unpooled.buffer(), bigRelease));

        // A hand-made packet that claims a huge list is refused before it is read.
        ByteBuf raw = Unpooled.buffer();
        raw.writeByte(17);
        net.minecraft.network.VarInt.write(raw, Limits.LAND_BATCH + 1);
        assertThrows(RuntimeException.class, () -> BoardAction.STREAM_CODEC.decode(raw));
        ByteBuf huge = Unpooled.buffer();
        huge.writeByte(17);
        net.minecraft.network.VarInt.write(huge, Integer.MAX_VALUE);
        assertThrows(RuntimeException.class, () -> BoardAction.STREAM_CODEC.decode(huge));
    }
}
