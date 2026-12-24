package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonMod;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * S2C, to players holding an orders scroll: the fixed numbers of the guards within reach that they may order, by entity id,
 * so the scroll can name the guard it aims at. Guards without a number are left out. Sent on change only.
 */
public record GuardNumbersPayload(Map<Integer, Integer> numbers) implements CustomPacketPayload {
    public static final Type<GuardNumbersPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "guard_numbers"));
    public static final StreamCodec<ByteBuf, GuardNumbersPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.map(HashMap::new, ByteBufCodecs.VAR_INT, ByteBufCodecs.VAR_INT, NetLimits.LISTED_GUARDS), GuardNumbersPayload::numbers,
            GuardNumbersPayload::new);

    public GuardNumbersPayload {
        numbers = Map.copyOf(numbers);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
