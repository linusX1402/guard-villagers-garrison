package io.github.linusx1402.garrison.settlement;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.model.Names;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/**

 * Waystones take their settlement's name (the mod's own list is read, not the other way round), by reflection only: there is no build or runtime dependency. Active only
 * when the mod id {@code waystones} is loaded. Any failure (a missing class or method, an exception inside the mod)
 * turns it off for the rest of the session with one WARN line, and waystones keep the names they have.
 */
public final class WaystonesCompat {
    private static final Logger LOG = LogUtils.getLogger();
    public static final String MOD_ID = "waystones";
    private static @Nullable WaystonesCompat instance;

    private final @Nullable WaystoneLookup lookup;
    private boolean disabled;
    private boolean namesBroken;
    private static boolean warned;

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

    /** One warning for the whole session: a Waystones update that moved an internal class would otherwise fill the log. */
    static void warnOnce(String what, Throwable t) {
        if (warned) return;
        warned = true;
        LOG.warn("Waystones integration: {} failed, carrying on without it ({}). Probably a Waystones update changed an internal class.", what, t.toString());
    }

    /**
     * Gives the waystone of a settlement its name where the rules of {@link WaystoneNaming#refresh} say so.
     *
     * @return the name we have given from now on, or empty when nothing could be done (keep what is stored)
     */
    public Optional<String> nameWaystones(MinecraftServer server, ResourceKey<Level> dimension, BlockPos centre, int radius, String shown, String given) {
        if (!active()) return Optional.empty();
        try {
            List<WaystoneNaming.Stone> stones = stonesNear(lookup.all(server), dimension, centre, radius, null);
            Set<String> automatic = Set.of();
            if (!namesBroken) {
                try {
                    automatic = lookup.automaticNames(server);
                } catch (Throwable t) {
                    namesBroken = true; // every name counts as typed: nothing is overwritten
                    warnOnce("reading the generated waystone names", t);
                }
            }
            WaystoneNaming.Plan plan = WaystoneNaming.refresh(clean(shown), given, stones, automatic);
            if (plan.rename().isPresent()) lookup.rename(server, plan.rename().get().id(), plan.rename().get().name());
            return Optional.of(plan.given());
        } catch (Throwable t) {
            disabled = true;
            warnOnce("renaming waystones", t);
            return Optional.empty();
        }
    }

    /** The name for {@code waystone}, about to be named for the first time, from the settlement it stands in. */
    public Optional<String> firstName(MinecraftServer server, String shown, WaystoneLookup.Waystone waystone, int radius, BlockPos centre) {
        if (!active()) return Optional.empty();
        try {
            List<String> others = stonesNear(lookup.all(server), waystone.dimension(), centre, radius, waystone.id()).stream()
                    .map(WaystoneNaming.Stone::name).toList();
            return WaystoneNaming.firstName(clean(shown), others);
        } catch (Throwable t) {
            disabled = true;
            warnOnce("naming a new waystone", t);
            return Optional.empty();
        }
    }

    /** Registers the first-name listener; one warning and no integration when that fails. */
    public void listenForFirstNames(WaystoneLookup.FirstNameHandler handler) {
        if (!active()) return;
        try {
            lookup.listenForFirstNames(handler);
        } catch (Throwable t) {
            disabled = true;
            warnOnce("listening for new waystone names", t);
        }
    }

    /** The waystones of the dimension within {@code radius} (horizontal, boundary included), names cleaned, minus {@code exceptId}. */
    static List<WaystoneNaming.Stone> stonesNear(List<WaystoneLookup.Waystone> all, ResourceKey<Level> dimension, BlockPos centre, int radius, @Nullable String exceptId) {
        long r2 = (long) radius * radius;
        List<WaystoneNaming.Stone> out = new ArrayList<>();
        for (WaystoneLookup.Waystone w : all) {
            if (w == null || w.dimension() == null || w.pos() == null || !w.dimension().equals(dimension)) continue;
            if (exceptId != null && exceptId.equals(w.id())) continue;
            long d2 = horizontal2(w.pos(), centre);
            if (d2 <= r2) out.add(new WaystoneNaming.Stone(w.id(), clean(w.name()), d2));
        }
        return out;
    }

    private static long horizontal2(BlockPos a, BlockPos b) {
        long dx = a.getX() - b.getX();
        long dz = a.getZ() - b.getZ();
        return dx * dx + dz * dz;
    }
}
