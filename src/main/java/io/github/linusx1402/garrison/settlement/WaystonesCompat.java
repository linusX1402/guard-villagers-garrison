package io.github.linusx1402.garrison.settlement;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.model.Names;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Settlement names from the Waystones mod, by reflection only: there is no build or runtime dependency. Active only
 * when the mod id {@code waystones} is loaded. Any failure (a missing class or method, an exception inside the mod)
 * turns it off for the rest of the session with one INFO line, and the generated name stays.
 */
public final class WaystonesCompat {
    private static final Logger LOG = LogUtils.getLogger();
    public static final String MOD_ID = "waystones";
    private static @Nullable WaystonesCompat instance;

    private final @Nullable WaystoneLookup lookup;
    private boolean disabled;

    public WaystonesCompat(@Nullable WaystoneLookup lookup) {
        this.lookup = lookup;
    }

    /** The server's compat: reflective when Waystones is loaded, else one that never answers. */
    public static WaystonesCompat get() {
        if (instance == null) {
            boolean loaded = ModList.get() != null && ModList.get().isLoaded(MOD_ID);
            instance = new WaystonesCompat(loaded ? new ReflectiveWaystones() : null);
        }
        return instance;
    }

    /** True when a lookup exists and has not failed. */
    public boolean active() {
        return lookup != null && !disabled;
    }

    /** The cleaned name of the waystone nearest to {@code centre} within {@code radius}; empty when there is none. */
    public Optional<String> nameNear(MinecraftServer server, ResourceKey<Level> dimension, BlockPos centre, int radius) {
        if (!active()) return Optional.empty();
        List<WaystoneLookup.Waystone> all;
        try {
            all = lookup.all(server);
        } catch (Throwable t) {
            disabled = true;
            LOG.info("Waystones integration turned off for this session, settlements keep their generated names: {}", t.toString());
            return Optional.empty();
        }
        return nearest(all, dimension, centre, radius);
    }

    /**
     * The rule: same dimension, horizontal distance at most {@code radius} (boundary included), nearest first; its name
     * cleaned by {@link #clean}. A waystone whose cleaned name is empty does not count.
     */
    public static Optional<String> nearest(List<WaystoneLookup.Waystone> all, ResourceKey<Level> dimension, BlockPos centre, int radius) {
        long r2 = (long) radius * radius;
        return all.stream()
                .filter(w -> w != null && w.dimension() != null && w.pos() != null && w.dimension().equals(dimension))
                .filter(w -> horizontal2(w.pos(), centre) <= r2)
                .filter(w -> !clean(w.name()).isEmpty())
                .min(Comparator.comparingLong((WaystoneLookup.Waystone w) -> horizontal2(w.pos(), centre)))
                .map(w -> clean(w.name()));
    }

    /** Like a territory name, but formatting codes are stripped instead of refused, and a long name is cut. */
    public static String clean(@Nullable String raw) {
        if (raw == null) return "";
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '\u00a7') {
                i++; // the code letter goes with it
                continue;
            }
            if (Character.isISOControl(c)) continue;
            out.append(c);
        }
        String name = Names.clean(out.toString());
        if (name.length() > Limits.NAME_LENGTH) name = name.substring(0, Limits.NAME_LENGTH).strip();
        return name;
    }

    private static long horizontal2(BlockPos a, BlockPos b) {
        long dx = a.getX() - b.getX();
        long dz = a.getZ() - b.getZ();
        return dx * dx + dz * dz;
    }
}
