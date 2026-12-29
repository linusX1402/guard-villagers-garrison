package io.github.linusx1402.garrison.settlement;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/**
 * The one class that touches Waystones, by reflection (Waystones 26.4.0.1 with Balm 26.4.0.3; no build dependency).
 * Public API: {@code WaystonesAPI.getAllWaystones/getWaystone}, {@code Waystone}, {@code GenerateWaystoneNameEvent}
 * ({@code EVENT} is a Balm {@code EventMapper<Consumer<Event>>}). Outside that API, and so the part a Waystones update
 * can break: {@code NameGeneratorManager.get(server).getUsedNames()}, {@code SavedDataWaystonesStore.get(server).setDirty()}
 * and {@code WaystoneSyncManager.sendWaystoneUpdateToAll(server, waystone)}.
 * Only valid waystones of the ordinary kind {@code waystones:waystone} count; sharestones, warp plates, portstones
 * and landing stones have other kinds. A waystone generated with the world (for example in a village) gets its name when a player first activates it; one a player places has no name until the player types one.
 */
final class ReflectiveWaystones implements WaystoneLookup {
    static final String API = "net.blay09.mods.waystones.api.WaystonesAPI";
    static final String WAYSTONE = "net.blay09.mods.waystones.api.Waystone";
    static final String EVENT = "net.blay09.mods.waystones.api.event.GenerateWaystoneNameEvent";
    static final String NAMES = "net.blay09.mods.waystones.worldgen.namegen.NameGeneratorManager";
    static final String STORE = "net.blay09.mods.waystones.store.SavedDataWaystonesStore";
    static final String SYNC = "net.blay09.mods.waystones.core.WaystoneSyncManager";
    static final String MAPPER = "net.blay09.mods.balm.platform.event.EventMapper";
    static final String ORDINARY_KIND = "waystones:waystone";

    private Method all;
    private Method byId;
    private Method uid;
    private Method name;
    private Method dimension;
    private Method pos;
    private Method kind;
    private Method valid;

    private void resolve() throws ReflectiveOperationException {
        if (all != null) return;
        Class<?> api = Class.forName(API);
        Class<?> waystone = Class.forName(WAYSTONE);
        byId = api.getMethod("getWaystone", MinecraftServer.class, UUID.class);
        uid = waystone.getMethod("getWaystoneUid");
        name = waystone.getMethod("getName");
        dimension = waystone.getMethod("getDimension");
        pos = waystone.getMethod("getPos");
        kind = first(waystone, "getWaystoneKind", "getWaystoneType");
        valid = waystone.getMethod("isValid");
        all = api.getMethod("getAllWaystones", MinecraftServer.class);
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
            Waystone w = read(stone);
            if (w != null) out.add(w);
        }
        return out;
    }

    /** The waystone as plain data, or null when it is not an ordinary one. */
    private Waystone read(Object stone) throws ReflectiveOperationException {
        if (!ORDINARY_KIND.equals(String.valueOf(kind.invoke(stone)))) return null;
        Object d = dimension.invoke(stone);
        Object p = pos.invoke(stone);
        if (!(d instanceof ResourceKey<?> key) || !(p instanceof BlockPos at)) return null;
        Object n = name.invoke(stone);
        String text = n instanceof Component component ? component.getString() : n == null ? "" : n.toString();
        @SuppressWarnings("unchecked")
        ResourceKey<Level> level = (ResourceKey<Level>) key;
        return new Waystone(String.valueOf(uid.invoke(stone)), level, at.immutable(), text);
    }

    @Override
    public Set<String> automaticNames(MinecraftServer server) throws Exception {
        Object manager = Class.forName(NAMES).getMethod("get", MinecraftServer.class).invoke(null, server);
        Object used = manager.getClass().getMethod("getUsedNames").invoke(manager);
        Set<String> out = new HashSet<>();
        if (used instanceof Collection<?> names) {
            for (Object n : names) out.add(String.valueOf(n));
        }
        return out;
    }

    @Override
    public boolean rename(MinecraftServer server, String id, String newName) throws Exception {
        resolve();
        Object found = byId.invoke(null, server, UUID.fromString(id));
        if (!(found instanceof Optional<?> opt) || opt.isEmpty()) return false;
        Object stone = opt.get();
        // look everything up first, so a moved method fails before the name changes
        Method setName = stone.getClass().getMethod("setName", Component.class);
        Object store = Class.forName(STORE).getMethod("get", MinecraftServer.class).invoke(null, server);
        Method setDirty = store.getClass().getMethod("setDirty");
        Method sync = Class.forName(SYNC).getMethod("sendWaystoneUpdateToAll", MinecraftServer.class, Class.forName(WAYSTONE));
        setName.invoke(stone, Component.literal(newName));
        // setName alone neither saves nor syncs
        setDirty.invoke(store);
        sync.invoke(null, server, stone);
        return true;
    }

    @Override
    public void listenForFirstNames(FirstNameHandler handler) throws Exception {
        resolve();
        Class<?> event = Class.forName(EVENT);
        Method getWaystone = event.getMethod("getWaystone");
        Method setName = event.getMethod("setName", Component.class);
        Object mapper = event.getField("EVENT").get(null);
        Method register = Class.forName(MAPPER).getMethod("register", Object.class);
        Consumer<Object> callback = e -> {
            try {
                MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
                Object stone = getWaystone.invoke(e);
                if (server == null || stone == null) return;
                Waystone w = read(stone);
                if (w == null) return;
                Optional<String> given = handler.nameFor(server, w);
                if (given.isPresent()) setName.invoke(e, Component.literal(given.get()));
            } catch (Throwable t) {
                WaystonesCompat.warnOnce("naming a new waystone", t);
            }
        };
        register.invoke(mapper, callback);
    }
}
