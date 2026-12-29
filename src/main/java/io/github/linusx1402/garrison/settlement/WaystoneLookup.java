package io.github.linusx1402.garrison.settlement;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;

/**
 * Everything the mod needs from Waystones, in one place: the only seam to Waystones, so an update that breaks an
 * internal call breaks one implementation ({@link ReflectiveWaystones}). Every method may throw: the caller logs one
 * warning and carries on.
 */
public interface WaystoneLookup {
    /** One waystone: its id, where it is and its name as plain or formatted text. */
    record Waystone(String id, ResourceKey<Level> dimension, BlockPos pos, String name) {
        public Waystone(ResourceKey<Level> dimension, BlockPos pos, String name) {
            this("", dimension, pos, name);
        }
    }

    /** Gives a waystone that is about to get its first name the name to use, or empty to keep the generated one. */
    @FunctionalInterface
    interface FirstNameHandler {
        Optional<String> nameFor(MinecraftServer server, Waystone waystone);
    }

    /** Every ordinary waystone of the server (read from saved data only, never a block read). */
    List<Waystone> all(MinecraftServer server) throws Exception;

    /** Names Waystones generated itself, as they are stored (internal API). A name not in it, on a waystone we never named, counts as typed. */
    default Set<String> automaticNames(MinecraftServer server) throws Exception {
        return Set.of();
    }

    /** Renames a waystone and makes that stick: saved and sent to all players (internal API). False when it no longer exists. */
    default boolean rename(MinecraftServer server, String id, String name) throws Exception {
        return false;
    }

    /** Calls {@code handler} whenever an ordinary waystone is about to get its first (generated) name. */
    default void listenForFirstNames(FirstNameHandler handler) throws Exception {}
}
