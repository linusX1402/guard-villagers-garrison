package io.github.linusx1402.garrison.data;

import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.land.LandGeometry;
import io.github.linusx1402.garrison.land.SettlementLand;
import io.github.linusx1402.garrison.land.SettlementLevel;
import io.github.linusx1402.garrison.settlement.Zone;
import io.github.linusx1402.garrison.model.BlockedSpot;
import io.github.linusx1402.garrison.model.Camp;
import io.github.linusx1402.garrison.model.DissolveOutcome;
import io.github.linusx1402.garrison.model.PendingUnassign;
import io.github.linusx1402.garrison.model.GuardNumber;
import io.github.linusx1402.garrison.model.LogEntry;
import io.github.linusx1402.garrison.model.LogKind;
import io.github.linusx1402.garrison.model.PlayerStanding;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.rules.PlaceHolding;
import io.github.linusx1402.garrison.model.Names;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementAccess;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.model.SettlementName;
import io.github.linusx1402.garrison.naming.NameStyle;
import io.github.linusx1402.garrison.naming.NameStyles;
import io.github.linusx1402.garrison.settlement.SettlementNames;
import io.github.linusx1402.garrison.model.Tombstone;
import io.github.linusx1402.garrison.model.Territory;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/** Settlements, territories and player standings. One per world: the server's storage is the overworld's. */
public final class GarrisonData extends SavedData {
    private static final Logger LOGGER = LogUtils.getLogger();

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

    private record NameEntry(UUID settlement, SettlementName name) {
        static final Codec<NameEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("settlement").forGetter(NameEntry::settlement),
                SettlementName.CODEC.fieldOf("name").forGetter(NameEntry::name)).apply(i, NameEntry::new));
    }

    /** Ownership and lists of one settlement. Read leniently: an entry that cannot be read is logged and skipped. */
    private record AccessEntry(UUID settlement, SettlementAccess access) {
        static final Codec<AccessEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
                UUIDUtil.CODEC.fieldOf("settlement").forGetter(AccessEntry::settlement),
                SettlementAccess.CODEC.fieldOf("access").forGetter(AccessEntry::access)).apply(i, AccessEntry::new));

        static final Codec<List<AccessEntry>> LENIENT_LIST = new Codec<>() {
            @Override
            public <T> DataResult<Pair<List<AccessEntry>, T>> decode(DynamicOps<T> ops, T input) {
                return ops.getList(input).map(stream -> {
                    List<AccessEntry> out = new ArrayList<>();
                    stream.accept(t -> CODEC.parse(ops, t).resultOrPartial(
                            err -> LOGGER.warn("Dropping an unreadable settlement_access entry: {}", err)).ifPresent(out::add));
                    return Pair.of(List.copyOf(out), ops.empty());
                });
            }

            @Override
            public <T> DataResult<T> encode(List<AccessEntry> input, DynamicOps<T> ops, T prefix) {
                return CODEC.listOf().encode(input, ops, prefix);
            }
        };
    }

    /** The name this mod last gave to a waystone, by waystone id. Read leniently like the other lists. */
    private record WaystoneNameEntry(String id, String name) {
        static final Codec<WaystoneNameEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("id").forGetter(WaystoneNameEntry::id),
                Codec.STRING.fieldOf("name").forGetter(WaystoneNameEntry::name)).apply(i, WaystoneNameEntry::new));
        static final Codec<List<WaystoneNameEntry>> LENIENT_LIST = RosterEntry.skipBad(CODEC);
    }

    /** A board that joined a settlement it stands outside of (spec Phase 2.3). */
    private record BindingEntry(GlobalPos board, UUID settlement) {
        static final Codec<BindingEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
                GlobalPos.CODEC.fieldOf("board").forGetter(BindingEntry::board),
                UUIDUtil.CODEC.fieldOf("settlement").forGetter(BindingEntry::settlement)).apply(i, BindingEntry::new));
    }

    /** A village that was dissolved: automatic detection does not register it again (spec Phase 2.6). */
    private record DissolvedEntry(GlobalPos centre) {
        static final Codec<DissolvedEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
                GlobalPos.CODEC.fieldOf("centre").forGetter(DissolvedEntry::centre)).apply(i, DissolvedEntry::new));
    }

    /** Dissolved-village marks kept; the oldest go first. */
    /** Saved land of one settlement; read leniently like the access list. */
    private static final Codec<List<SettlementLand>> LENIENT_LANDS = new Codec<>() {
        @Override
        public <T> DataResult<Pair<List<SettlementLand>, T>> decode(DynamicOps<T> ops, T input) {
            return ops.getList(input).map(stream -> {
                List<SettlementLand> out = new ArrayList<>();
                stream.accept(t -> SettlementLand.CODEC.parse(ops, t).resultOrPartial(
                        err -> LOGGER.warn("Dropping an unreadable lands entry: {}", err)).ifPresent(out::add));
                return Pair.of(List.copyOf(out), ops.empty());
            });
        }

        @Override
        public <T> DataResult<T> encode(List<SettlementLand> input, DynamicOps<T> ops, T prefix) {
            return SettlementLand.CODEC.listOf().encode(input, ops, prefix);
        }
    };

    public static final int MAX_DISSOLVED = 256;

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
            }),
            Tombstone.CODEC.listOf().lenientOptionalFieldOf("tombstones", List.of()).forGetter(d -> List.copyOf(d.tombstones.values())),
            NameEntry.CODEC.listOf().lenientOptionalFieldOf("settlement_names", List.of()).forGetter(d -> {
                List<NameEntry> out = new ArrayList<>();
                d.names.forEach((id, n) -> out.add(new NameEntry(id, n)));
                return out;
            }),
            BindingEntry.CODEC.listOf().lenientOptionalFieldOf("board_bindings", List.of()).forGetter(d -> {
                List<BindingEntry> out = new ArrayList<>();
                d.bindings.forEach((pos, id) -> out.add(new BindingEntry(pos, id)));
                return out;
            }),
            DissolvedEntry.CODEC.listOf().lenientOptionalFieldOf("dissolved_villages", List.of()).forGetter(d -> List.copyOf(d.dissolved)),
            RosterEntry.LENIENT_LIST.lenientOptionalFieldOf("roster", List.of()).forGetter(d -> List.copyOf(d.roster.all())),
            DissolveOutcome.LENIENT_LIST.lenientOptionalFieldOf("dissolve_outcomes", List.of()).forGetter(d -> List.copyOf(d.dissolveOutcomes.values())),
            Camp.LENIENT_MAP.lenientOptionalFieldOf("camps", Map.of()).forGetter(d -> new LinkedHashMap<>(d.camps)),
            GuardNumber.LENIENT_LIST.lenientOptionalFieldOf("guard_numbers", List.of()).forGetter(d -> d.roster.numbers()),
            PendingUnassign.LENIENT_LIST.lenientOptionalFieldOf("pending_unassigns", List.of()).forGetter(d -> List.copyOf(d.pendingUnassigns.values())),
            AccessEntry.LENIENT_LIST.lenientOptionalFieldOf("settlement_access", List.of()).forGetter(d -> {
                List<AccessEntry> out = new ArrayList<>();
                d.access.forEach((id, a) -> out.add(new AccessEntry(id, a)));
                return out;
            }),
            LENIENT_LANDS.lenientOptionalFieldOf("lands", List.of()).forGetter(d -> List.copyOf(d.lands.values())),
            WaystoneNameEntry.LENIENT_LIST.lenientOptionalFieldOf("waystone_names", List.of()).forGetter(d -> {
                List<WaystoneNameEntry> out = new ArrayList<>();
                d.waystoneNames.forEach((id, n) -> out.add(new WaystoneNameEntry(id, n)));
                return out;
            }))
            .apply(i, GarrisonData::new));

    public static final SavedDataType<GarrisonData> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "garrison"), GarrisonData::new, CODEC);

    private final Map<UUID, Settlement> settlements = new LinkedHashMap<>();
    /** Region grid over {@link #settlements} for {@code settlementAt}. Derived, rebuilt on load, not saved. */
    private final SettlementIndex index = new SettlementIndex();
    /** Claimed chunks and level per settlement, in registration order. A settlement of an old save has none yet. */
    private final Map<UUID, SettlementLand> lands = new LinkedHashMap<>();
    /** Chunk to owner lookup over {@link #lands}. Derived, rebuilt on load, not saved. */
    private final LandIndex landIndex = new LandIndex();
    private final Map<UUID, Territory> territories = new LinkedHashMap<>();
    private final Map<UUID, PlayerStanding> standings = new LinkedHashMap<>();
    private final Map<LogKey, List<LogEntry>> activity = new LinkedHashMap<>();
    /** Deleted territories by id, pruned after {@code tombstoneDays}. */
    private final Map<UUID, Tombstone> tombstones = new LinkedHashMap<>();
    /** Names per settlement id; every registered settlement has one (DECISIONS.md, Settlements). */
    private final Map<UUID, SettlementName> names = new LinkedHashMap<>();
    /** Waystone id to the name this mod last gave it; world-wide, so a name a player typed back is told apart. */
    private final Map<String, String> waystoneNames = new LinkedHashMap<>();
    /** Set by {@link #get}; only used to read the biome of a new settlement. Not saved. */
    private @Nullable MinecraftServer server;
    /** Boards that joined a settlement from outside its radius, by board position (DECISIONS.md, Settlements). */
    private final Map<GlobalPos, UUID> bindings = new LinkedHashMap<>();
    /** Centres of dissolved villages, oldest first (DECISIONS.md, Settlements). */
    private final List<DissolvedEntry> dissolved = new ArrayList<>();
    /**
     * Blocked posts and patrol points per territory. Runtime only, not saved: a guard that fails again marks the spot
     * again, and a restart is a fresh check (DECISIONS.md, Guard behaviour).
     */
    private final Map<UUID, List<BlockedSpot>> blocked = new LinkedHashMap<>();
    /** Members per settlement and personal guards per player, also while unloaded (spec Phase 3, saved roster). */
    private final Roster roster;
    /** Dissolve outcomes of members that were not loaded, by guard; applied when they load, pruned after {@code tombstoneDays}. */
    private final Map<UUID, DissolveOutcome> dissolveOutcomes = new LinkedHashMap<>();
    /** Unassigns of members that were not loaded, by guard; applied when they load, pruned after {@code tombstoneDays}. */
    private final Map<UUID, PendingUnassign> pendingUnassigns = new LinkedHashMap<>();
    /** Owner and lists per settlement; a settlement without an entry is unowned. Never holds {@link SettlementAccess#NONE}. */
    private final Map<UUID, SettlementAccess> access = new LinkedHashMap<>();
    /** One camp per player, by owner (spec Phase 4). */
    private final Map<UUID, Camp> camps = new LinkedHashMap<>();
    /**
     * The territory-shaped views of the camps for the guard AI, by owner. Runtime only, rebuilt on demand: one object per
     * camp version, so the duty goal sees an unchanged camp as the same zone.
     */
    private final Map<UUID, Territory> campViews = new HashMap<>();

    public GarrisonData() {
        roster = new Roster();
    }

    private GarrisonData(List<Settlement> settlements, List<Territory> territories, List<StandingEntry> standings,
                         List<ActivityEntry> activityLog, List<Tombstone> tombstones, List<NameEntry> names,
                         List<BindingEntry> bindings, List<DissolvedEntry> dissolved, List<RosterEntry> roster,
                         List<DissolveOutcome> dissolveOutcomes, Map<UUID, Camp> camps, List<GuardNumber> guardNumbers,
                         List<PendingUnassign> pendingUnassigns, List<AccessEntry> accessEntries,
                         List<SettlementLand> landList, List<WaystoneNameEntry> waystoneNameEntries) {
        pendingUnassigns.forEach(p -> this.pendingUnassigns.put(p.guard(), p));
        this.camps.putAll(camps);
        dissolveOutcomes.forEach(o -> this.dissolveOutcomes.put(o.guard(), o));
        dissolved.stream().limit(MAX_DISSOLVED).forEach(this.dissolved::add);
        settlements.forEach(s -> {
            this.settlements.put(s.id(), s);
            this.index.add(s);
        });
        boolean landTrimmed = false;
        for (SettlementLand land : landList) {
            Settlement owner = this.settlements.get(land.settlementId());
            if (owner == null) {
                LOGGER.warn("Dropping land of unknown settlement {}", land.settlementId());
            } else if (this.lands.containsKey(land.settlementId())) {
                LOGGER.warn("Dropping a second land entry of settlement {}", land.settlementId());
            } else {
                java.util.Set<ChunkPos> dropped = landIndex.put(owner.dimension(), land);
                if (dropped.isEmpty()) {
                    this.lands.put(land.settlementId(), land);
                } else {
                    java.util.Set<ChunkPos> kept = new java.util.HashSet<>(land.chunks());
                    kept.removeAll(dropped);
                    this.lands.put(land.settlementId(), land.withChunks(kept));
                    landTrimmed = true;
                }
            }
        }
        territories.forEach(t -> this.territories.put(t.id(), t));
        standings.forEach(e -> this.standings.put(e.player(), e.standing()));
        tombstones.forEach(t -> this.tombstones.put(t.territoryId(), t));
        activityLog.forEach(e -> {
            if (!e.entries().isEmpty()) this.activity.put(new LogKey(e.player(), e.settlement()), List.copyOf(e.entries()));
        });
        names.forEach(e -> {
            if (this.settlements.containsKey(e.settlement()) && !e.name().generated().isEmpty()) this.names.put(e.settlement(), e.name());
        });
        waystoneNameEntries.forEach(e -> {
            if (!e.id().isEmpty() && !e.name().isEmpty()) this.waystoneNames.put(e.id(), e.name());
        });
        accessEntries.forEach(e -> {
            if (!this.settlements.containsKey(e.settlement())) {
                LOGGER.warn("Dropping settlement_access of unknown settlement {}", e.settlement());
            } else if (!e.access().equals(SettlementAccess.NONE)) {
                this.access.put(e.settlement(), e.access());
            }
        });
        bindings.forEach(e -> {
            if (this.settlements.containsKey(e.settlement())) this.bindings.put(e.board(), e.settlement());
        });
        // Older saves have no names: name them now, in saved order, and save so each name stays the same from now on.
        boolean named = false;
        for (Settlement s : this.settlements.values()) {
            if (!this.names.containsKey(s.id())) {
                assignGeneratedName(s.id(), NameStyle.CENTRAL);
                named = true;
            }
        }
        this.roster = new Roster(roster, guardNumbers);
        // Entries of a settlement that no longer exists (a dissolve normally leaves none): unowned members are strays and
        // leave the roster; owned members stay as they are, and DutyState.repair applies the dissolve fallback rule
        // (personal while the owner has a free slot, else stray) when the guard loads. The personal cap is config,
        // which a saved-data load cannot read safely (DECISIONS.md, M3c-S3).
        boolean fixed = false;
        for (UUID id : this.roster.settlements()) {
            if (!this.settlements.containsKey(id)) fixed |= this.roster.removeUnownedOf(id);
        }
        // Older saves have no guard numbers: the ones given now are saved, so they stay the same from now on.
        boolean numbered = !java.util.Set.copyOf(this.roster.numbers()).equals(java.util.Set.copyOf(guardNumbers));
        if (named || fixed || numbered || landTrimmed) setDirty();
    }

    public static GarrisonData get(MinecraftServer server) {
        GarrisonData data = server.getDataStorage().computeIfAbsent(TYPE);
        data.server = server;
        return data;
    }

    /** Every settlement whose centre is within {@code radius} horizontal blocks, nearest first. A centre-distance query for the stray drift range, not membership: {@link #settlementAt} says who owns a block. */
    public List<Settlement> settlementsWithin(ResourceKey<Level> dimension, BlockPos pos, int radius) {
        return index.within(dimension, pos, radius);
    }

    // ---- land -------------------------------------------------------------------------------------------------

    public Optional<SettlementLand> land(UUID settlementId) {
        return Optional.ofNullable(lands.get(settlementId));
    }

    /** Stores the land and updates the index; the settlement must exist. */
    public void setLand(SettlementLand land) {
        Settlement owner = settlements.get(land.settlementId());
        if (owner == null) throw new IllegalArgumentException("Unknown settlement " + land.settlementId());
        java.util.Set<ChunkPos> dropped = landIndex.put(owner.dimension(), land);
        if (dropped.isEmpty()) {
            lands.put(land.settlementId(), land);
        } else {
            java.util.Set<ChunkPos> kept = new java.util.HashSet<>(land.chunks());
            kept.removeAll(dropped);
            lands.put(land.settlementId(), land.withChunks(kept));
        }
        setDirty();
    }

    public void removeLand(UUID settlementId) {
        if (lands.remove(settlementId) != null) {
            landIndex.remove(settlementId);
            setDirty();
        }
    }

    /** The settlement that owns the claimed chunk of {@code pos} (height ignored), if any. */
    public Optional<Settlement> settlementAt(ResourceKey<Level> dimension, BlockPos pos) {
        return settlementAtChunk(dimension, LandGeometry.of(pos));
    }

    public Optional<Settlement> settlementAtChunk(ResourceKey<Level> dimension, ChunkPos c) {
        return landIndex.owner(dimension, c).map(settlements::get);
    }

    /** The settlement whose padding ring contains {@code pos} (an unclaimed chunk next to claimed ones); of two, the nearer centre. */
    public Optional<Settlement> paddingSettlementAt(ResourceKey<Level> dimension, BlockPos pos) {
        ChunkPos c = LandGeometry.of(pos);
        // Measured from the middle of the chunk, so that a whole chunk has one answer.
        BlockPos middle = new BlockPos(c.getMiddleBlockX(), 0, c.getMiddleBlockZ());
        return landIndex.paddingOwner(dimension, c, id -> settlements.get(id).horizontalDistance(middle)).map(settlements::get);
    }

    /** INSIDE a claimed chunk, OUTSKIRTS in the padding ring, else NONE; with {@code only}, just for that settlement. */
    public Zone zoneAt(ResourceKey<Level> dimension, BlockPos pos, @Nullable UUID only) {
        ChunkPos c = LandGeometry.of(pos);
        Optional<UUID> owner = landIndex.owner(dimension, c);
        if (owner.isPresent()) {
            return only == null || only.equals(owner.get()) ? Zone.INSIDE : Zone.NONE;
        }
        if (only == null) return landIndex.paddingOwner(dimension, c).isPresent() ? Zone.OUTSKIRTS : Zone.NONE;
        SettlementLand land = lands.get(only);
        if (land == null || !settlements.get(only).dimension().equals(dimension)) return Zone.NONE;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (land.contains(new ChunkPos(c.x() + dx, c.z() + dz))) return Zone.OUTSKIRTS;
            }
        }
        return Zone.NONE;
    }

    /** True when the chunk is unowned and not in the padding of any settlement other than {@code forSettlement}. */
    public boolean chunkFree(ResourceKey<Level> dimension, ChunkPos c, @Nullable UUID forSettlement) {
        return landIndex.freeFor(dimension, c, forSettlement);
    }

    /** Settlements whose village footprint has not been applied yet. */
    public List<UUID> pendingFootprints() {
        return lands.values().stream().filter(SettlementLand::footprintPending).map(SettlementLand::settlementId).toList();
    }

    /** Returns the settlement that already claims the chunk of the centre; otherwise creates one with its default land. */
    public Settlement registerSettlement(SettlementKind kind, ResourceKey<Level> dimension, BlockPos center) {
        return settlementAt(dimension, center).orElseGet(() -> create(kind, dimension, center));
    }

    /** Default land of a new settlement: 3x3 around the centre minus what others own or pad; villages stay pending. */
    private void createDefaultLand(Settlement s) {
        ChunkPos centre = LandGeometry.of(s.center());
        java.util.Set<ChunkPos> chunks = LandGeometry.initialClaim(centre, 1, c -> !chunkFree(s.dimension(), c, s.id()));
        SettlementLand land = new SettlementLand(s.id(), SettlementLevel.OUTPOST, chunks, s.kind() == SettlementKind.VILLAGE);
        landIndex.put(s.dimension(), land);
        lands.put(s.id(), land);
    }

    private Settlement create(SettlementKind kind, ResourceKey<Level> dimension, BlockPos center) {
        Settlement created = new Settlement(UUID.randomUUID(), kind, dimension, center.immutable());
        settlements.put(created.id(), created);
        index.add(created);
        createDefaultLand(created);
        assignGeneratedName(created.id(), styleAt(dimension, center));
        setDirty();
        return created;
    }

    // ---- settlement names -----------------------------------------------------------------------------------

    /** Style of a new settlement: the biome at its centre; central when there is no server or level (unit tests). */
    private NameStyle styleAt(ResourceKey<Level> dimension, BlockPos center) {
        ServerLevel level = server == null ? null : server.getLevel(dimension);
        return level == null ? NameStyle.CENTRAL
                : NameStyles.ofSettlement(level, center);
    }

    private void assignGeneratedName(UUID id, NameStyle style) {
        names.put(id, SettlementName.generated(SettlementNames.unique(id, style, key -> nameTaken(key, id))));
    }

    /** True when a settlement other than {@code except} shows a name with this {@link Names#key}. */
    public boolean nameTaken(String key, @Nullable UUID except) {
        for (Map.Entry<UUID, SettlementName> e : names.entrySet()) {
            if (!e.getKey().equals(except) && Names.key(e.getValue().name()).equals(key)) return true;
        }
        // A settlement without a stored name shows its generated one, which counts as taken too.
        for (Settlement s : settlements()) {
            if (!s.id().equals(except) && !names.containsKey(s.id()) && Names.key(name(s.id())).equals(key)) return true;
        }
        return false;
    }

    /** The shown name of the settlement; never empty (an id without a record gets a stable generated name). */
    public String name(UUID settlement) {
        return names(settlement).name();
    }

    /** All names of the settlement (generated and custom). */
    public SettlementName names(UUID settlement) {
        SettlementName n = names.get(settlement);
        return n != null ? n : SettlementName.generated(SettlementNames.generate(settlement, 0));
    }

    /** The name this mod last gave to the waystone, if it ever did. */
    public Optional<String> givenWaystoneName(String waystoneId) {
        return Optional.ofNullable(waystoneNames.get(waystoneId));
    }

    /** Every waystone we named, by id, with the name we gave it. */
    public Map<String, String> givenWaystoneNames() {
        return Map.copyOf(waystoneNames);
    }

    /** Remembers the name this mod gave to a waystone. Saved only when it changes. */
    public void setGivenWaystoneName(String waystoneId, String name) {
        if (waystoneId == null || waystoneId.isEmpty() || name == null || name.isEmpty()) return;
        if (name.equals(waystoneNames.put(waystoneId, name))) return;
        setDirty();
    }

    /** Sets or clears ({@code ""}) the name a player gave. */
    public void setCustomName(UUID settlement, String name) {
        SettlementName n = names.get(settlement);
        if (n == null || n.custom().equals(name)) return;
        names.put(settlement, n.withCustom(name));
        setDirty();
    }

    // ---- ownership ---------------------------------------------------------------------------------------------

    /** Owner and lists of the settlement; {@link SettlementAccess#NONE} when unowned or unknown. */
    public SettlementAccess access(UUID settlementId) {
        return access.getOrDefault(settlementId, SettlementAccess.NONE);
    }

    /** Stores owner and lists. Ignored for an unknown settlement; {@link SettlementAccess#NONE} removes the entry. */
    public void setAccess(UUID settlementId, SettlementAccess value) {
        if (!settlements.containsKey(settlementId)) return;
        if (value.equals(SettlementAccess.NONE)) {
            if (access.remove(settlementId) != null) setDirty();
            return;
        }
        if (!value.equals(access.put(settlementId, value))) setDirty();
    }

    /** How many settlements the player owns. */
    public int ownedCount(UUID player) {
        int n = 0;
        for (SettlementAccess a : access.values()) {
            if (a.owner().filter(player::equals).isPresent()) n++;
        }
        return n;
    }

    // ---- board bindings ---------------------------------------------------------------------------------------

    /** The board at this position works as {@code settlement}'s board although it stands outside its radius. */
    public void bind(ResourceKey<Level> dimension, BlockPos board, UUID settlement) {
        UUID before = bindings.put(GlobalPos.of(dimension, board.immutable()), settlement);
        if (!settlement.equals(before)) setDirty();
    }

    /** The settlement the board at this position joined, if it joined one. */
    public Optional<UUID> binding(ResourceKey<Level> dimension, BlockPos board) {
        return Optional.ofNullable(bindings.get(GlobalPos.of(dimension, board)));
    }

    /** Positions of the boards in {@code dimension} that joined {@code settlement}. */
    public List<BlockPos> boundBoards(ResourceKey<Level> dimension, UUID settlement) {
        List<BlockPos> out = new ArrayList<>();
        bindings.forEach((pos, id) -> {
            if (id.equals(settlement) && pos.dimension().equals(dimension)) out.add(pos.pos());
        });
        return out;
    }

    public void unbind(ResourceKey<Level> dimension, BlockPos board) {
        if (bindings.remove(GlobalPos.of(dimension, board)) != null) setDirty();
    }

    /** Drops every binding to {@code settlement}; returns how many went. */
    public int unbindAll(UUID settlement) {
        int before = bindings.size();
        if (bindings.values().removeIf(settlement::equals)) setDirty();
        return before - bindings.size();
    }

    // ---- dissolving ------------------------------------------------------------------------------------------

    /**
     * Removes the settlement: record, index entry, name, board bindings, activity entries and any territory still
     * left (the caller deletes territories through {@code TerritoryService} first so guards go home and tombstones
     * exist). Standings, trust and tombstones stay. Returns false when there was no such settlement.
     */
    public boolean removeSettlement(UUID id) {
        if (settlements.remove(id) == null) return false;
        index.remove(id);
        lands.remove(id);
        landIndex.remove(id);
        names.remove(id);
        access.remove(id);
        bindings.values().removeIf(id::equals);
        activity.keySet().removeIf(k -> k.settlement().equals(id));
        for (Territory t : territoriesOf(id)) removeTerritory(t.id());
        roster.removeSettlement(id);
        setDirty();
        return true;
    }

    // ---- roster ----------------------------------------------------------------------------------------------

    /** The settlement's members on the roster, loaded or not. */
    public List<RosterEntry> members(UUID settlement) {
        return roster.members(settlement);
    }

    /** The player's personal guards on the roster (owned, member of no settlement). */
    public List<RosterEntry> personalGuards(UUID owner) {
        return roster.personal(owner);
    }

    /** Everything the player owns on the roster: personal guards and owned members. */
    public List<RosterEntry> ownedGuards(UUID owner) {
        return roster.owned(owner);
    }

    /** The player's owned guards on the roster (personal and owned members) that were recruited from {@code settlement}. */
    public int ownedFrom(UUID owner, UUID settlement) {
        return roster.ownedFrom(owner, settlement);
    }

    public Optional<RosterEntry> rosterEntry(UUID guard) {
        return roster.get(guard);
    }

    /**
     * The guard's fixed number among guards with the same shown name in its settlement (personal guards: among its owner's),
     * 0 when it has none. For screens and scroll texts only, never for the nametag.
     */
    public int guardNumber(UUID guard) {
        return roster.number(guard);
    }

    /** Adds or replaces the guard's entry; a stray entry takes the guard off the roster. */
    public void putRoster(RosterEntry entry) {
        if (roster.put(entry)) setDirty();
    }

    public void removeRoster(UUID guard) {
        if (roster.remove(guard)) setDirty();
        removePendingUnassign(guard);
    }

    /** Remembers that an unloaded guard was unassigned; it follows when it loads. */
    public void putPendingUnassign(PendingUnassign pending) {
        pendingUnassigns.put(pending.guard(), pending);
        setDirty();
    }

    public Optional<PendingUnassign> pendingUnassign(UUID guard) {
        return Optional.ofNullable(pendingUnassigns.get(guard));
    }

    public void removePendingUnassign(UUID guard) {
        if (pendingUnassigns.remove(guard) != null) setDirty();
    }

    /** Drops pending unassigns older than {@code days} in-game days whose guard has no roster entry any more; returns how many. */
    public int prunePendingUnassigns(long gameTime, int days) {
        int before = pendingUnassigns.size();
        if (pendingUnassigns.values().removeIf(p -> p.expired(gameTime, days) && rosterEntry(p.guard()).isEmpty())) setDirty();
        return before - pendingUnassigns.size();
    }

    // ---- camps ------------------------------------------------------------------------------------------------

    /** The player's camp, if they set one up. */
    public Optional<Camp> camp(UUID owner) {
        return Optional.ofNullable(camps.get(owner));
    }

    /** Every camp by owner (a copy). */
    public Map<UUID, Camp> camps() {
        return Map.copyOf(camps);
    }

    /** Sets up or replaces the player's camp. */
    public void putCamp(UUID owner, Camp camp) {
        Camp before = camps.put(owner, camp);
        campViews.remove(owner);
        if (before != null && !before.id().equals(camp.id())) blocked.remove(before.id());
        setDirty();
    }

    /** Deletes the player's camp; returns the camp that was removed. */
    public Optional<Camp> removeCamp(UUID owner) {
        Camp removed = camps.remove(owner);
        campViews.remove(owner);
        if (removed == null) return Optional.empty();
        blocked.remove(removed.id());
        setDirty();
        return Optional.of(removed);
    }

    /** The camp as an in-memory territory for the guard AI (see {@link Camp#view}); the same object until the camp changes. */
    public Optional<Territory> campView(UUID owner) {
        Camp camp = camps.get(owner);
        if (camp == null) return Optional.empty();
        return Optional.of(campViews.computeIfAbsent(owner, camp::view));
    }

    // ---- dissolve outcomes -----------------------------------------------------------------------------------

    /** Remembers what a dissolve decided for a member that was not loaded (replaces an older record of the guard). */
    public void putDissolveOutcome(DissolveOutcome outcome) {
        dissolveOutcomes.put(outcome.guard(), outcome);
        setDirty();
    }

    public Optional<DissolveOutcome> dissolveOutcome(UUID guard) {
        return Optional.ofNullable(dissolveOutcomes.get(guard));
    }

    /** Drops the guard's record once it was applied. */
    public void removeDissolveOutcome(UUID guard) {
        if (dissolveOutcomes.remove(guard) != null) setDirty();
    }

    /** Drops records older than {@code days} in-game days; returns how many went. */
    public int pruneDissolveOutcomes(long gameTime, int days) {
        int before = dissolveOutcomes.size();
        if (dissolveOutcomes.values().removeIf(o -> o.expired(gameTime, days))) setDirty();
        return before - dissolveOutcomes.size();
    }

    /** Forgets entries not seen for more than {@code staleTicks} whose guard is not loaded; returns how many went. */
    public int pruneRoster(long now, long staleTicks, Predicate<UUID> loaded) {
        int gone = roster.prune(now, staleTicks, loaded, this::holdsPlace);
        if (gone > 0) setDirty();
        return gone;
    }

    /** The entry names a post or route that still exists: in its territory, or in its owner's camp for the camp roles. */
    private boolean holdsPlace(RosterEntry e) {
        if (e.role().isCamp()) {
            Optional<Camp> camp = e.owner().flatMap(this::camp);
            return PlaceHolding.holds(e.post(), e.route(),
                    id -> camp.flatMap(c -> c.post(id)).isPresent(), id -> camp.flatMap(c -> c.route(id)).isPresent());
        }
        Optional<Territory> territory = e.territory().flatMap(this::territory);
        return PlaceHolding.holds(e.post(), e.route(),
                id -> territory.map(t -> t.posts().stream().anyMatch(p -> p.id().equals(id))).orElse(false),
                id -> territory.flatMap(t -> t.route(id)).isPresent());
    }

    /** Remembers that the village centred here was dissolved, so detection does not register it at once again. */
    public void markDissolved(ResourceKey<Level> dimension, BlockPos centre) {
        GlobalPos pos = GlobalPos.of(dimension, centre.immutable());
        dissolved.removeIf(e -> e.centre().equals(pos));
        dissolved.add(new DissolvedEntry(pos));
        while (dissolved.size() > MAX_DISSOLVED) dissolved.removeFirst();
        setDirty();
    }

    /**
     * True when a dissolved village's centre lies in the chunk of {@code centre} or next to it: the centre found again may
     * be the bell where it was the middle of the town square before, or the other way round.
     */
    public boolean isDissolved(ResourceKey<Level> dimension, BlockPos centre) {
        return dissolved.stream().anyMatch(e -> sameCentre(e, dimension, centre));
    }

    /** True when a dissolved village's centre lies within the box (height ignored). */
    public boolean isDissolvedIn(ResourceKey<Level> dimension, BoundingBox box) {
        return dissolved.stream().anyMatch(e -> e.centre().dimension().equals(dimension)
                && e.centre().pos().getX() >= box.minX() && e.centre().pos().getX() <= box.maxX()
                && e.centre().pos().getZ() >= box.minZ() && e.centre().pos().getZ() <= box.maxZ());
    }

    /** Drops the mark that {@link #isDissolved} finds for {@code centre}: a player used a board there. */
    public void clearDissolved(ResourceKey<Level> dimension, BlockPos centre) {
        if (dissolved.removeIf(e -> sameCentre(e, dimension, centre))) setDirty();
    }

    /**
     * The dissolved marks that make a village at {@code centre} count as dissolved: the ones in or next to the centre's
     * chunk, plus, when {@code startBox} (a loaded start covering the centre) is given, the ones inside that box, else the
     * ones within {@code radius} blocks (horizontally). Height is ignored.
     */
    public List<BlockPos> dissolvedMarks(ResourceKey<Level> dimension, BlockPos centre, @Nullable BoundingBox startBox, int radius) {
        List<BlockPos> out = new ArrayList<>();
        for (DissolvedEntry e : dissolved) {
            if (!e.centre().dimension().equals(dimension)) continue;
            BlockPos m = e.centre().pos();
            boolean hit = sameCentre(e, dimension, centre);
            if (!hit && startBox != null) {
                hit = m.getX() >= startBox.minX() && m.getX() <= startBox.maxX() && m.getZ() >= startBox.minZ() && m.getZ() <= startBox.maxZ();
            } else if (!hit) {
                long dx = m.getX() - centre.getX();
                long dz = m.getZ() - centre.getZ();
                hit = dx * dx + dz * dz <= (long) radius * radius;
            }
            if (hit) out.add(m);
        }
        return out;
    }

    /** Drops exactly these marks (as found by {@link #dissolvedMarks}). */
    public void removeDissolved(ResourceKey<Level> dimension, List<BlockPos> marks) {
        if (marks.isEmpty()) return;
        if (dissolved.removeIf(e -> e.centre().dimension().equals(dimension) && marks.contains(e.centre().pos()))) setDirty();
    }

    private static boolean sameCentre(DissolvedEntry e, ResourceKey<Level> dimension, BlockPos centre) {
        ChunkPos a = LandGeometry.of(e.centre().pos());
        ChunkPos b = LandGeometry.of(centre);
        return e.centre().dimension().equals(dimension) && Math.abs(a.x() - b.x()) <= 1 && Math.abs(a.z() - b.z()) <= 1;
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
        // An edited territory drops the marks of posts and points that were moved or removed.
        List<BlockedSpot> marks = blocked.get(territory.id());
        if (marks != null) {
            marks.removeIf(m -> !m.stillIn(territory));
            if (marks.isEmpty()) blocked.remove(territory.id());
        }
        setDirty();
    }

    public void removeTerritory(UUID id) {
        blocked.remove(id);
        if (territories.remove(id) != null) setDirty();
    }

    /** Remembers a deleted territory so guards that were unloaded at the time can still be sent home. */
    public void addTombstone(UUID territoryId, UUID settlementId, GlobalPos centre, long gameTime) {
        tombstones.put(territoryId, new Tombstone(territoryId, settlementId, centre, gameTime));
        setDirty();
    }

    public Optional<Tombstone> tombstone(UUID territoryId) {
        return Optional.ofNullable(tombstones.get(territoryId));
    }

    public Collection<Tombstone> tombstones() {
        return List.copyOf(tombstones.values());
    }

    /** Drops tombstones older than {@code days} in-game days; returns how many went. */
    public int pruneTombstones(long gameTime, int days) {
        int before = tombstones.size();
        if (tombstones.values().removeIf(t -> t.expired(gameTime, days))) setDirty();
        return before - tombstones.size();
    }

    /** Marks a post or patrol point blocked, replacing an older mark of the same spot. */
    public void markBlocked(UUID territoryId, BlockedSpot spot) {
        Territory territory = territories.get(territoryId);
        if (territory == null || !spot.stillIn(territory)) return;
        List<BlockedSpot> marks = blocked.computeIfAbsent(territoryId, k -> new ArrayList<>());
        marks.removeIf(m -> m.same(spot.shape(), spot.point()));
        marks.add(spot);
    }

    public void clearBlocked(UUID territoryId, UUID shape, int point) {
        List<BlockedSpot> marks = blocked.get(territoryId);
        if (marks == null) return;
        marks.removeIf(m -> m.same(shape, point));
        if (marks.isEmpty()) blocked.remove(territoryId);
    }

    public List<BlockedSpot> blocked(UUID territoryId) {
        return List.copyOf(blocked.getOrDefault(territoryId, List.of()));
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
