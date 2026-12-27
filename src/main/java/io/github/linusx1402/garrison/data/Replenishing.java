package io.github.linusx1402.garrison.data;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.rules.ReplenishRules;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * Per settlement: when the next building guard is due, whether the village was seen long enough, and the building guards
 * seen there. Lenient: a bad entry or field is dropped or default, it never throws.
 */
public final class Replenishing extends SavedData {
    /**
     * {@code nextDue} is {@link ReplenishRules#NONE} when no timer runs. {@code marked}: a guard with the building tag was seen
     * here once, so this is no village from before the tag and its untagged guards are town guards.
     */
    public record Entry(UUID settlement, long nextDue, boolean seen, boolean marked, Set<UUID> tracked) {
        public Entry {
            tracked = Set.copyOf(tracked);
        }

        public static Entry fresh(UUID settlement) {
            return new Entry(settlement, ReplenishRules.NONE, false, false, Set.of());
        }

        static final Codec<Entry> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("settlement").forGetter(Entry::settlement),
                Codec.LONG.lenientOptionalFieldOf("next_due", ReplenishRules.NONE).forGetter(Entry::nextDue),
                Codec.BOOL.lenientOptionalFieldOf("seen", false).forGetter(Entry::seen),
                Codec.BOOL.lenientOptionalFieldOf("marked", false).forGetter(Entry::marked),
                skipBad(UUIDUtil.CODEC).lenientOptionalFieldOf("tracked", List.of()).forGetter(e -> List.copyOf(e.tracked())))
                .apply(i, (id, due, seen, marked, tracked) -> new Entry(id, due, seen, marked, new LinkedHashSet<>(tracked))));
    }

    public static final Codec<Replenishing> CODEC = RecordCodecBuilder.create(i -> i.group(
            skipBad(Entry.CODEC).lenientOptionalFieldOf("entries", List.of()).forGetter(r -> List.copyOf(r.entries.values())))
            .apply(i, Replenishing::new));

    public static final SavedDataType<Replenishing> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "replenishing"), Replenishing::new, CODEC);

    private final Map<UUID, Entry> entries = new LinkedHashMap<>();

    public Replenishing() {}

    private Replenishing(List<Entry> list) {
        list.forEach(e -> entries.put(e.settlement(), e));
    }

    public static Replenishing get(MinecraftServer server) {
        return server.getDataStorage().computeIfAbsent(TYPE);
    }

    /** The saved state of the settlement, or a fresh one that is not saved until {@link #put}. */
    public Entry entry(UUID settlement) {
        return entries.getOrDefault(settlement, Entry.fresh(settlement));
    }

    /** Saves the entry; marks the data dirty only when it differs from what is saved. */
    public void put(Entry entry) {
        Entry old = entries.get(entry.settlement());
        if (old == null ? entry.equals(Entry.fresh(entry.settlement())) : old.equals(entry)) return;
        entries.put(entry.settlement(), entry);
        setDirty();
    }

    /** Drops the entries of settlements that no longer exist. */
    public void retainOnly(Set<UUID> settlements) {
        if (entries.keySet().removeIf(id -> !settlements.contains(id))) setDirty();
    }

    public int size() {
        return entries.size();
    }

    /** A list that skips elements it cannot read instead of failing as a whole. */
    private static <E> Codec<List<E>> skipBad(Codec<E> element) {
        Codec<List<E>> strict = element.listOf();
        return new Codec<>() {
            @Override
            public <T> DataResult<Pair<List<E>, T>> decode(DynamicOps<T> ops, T input) {
                return ops.getList(input).map(stream -> {
                    List<E> out = new ArrayList<>();
                    stream.accept(t -> element.parse(ops, t).result().ifPresent(out::add));
                    return Pair.of(List.copyOf(out), ops.empty());
                });
            }

            @Override
            public <T> DataResult<T> encode(List<E> input, DynamicOps<T> ops, T prefix) {
                return strict.encode(input, ops, prefix);
            }
        };
    }
}
