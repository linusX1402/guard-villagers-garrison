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
 * it follows. {@code home} is the spot for HOME and STAY.
 */
public record GuardDuty(GuardRole role, Optional<UUID> commander, Optional<UUID> leader,
                        Optional<UUID> territoryId, Optional<UUID> postId, Optional<GlobalPos> home) {
    public static final GuardDuty UNASSIGNED = new GuardDuty(GuardRole.UNASSIGNED,
            Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty());

    public static final MapCodec<GuardDuty> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            GuardRole.CODEC.optionalFieldOf("role", GuardRole.UNASSIGNED).forGetter(GuardDuty::role),
            UUIDUtil.CODEC.optionalFieldOf("commander").forGetter(GuardDuty::commander),
            UUIDUtil.CODEC.optionalFieldOf("leader").forGetter(GuardDuty::leader),
            UUIDUtil.CODEC.optionalFieldOf("territory_id").forGetter(GuardDuty::territoryId),
            UUIDUtil.CODEC.optionalFieldOf("post_id").forGetter(GuardDuty::postId),
            GlobalPos.CODEC.optionalFieldOf("home").forGetter(GuardDuty::home)).apply(i, GuardDuty::new));

    public static final Codec<GuardDuty> CODEC = MAP_CODEC.codec();

    public GuardDuty withRole(GuardRole role) {
        return new GuardDuty(role, commander, leader, territoryId, postId, home);
    }

    public GuardDuty withCommander(Optional<UUID> commander) {
        return new GuardDuty(role, commander, leader, territoryId, postId, home);
    }

    public GuardDuty withLeader(Optional<UUID> leader) {
        return new GuardDuty(role, commander, leader, territoryId, postId, home);
    }

    public GuardDuty withTerritoryId(Optional<UUID> territoryId) {
        return new GuardDuty(role, commander, leader, territoryId, postId, home);
    }

    public GuardDuty withPostId(Optional<UUID> postId) {
        return new GuardDuty(role, commander, leader, territoryId, postId, home);
    }

    public GuardDuty withHome(Optional<GlobalPos> home) {
        return new GuardDuty(role, commander, leader, territoryId, postId, home);
    }
}
