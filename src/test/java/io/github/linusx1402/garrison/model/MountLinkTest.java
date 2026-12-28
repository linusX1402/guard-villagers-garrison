package io.github.linusx1402.garrison.model;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import org.junit.jupiter.api.Test;

class MountLinkTest {
    private static final UUID HORSE = UUID.fromString("00000000-0000-0000-0000-00000000000a");

    private static <T> void roundTrip(Codec<T> codec, T value) {
        var json = codec.encodeStart(JsonOps.INSTANCE, value).getOrThrow();
        assertEquals(value, codec.parse(JsonOps.INSTANCE, json).getOrThrow());
        var nbt = codec.encodeStart(NbtOps.INSTANCE, value).getOrThrow();
        assertEquals(value, codec.parse(NbtOps.INSTANCE, nbt).getOrThrow());
    }

    @Test
    void roundTrips() {
        roundTrip(MountLink.CODEC, MountLink.EMPTY);
        roundTrip(MountLink.CODEC, new MountLink(Optional.of(HORSE), true, 12345L));
        roundTrip(MountLink.CODEC, MountLink.EMPTY.withHorse(Optional.of(HORSE)).withWants(true).withUnseatedAt(7L));
    }

    @Test
    void emptyTagGivesEmpty() {
        assertEquals(MountLink.EMPTY, MountLink.CODEC.parse(NbtOps.INSTANCE, new CompoundTag()).getOrThrow());
        assertEquals(MountLink.EMPTY, MountLink.CODEC.parse(JsonOps.INSTANCE, new JsonObject()).getOrThrow());
    }

    @Test
    void partialTagKeepsDefaults() {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("wants_mount", true);
        MountLink link = MountLink.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow();
        assertTrue(link.wantsMount());
        assertEquals(Optional.empty(), link.horse());
        assertEquals(0L, link.unseatedAt());
    }

    @Test
    void unknownKeysAreIgnored() {
        CompoundTag tag = new CompoundTag();
        tag.putLong("unseated_at", 99L);
        tag.putString("from_the_future", "x");
        MountLink link = MountLink.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow();
        assertEquals(new MountLink(Optional.empty(), false, 99L), link);
    }

    @Test
    void old_save_without_gunner_loads_false() {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("wants_mount", true);
        tag.putLong("unseated_at", 3L);
        assertFalse(MountLink.CODEC.parse(NbtOps.INSTANCE, tag).getOrThrow().gunner());
    }

    @Test
    void gunner_round_trips() {
        MountLink link = new MountLink(Optional.of(HORSE), true, 5L).withGunner(true);
        assertTrue(link.gunner());
        roundTrip(MountLink.CODEC, link);
        assertTrue(link.withHorse(Optional.empty()).withWants(false).withUnseatedAt(1L).gunner(), "withers keep the seat");
        assertFalse(link.withGunner(false).gunner());
    }

    @Test
    void withersChangeOneField() {
        MountLink base = new MountLink(Optional.of(HORSE), true, 5L);
        assertEquals(new MountLink(Optional.empty(), true, 5L), base.withHorse(Optional.empty()));
        assertEquals(new MountLink(Optional.of(HORSE), false, 5L), base.withWants(false));
        assertEquals(new MountLink(Optional.of(HORSE), true, 0L), base.withUnseatedAt(0L));
    }
}
