package io.github.linusx1402.garrison.settlement;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;

/** The ordinary waystones a server knows, read from saved data only (never a block read, so no chunk loading). */
public interface WaystoneLookup {
    /** One waystone: where it is and its name as plain or formatted text. */
    record Waystone(ResourceKey<Level> dimension, BlockPos pos, String name) {}

    /** Every ordinary waystone of the server. May throw: the caller disables the lookup. */
    List<Waystone> all(MinecraftServer server) throws Exception;
}
