package io.github.linusx1402.garrison.settlement;

import io.github.linusx1402.garrison.model.RosterEntry;
import java.util.Optional;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import tallestegg.guardvillagers.common.entities.Guard;

/** Finds the live guard behind a roster entry, if it is loaded. Never loads a chunk. */
public final class RosterLookup {
    private RosterLookup() {}

    /** Looks in the entry's last dimension first, then in the other levels; only a live guard counts. */
    public static Optional<Guard> loaded(MinecraftServer server, RosterEntry entry) {
        ServerLevel last = server.getLevel(entry.lastPos().dimension());
        Optional<Guard> found = in(last, entry);
        if (found.isPresent()) return found;
        for (ServerLevel level : server.getAllLevels()) {
            if (level == last) continue;
            found = in(level, entry);
            if (found.isPresent()) return found;
        }
        return Optional.empty();
    }

    private static Optional<Guard> in(ServerLevel level, RosterEntry entry) {
        if (level != null && level.getEntity(entry.guard()) instanceof Guard guard && guard.isAlive()) return Optional.of(guard);
        return Optional.empty();
    }
}
