package io.github.linusx1402.garrison.data;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.LogEntry;
import io.github.linusx1402.garrison.model.LogKind;
import io.github.linusx1402.garrison.model.PlayerStanding;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.model.Territory;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/** Settlements, territories and player standings. One per world: the server's storage is the overworld's. */
public final class GarrisonData extends SavedData {
    private record StandingEntry(UUID player, PlayerStanding standing) {
        static final Codec<StandingEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("player").forGetter(StandingEntry::player),
                PlayerStanding.CODEC.fieldOf("standing").forGetter(StandingEntry::standing)).apply(i, StandingEntry::new));
    }

    private record LogKey(UUID player, UUID settlement) {}

    private record ActivityEntry(UUID player, UUID settlement, List<LogEntry> entries) {
        static final Codec<ActivityEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("player").forGetter(ActivityEntry::player),
                UUIDUtil.CODEC.fieldOf("settlement").forGetter(ActivityEntry::settlement),
                LogEntry.CODEC.listOf().fieldOf("entries").forGetter(ActivityEntry::entries)).apply(i, ActivityEntry::new));
    }

    public static final Codec<GarrisonData> CODEC = RecordCodecBuilder.create(i -> i.group(
            Settlement.CODEC.listOf().optionalFieldOf("settlements", List.of()).forGetter(d -> List.copyOf(d.settlements.values())),
            Territory.CODEC.listOf().optionalFieldOf("territories", List.of()).forGetter(d -> List.copyOf(d.territories.values())),
            StandingEntry.CODEC.listOf().optionalFieldOf("standings", List.of()).forGetter(d -> {
                List<StandingEntry> out = new ArrayList<>();
                d.standings.forEach((id, s) -> out.add(new StandingEntry(id, s)));
                return out;
            }),
            ActivityEntry.CODEC.listOf().lenientOptionalFieldOf("activity_log", List.of()).forGetter(d -> {
                List<ActivityEntry> out = new ArrayList<>();
                d.activity.forEach((k, v) -> out.add(new ActivityEntry(k.player(), k.settlement(), v)));
                return out;
            })).apply(i, GarrisonData::new));

    public static final SavedDataType<GarrisonData> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "garrison"), GarrisonData::new, CODEC);

    private final Map<UUID, Settlement> settlements = new LinkedHashMap<>();
    private final Map<UUID, Territory> territories = new LinkedHashMap<>();
    private final Map<UUID, PlayerStanding> standings = new LinkedHashMap<>();
    private final Map<LogKey, List<LogEntry>> activity = new LinkedHashMap<>();

    public GarrisonData() {}

    private GarrisonData(List<Settlement> settlements, List<Territory> territories, List<StandingEntry> standings,
                         List<ActivityEntry> activityLog) {
        settlements.forEach(s -> this.settlements.put(s.id(), s));
        territories.forEach(t -> this.territories.put(t.id(), t));
        standings.forEach(e -> this.standings.put(e.player(), e.standing()));
        activityLog.forEach(e -> {
            if (!e.entries().isEmpty()) this.activity.put(new LogKey(e.player(), e.settlement()), List.copyOf(e.entries()));
        });
    }

    public static GarrisonData get(MinecraftServer server) {
        return server.getDataStorage().computeIfAbsent(TYPE);
    }

    public Optional<Settlement> settlementAt(ResourceKey<Level> dimension, BlockPos pos) {
        return settlementAt(dimension, pos, GarrisonConfig.SETTLEMENT_RADIUS.get());
    }

    /** The nearest settlement centre within {@code radius} horizontal blocks, boundary included. */
    public Optional<Settlement> settlementAt(ResourceKey<Level> dimension, BlockPos pos, int radius) {
        Settlement best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Settlement s : settlements.values()) {
            if (!s.dimension().equals(dimension)) continue;
            double d = s.horizontalDistance(pos);
            if (d <= radius && d < bestDistance) {
                best = s;
                bestDistance = d;
            }
        }
        return Optional.ofNullable(best);
    }

    public Settlement registerSettlement(SettlementKind kind, ResourceKey<Level> dimension, BlockPos center) {
        return registerSettlement(kind, dimension, center, GarrisonConfig.SETTLEMENT_RADIUS.get());
    }

    /** Returns the settlement already covering the point; otherwise creates one that keeps its ID and centre. */
    public Settlement registerSettlement(SettlementKind kind, ResourceKey<Level> dimension, BlockPos center, int radius) {
        Optional<Settlement> existing = settlementAt(dimension, center, radius);
        if (existing.isPresent()) return existing.get();
        Settlement created = new Settlement(UUID.randomUUID(), kind, dimension, center.immutable());
        settlements.put(created.id(), created);
        setDirty();
        return created;
    }

    public Optional<Settlement> settlement(UUID id) {
        return Optional.ofNullable(settlements.get(id));
    }

    public Collection<Settlement> settlements() {
        return List.copyOf(settlements.values());
    }

    public Collection<Territory> territoriesOf(UUID settlementId) {
        return territories.values().stream().filter(t -> t.settlementId().equals(settlementId)).toList();
    }

    public Optional<Territory> territory(UUID id) {
        return Optional.ofNullable(territories.get(id));
    }

    public void putTerritory(Territory territory) {
        territories.put(territory.id(), territory);
        setDirty();
    }

    public void removeTerritory(UUID id) {
        if (territories.remove(id) != null) setDirty();
    }

    /** Players already known to the mod under this name (case-insensitive); never asks Mojang. */
    public List<UUID> knownPlayersByName(String name) {
        List<UUID> found = new ArrayList<>();
        if (name.isEmpty()) return found;
        for (Map.Entry<UUID, PlayerStanding> e : standings.entrySet()) {
            if (e.getValue().lastKnownName().equalsIgnoreCase(name)) found.add(e.getKey());
        }
        return found;
    }

    /** Login: this account now owns the name; any other standing that still carries it forgets it. */
    public void recordName(UUID player, String name) {
        if (name.isEmpty()) return;
        for (UUID other : knownPlayersByName(name)) {
            if (!other.equals(player)) updateStanding(other, s -> s.withLastKnownName(""));
        }
        if (!standing(player).lastKnownName().equals(name)) updateStanding(player, s -> s.withLastKnownName(name));
    }

    public PlayerStanding standing(UUID player) {
        return standings.getOrDefault(player, PlayerStanding.EMPTY);
    }

    /** The commander rank is permanent: it stays set whatever the function returns. */
    public void updateStanding(UUID player, UnaryOperator<PlayerStanding> update) {
        PlayerStanding before = standing(player);
        PlayerStanding after = update.apply(before);
        if (before.commander() && !after.commander()) after = after.withCommander(true);
        standings.put(player, after);
        setDirty();
    }

    /** Adds one event to the player's recent activity in the settlement; same-kind events close in time merge. */
    public void recordActivity(UUID player, UUID settlement, LogKind kind, double amount, long gameTime) {
        activity.compute(new LogKey(player, settlement),
                (k, log) -> List.copyOf(LogEntry.record(log == null ? List.of() : log, kind, amount, gameTime)));
        setDirty();
    }

    /** The player's own recent activity in the settlement, newest first. */
    public List<LogEntry> recentActivity(UUID player, UUID settlement) {
        return activity.getOrDefault(new LogKey(player, settlement), List.of());
    }
}
