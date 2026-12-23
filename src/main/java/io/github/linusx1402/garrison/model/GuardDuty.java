package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;

/**
 * What a guard has been told to do. {@code commander} is the persistent authority and the guard's owner;
 * {@code leader} is the player it follows. {@code home} is the spot for HOME and STAY. {@code routeId} is the patrol
 * route a PATROL guard walks; empty means the territory's first route. {@code membership} is the settlement the
 * guard belongs to. {@code modelVersion} is the guard-model version the duty was saved with: saved data without it
 * is {@link #LEGACY} and gets migrated once; duties created in code are {@link #MODEL_VERSION}.
 */
public record GuardDuty(GuardRole role, Optional<UUID> commander, Optional<UUID> leader,
                        Optional<UUID> territoryId, Optional<UUID> postId, Optional<GlobalPos> home,
                        Optional<UUID> routeId, Membership membership, int modelVersion) {
    /** Saved before the ownership model (no {@code model_version} key). */
    public static final int LEGACY = 0;
    /** The current guard model: explicit ownership and membership. */
    public static final int MODEL_VERSION = 1;

    public static final GuardDuty UNASSIGNED = new GuardDuty(GuardRole.UNASSIGNED,
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());

    public static final MapCodec<GuardDuty> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            GuardRole.CODEC.optionalFieldOf("role", GuardRole.UNASSIGNED).forGetter(GuardDuty::role),
            UUIDUtil.CODEC.optionalFieldOf("commander").forGetter(GuardDuty::commander),
            UUIDUtil.CODEC.optionalFieldOf("leader").forGetter(GuardDuty::leader),
            UUIDUtil.CODEC.optionalFieldOf("territory_id").forGetter(GuardDuty::territoryId),
            UUIDUtil.CODEC.optionalFieldOf("post_id").forGetter(GuardDuty::postId),
            GlobalPos.CODEC.optionalFieldOf("home").forGetter(GuardDuty::home),
            UUIDUtil.CODEC.optionalFieldOf("route_id").forGetter(GuardDuty::routeId),
            Membership.MAP_CODEC.forGetter(GuardDuty::membership),
            Codec.INT.lenientOptionalFieldOf("model_version", LEGACY).forGetter(GuardDuty::modelVersion))
            .apply(i, GuardDuty::new));

    public static final Codec<GuardDuty> CODEC = MAP_CODEC.codec();

    /** A duty created in code: no membership, current model version. */
    public GuardDuty(GuardRole role, Optional<UUID> commander, Optional<UUID> leader,
                     Optional<UUID> territoryId, Optional<UUID> postId, Optional<GlobalPos> home,
                     Optional<UUID> routeId) {
        this(role, commander, leader, territoryId, postId, home, routeId, Membership.NONE, MODEL_VERSION);
    }

    /** A duty created in code: no route, no membership, current model version. */
    public GuardDuty(GuardRole role, Optional<UUID> commander, Optional<UUID> leader,
                     Optional<UUID> territoryId, Optional<UUID> postId, Optional<GlobalPos> home) {
        this(role, commander, leader, territoryId, postId, home, Optional.empty());
    }

    /**
     * The player who owns this guard. Ownership is the stored {@code commander} only: a leader the guard follows
     * (and the online leader {@code Authority.effectiveCommander} falls back to) is authority, not ownership.
     */
    public Optional<UUID> owner() {
        return commander;
    }

    public GuardDuty withRole(GuardRole role) {
        return new GuardDuty(role, commander, leader, territoryId, postId, home, routeId, membership, modelVersion);
    }

    public GuardDuty withCommander(Optional<UUID> commander) {
        return new GuardDuty(role, commander, leader, territoryId, postId, home, routeId, membership, modelVersion);
    }

    public GuardDuty withLeader(Optional<UUID> leader) {
        return new GuardDuty(role, commander, leader, territoryId, postId, home, routeId, membership, modelVersion);
    }

    public GuardDuty withTerritoryId(Optional<UUID> territoryId) {
        return new GuardDuty(role, commander, leader, territoryId, postId, home, routeId, membership, modelVersion);
    }

    public GuardDuty withPostId(Optional<UUID> postId) {
        return new GuardDuty(role, commander, leader, territoryId, postId, home, routeId, membership, modelVersion);
    }

    public GuardDuty withHome(Optional<GlobalPos> home) {
        return new GuardDuty(role, commander, leader, territoryId, postId, home, routeId, membership, modelVersion);
    }

    public GuardDuty withRouteId(Optional<UUID> routeId) {
        return new GuardDuty(role, commander, leader, territoryId, postId, home, routeId, membership, modelVersion);
    }

    public GuardDuty withMembership(Membership membership) {
        return new GuardDuty(role, commander, leader, territoryId, postId, home, routeId, membership, modelVersion);
    }

    public GuardDuty withModelVersion(int modelVersion) {
        return new GuardDuty(role, commander, leader, territoryId, postId, home, routeId, membership, modelVersion);
    }
}
