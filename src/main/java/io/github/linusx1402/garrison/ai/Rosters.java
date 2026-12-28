package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.registry.ModAttachments;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import tallestegg.guardvillagers.common.entities.Guard;

/** Builds roster entries from live guards and writes them to {@link GarrisonData}. Server only. */
public final class Rosters {
    private Rosters() {}

    /** The guard's roster entry as it is now. {@code now} is overworld game time. */
    public static RosterEntry entryOf(Guard guard, long now) {
        GuardDuty duty = guard.getData(ModAttachments.GUARD_DUTY);
        Component custom = guard.getCustomName();
        return new RosterEntry(guard.getUUID(), custom == null ? "" : custom.getString(), duty.owner(),
                duty.membership().settlement(), duty.role(), duty.territoryId(),
                GlobalPos.of(guard.level().dimension(), guard.blockPosition()), now, duty.membership().memberSince(),
                DutyState.of(guard).isStuck(), guard.isFollowing(), duty.membership().origin(), duty.postId(), duty.routeId(),
                duty.home(), Seats.ridesLinkedMount(guard));
    }

    /** Overworld game time, the clock of every roster entry. */
    public static long now(MinecraftServer server) {
        return server.overworld().getGameTime();
    }

    /**
     * Writes the guard's current entry, or removes it when the guard is dead or destroyed. A stray guard has no entry
     * ({@link io.github.linusx1402.garrison.data.Roster#put}).
     */
    public static void update(Guard guard) {
        if (!(guard.level() instanceof ServerLevel level)) return;
        GarrisonData data = GarrisonData.get(level.getServer());
        Entity.RemovalReason reason = guard.getRemovalReason();
        if (guard.isDeadOrDying() || reason != null && reason.shouldDestroy()) {
            data.removeRoster(guard.getUUID());
        } else if (data.pendingUnassign(guard.getUUID()).isPresent()) {
            return; // an unassign made while it was unloaded: the roster entry already shows it, the repair applies it
        } else {
            data.putRoster(entryOf(guard, now(level.getServer())));
        }
        DutyState.of(guard).rosterWritten(guard.getData(ModAttachments.GUARD_DUTY), Seats.ridesLinkedMount(guard));
    }

    /** True when the guard is loaded in any level of the server. Never loads a chunk. */
    public static boolean loaded(MinecraftServer server, java.util.UUID guard) {
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(guard) instanceof Guard g && g.isAlive()) return true;
        }
        return false;
    }
}
