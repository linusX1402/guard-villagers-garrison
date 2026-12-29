package io.github.linusx1402.garrison.naming;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import io.netty.buffer.ByteBuf;
import java.util.Locale;
import java.util.Optional;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * The grammatical gender of a guard: he, she or they. It is saved with the guard ({@code ModAttachments.GUARD_GENDER}) and sent
 * to the client. {@link #NEUTRAL} is a real choice ("They"); only a missing stored value is derived from the name.
 */
public enum GuardGender {
    MALE("male"),
    FEMALE("female"),
    NEUTRAL("");

    /** Saved as "male", "female" or "neutral"; anything else fails to parse and counts as not saved. */
    public static final Codec<GuardGender> CODEC = Codec.STRING.comapFlatMap(s -> switch (s.toLowerCase(Locale.ROOT)) {
        case "male" -> DataResult.success(MALE);
        case "female" -> DataResult.success(FEMALE);
        case "neutral" -> DataResult.success(NEUTRAL);
        default -> DataResult.<GuardGender>error(() -> "Unknown guard gender: " + s);
    }, g -> g.name().toLowerCase(Locale.ROOT));

    public static final StreamCodec<ByteBuf, GuardGender> STREAM_CODEC = ByteBufCodecs.enumCodec(GuardGender.class, GuardGender::ordinal);

    private final String suffix;

    GuardGender(String suffix) {
        this.suffix = suffix;
    }

    /** "male", "female" or "" (the neutral text). */
    public String suffix() {
        return suffix;
    }

    /** The saved choice when there is one, else the gender of the name's first word (the migration for guards saved before genders were stored). */
    public static GuardGender resolve(Optional<GuardGender> stored, String displayName) {
        return stored.orElseGet(() -> GuardNames.genderOf(displayName));
    }
}
