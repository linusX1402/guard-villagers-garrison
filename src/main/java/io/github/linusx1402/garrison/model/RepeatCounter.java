package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/** Diminishing-returns state: how much recent repetition has built up and when it was last updated. */
public record RepeatCounter(double count, long lastGameTime) {
    public static final RepeatCounter ZERO = new RepeatCounter(0, 0);

    public static final Codec<RepeatCounter> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.DOUBLE.fieldOf("count").forGetter(RepeatCounter::count),
            Codec.LONG.fieldOf("last_game_time").forGetter(RepeatCounter::lastGameTime)).apply(i, RepeatCounter::new));

    public RepeatCounter withCount(double count) {
        return new RepeatCounter(count, lastGameTime);
    }

    public RepeatCounter withLastGameTime(long lastGameTime) {
        return new RepeatCounter(count, lastGameTime);
    }
}
