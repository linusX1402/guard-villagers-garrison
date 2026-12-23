package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;

/**
 * What a guard has been told to do. {@code commander} is the persistent authority; {@code leader} is the player
 * it follows. {@code home} is the spot for HOME and STAY. {@code routeId} is the patrol route a PATROL guard
 * walks; empty means the territory's first route.
 */
public record GuardDuty(GuardRole role, Optional<UUID> commander, Optional<UUID> leader,
                        Optional<UUID> territoryId, Optional<UUID> postId, Optional<GlobalPos> home,
                        Optional<UUID> routeId) {
    public static final GuardDuty UNASSIGNED = new GuardDuty(GuardRole.UNASSIGNED,
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());

    public static final MapCodec<GuardDuty> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            GuardRole.CODEC.optionalFieldOf("role", GuardRole.UNASSIGNED).forGetter(GuardDuty::role),
            UUIDUtil.CODEC.optionalFieldOf("commander").forGetter(GuardDuty::commander),
            UUIDUtil.CODEC.optionalFieldOf("leader").forGetter(GuardDuty::leader),
            UUIDUtil.CODEC.optionalFieldOf("territory_id").forGetter(GuardDuty::territoryId),
            UUIDUtil.CODEC.optionalFieldOf("post_id").forGetter(GuardDuty::postId),
            GlobalPos.CODEC.optionalFieldOf("home").forGetter(GuardDuty::home),
            UUIDUtil.CODEC.optionalFieldOf("route_id").forGetter(GuardDuty::routeId)).apply(i, GuardDuty::new));

    public static final Codec<GuardDuty> CODEC = MAP_CODEC.codec();

    public GuardDuty(GuardRole role, Optional<UUID> commander, Optional<UUID> leader,
                     Optional<UUID> territoryId, Optional<UUID> postId, Optional<GlobalPos> home) {
        this(role, commander, leader, territoryId, postId, home, Optional.empty());
    }

    public GuardDuty withRole(GuardRole role) {
        return new GuardDuty(role, commander, leader, territoryId, postId, home, routeId);
    }

    public GuardDuty withCommander(Optional<UUID> commander) {
        return new GuardDuty(role, commander, leader, territoryId, postId, home, routeId);
    }

    public GuardDuty withLeader(Optional<UUID> leader) {
        return new GuardDuty(role, commander, leader, territoryId, postId, home, routeId);
    }

    public GuardDuty withTerritoryId(Optional<UUID> territoryId) {
        return new GuardDuty(role, commander, leader, territoryId, postId, home, routeId);
    }

    public GuardDuty withPostId(Optional<UUID> postId) {
        return new GuardDuty(role, commander, leader, territoryId, postId, home, routeId);
    }

    public GuardDuty withHome(Optional<GlobalPos> home) {
        return new GuardDuty(role, commander, leader, territoryId, postId, home, routeId);
    }

    public GuardDuty withRouteId(Optional<UUID> routeId) {
        return new GuardDuty(role, commander, leader, territoryId, postId, home, routeId);
    }
}
