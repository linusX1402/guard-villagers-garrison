package io.github.linusx1402.garrison.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.linusx1402.garrison.naming.GuardGender;
import io.github.linusx1402.garrison.rules.MountKind;
import io.netty.buffer.Unpooled;
import java.util.Optional;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class RideInfoCodecTest {
    @BeforeAll
    static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        BuiltInRegistries.ITEM.listElements().forEach(h -> h.bindComponents(net.minecraft.core.component.DataComponentMap.EMPTY));
    }

    private static RegistryFriendlyByteBuf buf() {
        return new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
    }

    private static RideInfo roundTrip(RideInfo ride) {
        RegistryFriendlyByteBuf buf = buf();
        RideInfo.STREAM_CODEC.encode(buf, ride);
        RideInfo out = RideInfo.STREAM_CODEC.decode(buf);
        assertEquals(0, buf.readableBytes(), "all bytes consumed");
        return out;
    }

    private static RidePartner partner(String name) {
        return new RidePartner(9, name, GuardGender.FEMALE, new GuardVitals(12f, 20f, 2f, GuardVitals.POISON), GuardEquipment.EMPTY);
    }

    @Test
    void roundTripWithPartner() {
        MountLook look = new MountLook(MountKind.CAMEL, 0, new ItemStack(Items.IRON_HORSE_ARMOR), true);
        RideInfo ride = new RideInfo(7, look, true, Optional.of(partner("Astrid")));
        RideInfo back = roundTrip(ride);
        assertEquals(ride, back);
        assertEquals("Astrid", back.partner().orElseThrow().name());
        assertEquals(GuardGender.FEMALE, back.partner().orElseThrow().gender());
    }

    @Test
    void roundTripWithoutPartner() {
        RideInfo ride = new RideInfo(3, new MountLook(MountKind.HORSE, 0x0203, ItemStack.EMPTY, false), false, Optional.empty());
        assertEquals(ride, roundTrip(ride));
        assertEquals(0x0203, roundTrip(ride).mount().variant());
    }

    @Test
    void longNameIsCutToTheTextLimit() {
        RidePartner p = partner("n".repeat(NetLimits.TEXT + 50));
        assertEquals(NetLimits.TEXT, p.name().length());
        assertEquals(p, roundTrip(new RideInfo(1, new MountLook(MountKind.CAMEL, 0, ItemStack.EMPTY, true), true, Optional.of(p))).partner().orElseThrow());
    }

    @Test
    void overlongNameOnTheWireIsRejected() {
        RegistryFriendlyByteBuf buf = buf();
        net.minecraft.network.codec.ByteBufCodecs.VAR_INT.encode(buf, 1);
        net.minecraft.network.codec.ByteBufCodecs.VAR_INT.encode(buf, 0);
        net.minecraft.network.codec.ByteBufCodecs.VAR_INT.encode(buf, 0);
        net.minecraft.network.codec.ByteBufCodecs.VAR_INT.encode(buf, 0);
        net.minecraft.network.codec.ByteBufCodecs.stringUtf8(NetLimits.TEXT + 100).encode(buf, "x".repeat(NetLimits.TEXT + 50));
        assertThrows(RuntimeException.class, () -> RidePartner.STREAM_CODEC.decode(buf));
    }

    @Test
    void personalRowCarriesRideLookAndVitalsOnlyWhenLoaded() {
        var look = new MountLook(MountKind.CAMEL, 0, ItemStack.EMPTY, true);
        var ride = Optional.of(new RideInfo(2, look, false, Optional.of(partner("Ulf"))));
        var pos = net.minecraft.core.GlobalPos.of(net.minecraft.world.level.Level.OVERWORLD, net.minecraft.core.BlockPos.ZERO);
        var vit = Optional.of(new GuardVitals(5f, 20f, 0f, 0));
        PersonalRow loaded = new PersonalRow(java.util.UUID.randomUUID(), 5, "A", io.github.linusx1402.garrison.model.GuardKind.PERSONAL,
                io.github.linusx1402.garrison.model.GuardRole.HOME, "", pos, true, 3, false, FollowState.NONE, false, true, true, "", false,
                GuardAssignment.NONE, true, Optional.empty(), "", false, GuardGender.MALE, Optional.empty(), ride, Optional.of(GuardEquipment.EMPTY), vit);
        RegistryFriendlyByteBuf buf = buf();
        PersonalRow.STREAM_CODEC.encode(buf, loaded);
        assertEquals(loaded, PersonalRow.STREAM_CODEC.decode(buf));
        PersonalRow unloaded = new PersonalRow(loaded.guard(), 5, "A", loaded.kind(), loaded.role(), "", pos, false, -1, false, FollowState.NONE,
                false, false, false, "", false, GuardAssignment.NONE, true, Optional.empty(), "", false, GuardGender.MALE, Optional.empty(), ride,
                Optional.of(GuardEquipment.EMPTY), vit);
        assertEquals(Optional.empty(), unloaded.ride());
        assertEquals(Optional.empty(), unloaded.vitals());
    }

    @Test
    void badMountKindIsRejected() {
        RegistryFriendlyByteBuf buf = buf();
        net.minecraft.network.codec.ByteBufCodecs.VAR_INT.encode(buf, 1);
        buf.writeVarInt(99);
        assertThrows(RuntimeException.class, () -> RideInfo.STREAM_CODEC.decode(buf));
    }
}
