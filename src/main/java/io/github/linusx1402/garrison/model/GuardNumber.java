package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;

/** The saved fixed number of one guard (see {@code data.GuardNumbers}); its group and name come from the roster. */
public record GuardNumber(UUID guard, int number) {
    public static final Codec<GuardNumber> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("guard").forGetter(GuardNumber::guard),
            Codec.intRange(1, Integer.MAX_VALUE).fieldOf("number").forGetter(GuardNumber::number)).apply(i, GuardNumber::new));

    /** Skips entries it cannot read; those guards get a new number. */
    public static final Codec<List<GuardNumber>> LENIENT_LIST = RosterEntry.skipBad(CODEC);

    /** "Ulf #2"; the plain name for a guard without a number (0). Screens and scroll texts only, never the nametag. */
    public static String label(String name, int number) {
        return number > 0 ? name + " #" + number : name;
    }
}
