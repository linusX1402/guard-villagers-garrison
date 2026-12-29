package io.github.linusx1402.garrison.model;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;

/**
 * What the saved roster knows about one guard, so it can be listed and counted while it is not loaded (spec Phase 3,
 * "Saved roster"). Built from the live guard; never the source of truth for a loaded one.
 *
 * @param guard       the guard's entity UUID
 * @param name        its custom name, {@code ""} for the default name, at most {@link #MAX_NAME} characters
 * @param owner       the owning player (the duty's stored commander)
 * @param settlement  the settlement it is a member of
 * @param role        its duty role
 * @param territory   the territory of its assignment
 * @param lastPos     where it was last seen
 * @param lastSeen    overworld game time it was last seen
 * @param memberSince overworld game time it joined its settlement, 0 when not a member
 * @param stuck       it was stuck when last seen
 * @param following   it was following someone when last seen
 * @param origin      the settlement it was recruited from, kept after it left (recruit costs and release count it)
 * @param post        the territory or camp post of its duty; an unloaded guard keeps its post through this
 * @param route       the patrol route of its duty
 * @param home        its stored home
 * @param mounted     it rode its own mount when last seen
 */
public record RosterEntry(UUID guard, String name, Optional<UUID> owner, Optional<UUID> settlement, GuardRole role,
                          Optional<UUID> territory, GlobalPos lastPos, long lastSeen, long memberSince,
                          boolean stuck, boolean following, Optional<UUID> origin, Optional<UUID> post, Optional<UUID> route,
                          Optional<GlobalPos> home, boolean mounted) {
    public static final int MAX_NAME = 32;

    /** Only {@code guard} and {@code last_pos} are required; every other key falls back to its default. */
    public static final Codec<RosterEntry> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("guard").forGetter(RosterEntry::guard),
            Codec.STRING.lenientOptionalFieldOf("name", "").forGetter(RosterEntry::name),
            UUIDUtil.CODEC.lenientOptionalFieldOf("owner").forGetter(RosterEntry::owner),
            UUIDUtil.CODEC.lenientOptionalFieldOf("settlement").forGetter(RosterEntry::settlement),
            GuardRole.CODEC.lenientOptionalFieldOf("role", GuardRole.UNASSIGNED).forGetter(RosterEntry::role),
            UUIDUtil.CODEC.lenientOptionalFieldOf("territory").forGetter(RosterEntry::territory),
            GlobalPos.CODEC.fieldOf("last_pos").forGetter(RosterEntry::lastPos),
            Codec.LONG.lenientOptionalFieldOf("last_seen", 0L).forGetter(RosterEntry::lastSeen),
            Codec.LONG.lenientOptionalFieldOf("member_since", 0L).forGetter(RosterEntry::memberSince),
            Codec.BOOL.lenientOptionalFieldOf("stuck", false).forGetter(RosterEntry::stuck),
            Codec.BOOL.lenientOptionalFieldOf("following", false).forGetter(RosterEntry::following),
            UUIDUtil.CODEC.lenientOptionalFieldOf("origin").forGetter(RosterEntry::origin),
            UUIDUtil.CODEC.lenientOptionalFieldOf("post").forGetter(RosterEntry::post),
            UUIDUtil.CODEC.lenientOptionalFieldOf("route").forGetter(RosterEntry::route),
            GlobalPos.CODEC.lenientOptionalFieldOf("home").forGetter(RosterEntry::home),
            Codec.BOOL.lenientOptionalFieldOf("mounted", false).forGetter(RosterEntry::mounted))
            .apply(i, RosterEntry::new));

    /** A list that skips entries it cannot read instead of failing as a whole. */
    public static final Codec<List<RosterEntry>> LENIENT_LIST = skipBad(CODEC);

    public RosterEntry {
        name = clip(name == null ? "" : name);
        origin = origin == null ? Optional.empty() : origin;
    }

    /** An entry of a guard that is not mounted. */
    public RosterEntry(UUID guard, String name, Optional<UUID> owner, Optional<UUID> settlement, GuardRole role,
                       Optional<UUID> territory, GlobalPos lastPos, long lastSeen, long memberSince,
                       boolean stuck, boolean following, Optional<UUID> origin, Optional<UUID> post, Optional<UUID> route,
                       Optional<GlobalPos> home) {
        this(guard, name, owner, settlement, role, territory, lastPos, lastSeen, memberSince, stuck, following, origin,
                post, route, home, false);
    }

    /** An entry without a post, a route or a home. */
    public RosterEntry(UUID guard, String name, Optional<UUID> owner, Optional<UUID> settlement, GuardRole role,
                       Optional<UUID> territory, GlobalPos lastPos, long lastSeen, long memberSince,
                       boolean stuck, boolean following, Optional<UUID> origin) {
        this(guard, name, owner, settlement, role, territory, lastPos, lastSeen, memberSince, stuck, following, origin,
                Optional.empty(), Optional.empty(), Optional.empty());
    }

    /** An entry without an origin (a guard that was never recruited from a settlement). */
    public RosterEntry(UUID guard, String name, Optional<UUID> owner, Optional<UUID> settlement, GuardRole role,
                       Optional<UUID> territory, GlobalPos lastPos, long lastSeen, long memberSince,
                       boolean stuck, boolean following) {
        this(guard, name, owner, settlement, role, territory, lastPos, lastSeen, memberSince, stuck, following, Optional.empty());
    }

    public GuardKind kind() {
        return GuardKind.of(owner.isPresent(), settlement.isPresent());
    }

    public RosterEntry withSeen(GlobalPos pos, long time) {
        return new RosterEntry(guard, name, owner, settlement, role, territory, pos, time, memberSince, stuck, following, origin,
                post, route, home, mounted);
    }

    /** Off its duty: HOME without territory, post or route and not following; owner, settlement and home stay. */
    public RosterEntry withoutDuty() {
        return new RosterEntry(guard, name, owner, settlement, GuardRole.HOME, Optional.empty(), lastPos, lastSeen, memberSince,
                stuck, false, origin, Optional.empty(), Optional.empty(), home, mounted);
    }

    /** Leaves its settlement (the settlement was dissolved): the member date goes, the rest stays. */
    public RosterEntry withoutSettlement() {
        return new RosterEntry(guard, name, owner, Optional.empty(), role, territory, lastPos, lastSeen, 0L, stuck, following, origin,
                post, route, home, mounted);
    }

    private static String clip(String name) {
        if (name.codePointCount(0, name.length()) <= MAX_NAME) return name;
        return name.substring(0, name.offsetByCodePoints(0, MAX_NAME));
    }

    /** A list codec that skips elements it cannot read instead of failing as a whole (also used by other saved lists). */
    public static <E> Codec<List<E>> skipBad(Codec<E> element) {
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
