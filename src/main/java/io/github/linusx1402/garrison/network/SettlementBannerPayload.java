package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** S2C: the receiver walked into a settlement. {@code owner} is empty for an unowned one. */
public record SettlementBannerPayload(String name, SettlementKind kind, String owner) implements CustomPacketPayload {
    public static final Type<SettlementBannerPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "settlement_banner"));
    public static final StreamCodec<ByteBuf, SettlementBannerPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(NetLimits.TEXT), SettlementBannerPayload::name,
            SettlementKind.STREAM_CODEC, SettlementBannerPayload::kind,
            ByteBufCodecs.stringUtf8(NetLimits.TEXT), SettlementBannerPayload::owner,
            SettlementBannerPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
