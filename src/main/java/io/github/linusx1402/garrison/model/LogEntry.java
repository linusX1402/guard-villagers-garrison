package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * One line of a player's recent activity in a settlement.
 *
 * @param count how many events were merged into this line
 * @param amount sum of the real reputation changes (negative for penalties)
 */
public record LogEntry(LogKind kind, int count, double amount, long lastGameTime) {
    /** Events of the same kind closer together than this (ticks) merge into one line. */
    public static final long MERGE_WINDOW = 6000;

    public static final Codec<LogEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
            LogKind.CODEC.fieldOf("kind").forGetter(LogEntry::kind),
            Codec.INT.fieldOf("count").forGetter(LogEntry::count),
            Codec.DOUBLE.fieldOf("amount").forGetter(LogEntry::amount),
            Codec.LONG.fieldOf("time").forGetter(LogEntry::lastGameTime)).apply(i, LogEntry::new));

    public static final StreamCodec<ByteBuf, LogEntry> STREAM_CODEC = StreamCodec.composite(
            LogKind.STREAM_CODEC, LogEntry::kind,
            ByteBufCodecs.VAR_INT, LogEntry::count,
            ByteBufCodecs.DOUBLE, LogEntry::amount,
            ByteBufCodecs.VAR_LONG, LogEntry::lastGameTime,
            LogEntry::new);

    /** Newest-first list with the event added: merged into the newest line when it is the same kind and recent, else prepended. */
    public static List<LogEntry> record(List<LogEntry> log, LogKind kind, double amount, long gameTime) {
        List<LogEntry> out = new ArrayList<>(log);
        if (!out.isEmpty() && out.getFirst().kind() == kind && gameTime - out.getFirst().lastGameTime() < MERGE_WINDOW) {
            LogEntry top = out.getFirst();
            out.set(0, new LogEntry(kind, (int) Math.min(Integer.MAX_VALUE, top.count() + 1L), top.amount() + amount, gameTime));
        } else {
            out.addFirst(new LogEntry(kind, 1, amount, gameTime));
        }
        while (out.size() > Limits.ACTIVITY_LOG) out.removeLast();
        return out;
    }
}
