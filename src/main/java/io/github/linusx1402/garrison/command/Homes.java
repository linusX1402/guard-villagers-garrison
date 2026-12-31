package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.ai.DutyZone;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.HomeGround;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.settlement.Memberships;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import tallestegg.guardvillagers.common.entities.Guard;

/** Server side of {@link HomeGround}: homes that come from a position are put on the ground. Never loads chunks. */
public final class Homes {
    private Homes() {}

    /** The centre of the settlement a guard is a member of; empty without a (living) settlement. */
    public static Optional<GlobalPos> centre(GarrisonData data, Optional<UUID> settlementId) {
        return settlementId.flatMap(data::settlement).map(s -> GlobalPos.of(s.dimension(), s.center()));
    }

    /** The ground spot for a home at the guard's position; a rider uses the mount's feet. Empty: no floor below. */
    public static Optional<BlockPos> groundSpot(Guard guard) {
        Entity vehicle = guard.getVehicle();
        BlockPos from = (vehicle != null ? vehicle : guard).blockPosition();
        return groundSpot(guard.level(), from);
    }

    /** The ground spot for a home at {@code from}, e.g. a player's position. */
    public static Optional<BlockPos> groundSpot(Level level, BlockPos from) {
        return HomeGround.standingSpot(level, from, HomeGround.MAX_DROP, level::isLoaded).map(BlockPos::immutable);
    }

    /**
     * False while the saved home is in this dimension and its chunk is not loaded: the repair has to wait for the chunk.
     * True when it can be decided now (also when there is nothing to repair). Never loads a chunk.
     */
    public static boolean repairReady(Guard guard) {
        if (!(guard.level() instanceof ServerLevel level)) return true;
        GlobalPos home = guard.getData(ModAttachments.GUARD_DUTY).home().orElse(null);
        return home == null || !home.dimension().equals(level.dimension()) || level.isLoaded(home.pos());
    }

    /**
     * A saved home that hangs in the air gets the floor below it. Empty when nothing has to change: no home, another
     * dimension, the home's chunk is not loaded, the home is already fine, there is no floor, or the home is the
     * settlement's centre (an automatic home must stay exactly the centre, or the guard would stop roaming the settlement).
     */
    public static Optional<GlobalPos> repair(Guard guard) {
        if (!(guard.level() instanceof ServerLevel level)) return Optional.empty();
        var duty = guard.getData(ModAttachments.GUARD_DUTY);
        GlobalPos home = duty.home().orElse(null);
        if (home == null || !home.dimension().equals(level.dimension()) || !level.isLoaded(home.pos())) return Optional.empty();
        var member = Memberships.settlementOf(GarrisonData.get(level.getServer()), duty);
        if (member.isPresent() && (DutyZone.isAutomaticHome(duty, member.get())
                || home.equals(GlobalPos.of(member.get().dimension(), member.get().center())))) {
            return Optional.empty();
        }
        return groundSpot(level, home.pos()).filter(spot -> !spot.equals(home.pos()))
                .map(spot -> GlobalPos.of(home.dimension(), spot));
    }
}
