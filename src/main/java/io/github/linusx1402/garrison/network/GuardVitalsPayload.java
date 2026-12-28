package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonMod;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * S2C, only to a player whose guard screen is open on that guard (the server made the menu): the guard's live
 * absorption, heart style and visible effects. Sent on open and on change. {@code ticksLeft} is -1 for an infinite effect.
 * The client counts the time down itself, see {@code LiveVitals}.
 */
public record GuardVitalsPayload(int guardId, float absorption, int heartStyle, List<EffectView> effects) implements CustomPacketPayload {
    public static final Type<GuardVitalsPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "guard_vitals"));

    public record EffectView(Identifier effect, int amplifier, int ticksLeft) {
        public static final StreamCodec<ByteBuf, EffectView> STREAM_CODEC = StreamCodec.composite(
                Identifier.STREAM_CODEC, EffectView::effect,
                ByteBufCodecs.VAR_INT, EffectView::amplifier,
                ByteBufCodecs.VAR_INT, EffectView::ticksLeft,
                EffectView::new);

        /** The same effect after {@code ticks} ticks; an infinite one stays infinite, others stop at 0. */
        public EffectView reducedBy(int ticks) {
            return ticksLeft < 0 ? this : new EffectView(effect, amplifier, Math.max(0, ticksLeft - ticks));
        }
    }

    public static final StreamCodec<ByteBuf, GuardVitalsPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, GuardVitalsPayload::guardId,
            ByteBufCodecs.FLOAT, GuardVitalsPayload::absorption,
            ByteBufCodecs.VAR_INT, GuardVitalsPayload::heartStyle,
            EffectView.STREAM_CODEC.apply(ByteBufCodecs.list(NetLimits.SHOWN_EFFECTS)), GuardVitalsPayload::effects,
            GuardVitalsPayload::new);

    public GuardVitalsPayload {
        effects = List.copyOf(effects);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
