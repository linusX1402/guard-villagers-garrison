package io.github.linusx1402.garrison.settlement;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.model.Names;
import io.github.linusx1402.garrison.model.Settlement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

/**
 * Waystones take their settlement's name (the mod's own list is read, not the other way round), by reflection only:
 * there is no build or runtime dependency. Active only when the mod id {@code waystones} is loaded. Any failure
 * (a missing class or method, an exception inside the mod) turns it off for the rest of the session with one WARN line, and waystones keep the names they have.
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
        LOG.warn("Waystones integration: {} failed, carrying on without it ({}). Probably a Waystones update changed an internal class.", what, describe(t));
    }

    /** The failure itself: reflection wraps what went wrong inside Waystones in an InvocationTargetException. */
    static String describe(Throwable t) {
        Throwable cause = t;
        while (cause instanceof java.lang.reflect.InvocationTargetException && cause.getCause() != null) cause = cause.getCause();
        return cause.toString();
    }

    /**
     * Gives a waystone of the settlement its name where the rules of {@link WaystoneNaming#refresh} say so, and
     * remembers the name in {@code data} once the rename worked.
     *
     * @return the rename done, or empty when nothing was renamed or it could not be done
     */
    public Optional<WaystoneNaming.Rename> nameWaystones(MinecraftServer server, GarrisonData data, Settlement settlement, int radius, String shown) {
        if (!active()) return Optional.empty();
        try {
            List<WaystoneNaming.Stone> stones = stonesNear(lookup.all(server), settlement.dimension(), settlement.center(), radius, null, ownedBy(data, settlement, radius));
            Set<String> automatic = Set.of();
            if (!namesBroken) {
                try {
                    automatic = lookup.automaticNames(server);
                } catch (Throwable t) {
                    namesBroken = true; // unknown waystones count as typed: nothing is overwritten
                    warnOnce("reading the generated waystone names", t);
                }
            }
            Optional<WaystoneNaming.Rename> rename = WaystoneNaming.refresh(clean(shown), stones, data.givenWaystoneNames(), automatic);
            if (rename.isPresent() && lookup.rename(server, rename.get().id(), rename.get().name())) {
                data.setGivenWaystoneName(rename.get().id(), rename.get().name());
                return rename;
            }
            return Optional.empty();
        } catch (Throwable t) {
            disabled = true;
            warnOnce("renaming waystones", t);
            return Optional.empty();
        }
    }

    /** The name for {@code waystone}, about to be named for the first time, from the settlement it stands in. */
    public Optional<String> firstName(MinecraftServer server, GarrisonData data, Settlement settlement, String shown, WaystoneLookup.Waystone waystone, int radius) {
        if (!active()) return Optional.empty();
        try {
            List<String> others = stonesNear(lookup.all(server), waystone.dimension(), settlement.center(), radius, waystone.id(), ownedBy(data, settlement, radius)).stream()
                    .map(WaystoneNaming.Stone::plain).toList();
            return WaystoneNaming.firstName(clean(shown), others);
        } catch (Throwable t) {
            disabled = true;
            warnOnce("naming a new waystone", t);
            return Optional.empty();
        }
    }

    /** Waystones whose nearest settlement is this one: overlapping settlements do not take each other's waystones. */
    private static Predicate<WaystoneLookup.Waystone> ownedBy(GarrisonData data, Settlement settlement, int radius) {
        return w -> data.settlementAt(w.dimension(), w.pos(), radius).map(s -> s.id().equals(settlement.id())).orElse(false);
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

    /**
     * The waystones of the dimension within {@code radius} (horizontal, boundary included) that pass {@code filter},
     * minus {@code exceptId}. The name is kept raw, with a cleaned copy beside it.
     */
    static List<WaystoneNaming.Stone> stonesNear(List<WaystoneLookup.Waystone> all, ResourceKey<Level> dimension, BlockPos centre, int radius,
                                                 @Nullable String exceptId, Predicate<WaystoneLookup.Waystone> filter) {
        long r2 = (long) radius * radius;
        List<WaystoneNaming.Stone> out = new ArrayList<>();
        for (WaystoneLookup.Waystone w : all) {
            if (w == null || w.dimension() == null || w.pos() == null || !w.dimension().equals(dimension)) continue;
            if (exceptId != null && exceptId.equals(w.id())) continue;
            long d2 = horizontal2(w.pos(), centre);
            if (d2 > r2 || !filter.test(w)) continue;
            String raw = w.name() == null ? "" : w.name();
            out.add(new WaystoneNaming.Stone(w.id(), raw, clean(raw), d2));
        }
        return out;
    }

    private static long horizontal2(BlockPos a, BlockPos b) {
        long dx = a.getX() - b.getX();
        long dz = a.getZ() - b.getZ();
        return dx * dx + dz * dz;
    }
}
