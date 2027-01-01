package io.github.linusx1402.garrison.land;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import io.github.linusx1402.garrison.model.Limits;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

class SettlementLandTest {
    private static final UUID ID = UUID.fromString("00000000-0000-0000-0000-00000000000a");

    private static JsonObject base() {
        JsonObject o = new JsonObject();
        o.add("settlement", net.minecraft.core.UUIDUtil.CODEC.encodeStart(JsonOps.INSTANCE, ID).getOrThrow());
        return o;
    }

    private static JsonArray chunks(long... values) {
        JsonArray a = new JsonArray();
        for (long v : values) {
            a.add(v);
        }
        return a;
    }

    @Test
    void roundTripJsonAndNbt() {
        SettlementLand land = new SettlementLand(ID, SettlementLevel.TOWN,
                Set.of(new ChunkPos(0, 0), new ChunkPos(-3, 7)), true);
        var json = SettlementLand.CODEC.encodeStart(JsonOps.INSTANCE, land).getOrThrow();
        assertEquals(land, SettlementLand.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
        var nbt = SettlementLand.CODEC.encodeStart(NbtOps.INSTANCE, land).getOrThrow();
        assertEquals(land, SettlementLand.CODEC.parse(NbtOps.INSTANCE, nbt).getOrThrow());
    }

    @Test
    void emptyChunksAreValid() {
        SettlementLand land = new SettlementLand(ID, SettlementLevel.OUTPOST, Set.of(), false);
        var json = SettlementLand.CODEC.encodeStart(JsonOps.INSTANCE, land).getOrThrow();
        assertEquals(land, SettlementLand.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
    }

    @Test
    void missingOptionalFieldsDefault() {
        JsonObject o = base();
        o.add("chunks", chunks(ChunkPos.pack(1, 2)));
        SettlementLand land = SettlementLand.CODEC.parse(JsonOps.INSTANCE, o).getOrThrow();
        assertEquals(SettlementLevel.OUTPOST, land.level());
        assertFalse(land.footprintPending());
        assertTrue(land.contains(new ChunkPos(1, 2)));
    }

    @Test
    void duplicateChunksBecomeOne() {
        long c = ChunkPos.pack(4, 4);
        JsonObject o = base();
        o.add("chunks", chunks(c, c, c));
        assertEquals(1, SettlementLand.CODEC.parse(JsonOps.INSTANCE, o).getOrThrow().chunks().size());
    }

    @Test
    void aLandOverTheNetworkBoundIsSavedAndLoadedWhole() {
        Set<ChunkPos> chunks = new java.util.HashSet<>();
        for (int i = 0; i < Limits.LAND_CHUNKS_MAX + 100; i++) chunks.add(new ChunkPos(i % 40, i / 40));
        SettlementLand land = new SettlementLand(UUID.randomUUID(), SettlementLevel.CASTLE, chunks, false);
        var json = SettlementLand.CODEC.encodeStart(JsonOps.INSTANCE, land).getOrThrow();
        assertEquals(land, SettlementLand.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow());
    }

    @Test
    void unknownLevelFails() {
        JsonObject o = base();
        o.addProperty("level", "metropolis");
        o.add("chunks", chunks());
        assertTrue(SettlementLand.CODEC.parse(JsonOps.INSTANCE, o).error().isPresent());
    }

    @Test
    void withersKeepTheRest() {
        SettlementLand land = new SettlementLand(ID, SettlementLevel.HAMLET, Set.of(new ChunkPos(0, 0)), false);
        assertEquals(SettlementLevel.CASTLE, land.withLevel(SettlementLevel.CASTLE).level());
        assertTrue(land.withPending(true).footprintPending());
        assertEquals(Set.of(new ChunkPos(1, 1)), land.withChunks(Set.of(new ChunkPos(1, 1))).chunks());
        assertEquals(ID, land.withPending(true).settlementId());
    }

    @Test
    void levelOrderAndNext() {
        assertEquals(Optional.of(SettlementLevel.HAMLET), SettlementLevel.OUTPOST.next());
        assertEquals(Optional.of(SettlementLevel.CASTLE), SettlementLevel.TOWN.next());
        assertEquals(Optional.empty(), SettlementLevel.CASTLE.next());
        assertEquals("outpost", SettlementLevel.OUTPOST.key());
        assertEquals(5, SettlementLevel.values().length);
    }

    @Test
    void levelStreamCodec() {
        for (SettlementLevel l : SettlementLevel.values()) {
            ByteBuf buf = Unpooled.buffer();
            SettlementLevel.STREAM_CODEC.encode(buf, l);
            assertEquals(l, SettlementLevel.STREAM_CODEC.decode(buf));
            assertEquals(0, buf.readableBytes());
        }
    }

    @Test
    void levelStreamCodecRejectsOutOfRange() {
        for (int bad : new int[] {5, 99}) {
            ByteBuf buf = Unpooled.buffer();
            net.minecraft.network.VarInt.write(buf, bad);
            assertThrows(RuntimeException.class, () -> SettlementLevel.STREAM_CODEC.decode(buf));
        }
    }
}
