package io.github.linusx1402.garrison.settlement;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;

/**
 * Reads the Waystones mod's own saved waystone list through its public API, found by reflection
 * ({@code net.blay09.mods.waystones.api.WaystonesAPI.getAllWaystones(MinecraftServer)}, Waystones branch 26.4). Only
 * valid waystones of the ordinary kind {@code waystones:waystone} count; sharestones, warp plates, portstones and
 * landing stones have other kinds. Verified against Waystones 26.4.0.1 (with Balm 26.4.0.3) in a real client: the
 * ordinary kind has the type id {@code waystones:waystone}. A freshly placed waystone has no name until a player names it.
 */
final class ReflectiveWaystones implements WaystoneLookup {
    static final String API = "net.blay09.mods.waystones.api.WaystonesAPI";
    static final String WAYSTONE = "net.blay09.mods.waystones.api.Waystone";
    static final String ORDINARY_KIND = "waystones:waystone";

    private Method all;
    private Method name;
    private Method dimension;
    private Method pos;
    private Method kind;
    private Method valid;

    private void resolve() throws ReflectiveOperationException {
        if (all != null) return;
        Class<?> api = Class.forName(API);
        Class<?> waystone = Class.forName(WAYSTONE);
        all = api.getMethod("getAllWaystones", MinecraftServer.class);
        name = waystone.getMethod("getName");
        dimension = waystone.getMethod("getDimension");
        pos = waystone.getMethod("getPos");
        kind = first(waystone, "getWaystoneKind", "getWaystoneType");
        valid = waystone.getMethod("isValid");
    }

    private static Method first(Class<?> type, String... names) throws NoSuchMethodException {
        for (String n : names) {
            try {
                return type.getMethod(n);
            } catch (NoSuchMethodException ignored) {
                // try the next name
            }
        }
        throw new NoSuchMethodException(type.getName() + "." + String.join("/", names));
    }

    @Override
    public List<Waystone> all(MinecraftServer server) throws Exception {
        resolve();
        Object result = all.invoke(null, server);
        Iterable<?> stones = result instanceof Collection<?> c ? c
                : result instanceof java.util.stream.Stream<?> s ? s.toList() : List.of();
        List<Waystone> out = new ArrayList<>();
        for (Object stone : stones) {
            if (stone == null || !Boolean.TRUE.equals(valid.invoke(stone))) continue;
            if (!ORDINARY_KIND.equals(String.valueOf(kind.invoke(stone)))) continue;
            Object d = dimension.invoke(stone);
            Object p = pos.invoke(stone);
            if (!(d instanceof ResourceKey<?> key) || !(p instanceof BlockPos at)) continue;
            Object n = name.invoke(stone);
            String text = n instanceof Component component ? component.getString() : n == null ? "" : n.toString();
            @SuppressWarnings("unchecked")
            ResourceKey<Level> level = (ResourceKey<Level>) key;
            out.add(new Waystone(level, at.immutable(), text));
        }
        return out;
    }
}
