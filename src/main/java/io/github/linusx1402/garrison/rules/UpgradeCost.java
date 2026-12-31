package io.github.linusx1402.garrison.rules;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.Identifier;

/** What an upgrade costs: up to {@link #MAX_ENTRIES} entries, each an item or an item tag with a count. */
public record UpgradeCost(List<CostEntry> entries) {
    public static final int MAX_ENTRIES = 8;
    public static final int MAX_COUNT = 4096;

    public UpgradeCost {
        entries = List.copyOf(entries);
    }

    /** One line of a cost: {@code count} of the item {@code id}, or of any item in the item tag {@code id}. */
    public record CostEntry(Identifier id, boolean tag, int count) {
        private record Raw(Optional<Identifier> item, Optional<Identifier> tag, int count) {}

        private static final Codec<Raw> RAW = RecordCodecBuilder.create(i -> i.group(
                Identifier.CODEC.optionalFieldOf("item").forGetter(Raw::item),
                Identifier.CODEC.optionalFieldOf("tag").forGetter(Raw::tag),
                Codec.intRange(1, MAX_COUNT).fieldOf("count").forGetter(Raw::count)).apply(i, Raw::new));

        /** {@code {"item": "ns:id"|"tag": "ns:id", "count": n}}, exactly one of item and tag, count 1..4096. */
        public static final Codec<CostEntry> CODEC = RAW.flatXmap(
                raw -> raw.item().isPresent() == raw.tag().isPresent()
                        ? DataResult.error(() -> "a cost entry needs exactly one of item and tag")
                        : DataResult.success(raw.item().isPresent()
                                ? new CostEntry(raw.item().get(), false, raw.count())
                                : new CostEntry(raw.tag().get(), true, raw.count())),
                e -> DataResult.success(e.tag()
                        ? new Raw(Optional.empty(), Optional.of(e.id()), e.count())
                        : new Raw(Optional.of(e.id()), Optional.empty(), e.count())));
    }

    private static DataResult<List<CostEntry>> distinct(List<CostEntry> list) {
        var seen = new HashSet<String>();
        for (CostEntry e : list) {
            if (!seen.add(e.tag() + e.id().toString())) return DataResult.error(() -> "duplicate cost entry " + e.id());
        }
        return DataResult.success(list);
    }

    /** {@code {"items": [entry, ...]}}, one to eight distinct entries. */
    public static final Codec<UpgradeCost> CODEC = RecordCodecBuilder.create(i -> i.group(
            CostEntry.CODEC.listOf(1, MAX_ENTRIES).flatXmap(UpgradeCost::distinct, UpgradeCost::distinct)
                    .fieldOf("items").forGetter(UpgradeCost::entries)).apply(i, UpgradeCost::new));
}
