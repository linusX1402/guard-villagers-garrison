package io.github.linusx1402.garrison.gametest.client;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.network.ServerHandlers;
import io.github.linusx1402.garrison.settlement.WaystonesCompat;
import java.io.File;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * Dev only (gametest source set, not in the jar): checks the Waystones name lookup against a real Waystones jar.
 *
 * <p>Inert unless {@code <gameDir>/waystonescheck.txt} exists. It has no compile-time reference to Waystones (the
 * API is called by reflection, like the mod's own compat). Put the Waystones and Balm jars into
 * {@code runs/clientBackground/mods}, create the flag file and start {@code runClientBackground}. The driver creates a
 * new flat world, founds a settlement with a board, places a waystone nearby and logs {@code [waystones]} lines:
 * the name from the waystone, a custom name winning, a blank name restoring it, and the generated name returning when
 * the waystone is broken. It then deletes the flag file and stops the game. Worlds are never deleted.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.CLIENT)
public final class WaystonesCheckDriver {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String P = "[waystones] ";
    private static final BlockPos BOARD = new BlockPos(0, -60, 0);
    private static final BlockPos STONE = new BlockPos(6, -60, 0);

    private static final Deque<Step> steps = new ArrayDeque<>();
    private static boolean started;
    private static boolean finished;
    private static int wait;
    private static int worldTicks;
    private static int stuck;
    private static File flag;
    private static UUID settlementId;
    private static String generated = "";
    private static String waystoneName = "";

    private WaystonesCheckDriver() {}

    private record Step(String name, int delay, BooleanSupplier ready, Runnable run) {}

    private static void add(String name, int delay, Runnable run) {
        steps.add(new Step(name, delay, () -> true, run));
    }

    private static void until(String name, BooleanSupplier ready, Runnable run) {
        steps.add(new Step(name, 0, ready, run));
    }

    @SubscribeEvent
    static void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (finished) return;
        if (!started) {
            flag = new File(mc.gameDirectory, "waystonescheck.txt");
            if (!flag.isFile()) return;
            started = true;
            LOG.info(P + "start");
            plan(mc);
        }
        if (wait > 0) {
            wait--;
            return;
        }
        Step step = steps.peek();
        if (step == null) {
            finish(mc);
            return;
        }
        try {
            if (!step.ready.getAsBoolean()) {
                if (++stuck > 20 * 300) {
                    LOG.error(P + "TIMEOUT waiting for step '{}'", step.name);
                    finish(mc);
                }
                return;
            }
            stuck = 0;
            steps.poll();
            LOG.info(P + "step {}", step.name);
            wait = step.delay;
            step.run.run();
        } catch (Throwable t) {
            LOG.error(P + "FAILED in step '" + step.name + "'", t);
            finish(mc);
        }
    }

    private static void finish(Minecraft mc) {
        finished = true;
        steps.clear();
        LOG.info(P + "done, stopping the game");
        if (flag != null) flag.delete();
        mc.stop();
    }

    private static <T> T onServer(Minecraft mc, Supplier<T> job) {
        return mc.getSingleplayerServer().submit(job).join();
    }

    private static void plan(Minecraft mc) {
        String world = "waystonesworld" + (System.currentTimeMillis() / 1000);
        until("title screen", () -> mc.gui.screen() instanceof TitleScreen && mc.level == null, () -> {});
        add("create world", 20, () -> {
            LevelSettings settings = new LevelSettings(world, GameType.CREATIVE, LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel(world, settings, new WorldOptions(1402L, false, false),
                    r -> r.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                    new TitleScreen());
        });
        until("in world", () -> mc.player != null && mc.level != null && mc.gui.screen() == null && ++worldTicks > 100, () -> {
            mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
        });
        cmd(mc, "tp @s 0 -60 3", 20);
        cmd(mc, "forceload add -16 -16 32 16", 40);
        cmd(mc, "setblock 0 -60 0 guardvillagersgarrison:garrison_board", 10);

        // 1. board opens, no waystone yet: generated name
        add("open board, no waystone", 20, () -> {
            MinecraftServer s = mc.getSingleplayerServer();
            onServer(mc, () -> { ServerHandlers.openBoard(player(s), BOARD); return null; });
            Settlement st = onServer(mc, () -> GarrisonData.get(s).settlementAt(s.overworld().dimension(), BOARD, 64).orElse(null));
            if (st == null) throw new IllegalStateException("no settlement at the board");
            settlementId = st.id();
            generated = onServer(mc, () -> GarrisonData.get(s).names(settlementId).name());
            LOG.info(P + "settlement {} generated name '{}' names={}", settlementId, generated,
                    onServer(mc, () -> GarrisonData.get(s).names(settlementId)));
            LOG.info(P + "compat active={}", WaystonesCompat.get().active());
        });

        // 2. place a waystone with /setblock, see whether it registers
        cmd(mc, "setblock 6 -60 0 waystones:andesite_waystone[half=lower]", 20);
        cmd(mc, "setblock 6 -59 0 waystones:andesite_waystone[half=upper]", 20);
        add("list waystones after setblock", 10, () -> LOG.info(P + "after /setblock: {}", describeAll(mc)));
        add("register via API if /setblock did not", 10, () -> {
            if (!onServer(mc, () -> count(mc.getSingleplayerServer())).equals(0)) return;
            LOG.info(P + "/setblock did not register a waystone; calling WaystonesAPI.placeWaystone(andesite)");
            LOG.info(P + "placeWaystone -> {}", onServer(mc, () -> placeViaApi(mc.getSingleplayerServer())));
        });
        add("list waystones after placement", 20, () -> LOG.info(P + "waystones now: {}", describeAll(mc)));
        add("name the waystone", 10, () -> LOG.info(P + "setName -> {}", onServer(mc, () -> nameIt(mc.getSingleplayerServer(), "\u00a7bHafen Nord"))));
        add("list waystones after naming", 20, () -> LOG.info(P + "waystones named: {}", describeAll(mc)));

        // 3. board opens again: the waystone was named by hand, so nothing is renamed and the settlement keeps its name
        add("open board, waystone present", 20, () -> {
            MinecraftServer s = mc.getSingleplayerServer();
            onServer(mc, () -> { ServerHandlers.openBoard(player(s), BOARD); return null; });
            LOG.info(P + "names={}", onServer(mc, () -> GarrisonData.get(s).names(settlementId)));
            waystoneName = onServer(mc, () -> String.join(",", GarrisonData.get(s).givenWaystoneNames().values()));
            LOG.info(P + "CHECK typed_waystone_name_kept {} (given '{}', shown '{}')",
                    waystoneName.isEmpty() && generated.equals(onServer(mc, () -> GarrisonData.get(s).name(settlementId))) ? "PASS" : "FAIL", waystoneName, onServer(mc, () -> GarrisonData.get(s).name(settlementId)));
        });

        // 4. custom name wins
        add("custom name", 20, () -> {
            MinecraftServer s = mc.getSingleplayerServer();
            onServer(mc, () -> { GarrisonData.get(s).setCustomName(settlementId, "Testhafen"); return null; });
            onServer(mc, () -> { ServerHandlers.openBoard(player(s), BOARD); return null; });
            String shown = onServer(mc, () -> GarrisonData.get(s).name(settlementId));
            LOG.info(P + "CHECK custom_wins {} (shown '{}', names={})", "Testhafen".equals(shown) ? "PASS" : "FAIL", shown,
                    onServer(mc, () -> GarrisonData.get(s).names(settlementId)));
        });

        // 5. blank restores the generated name
        add("blank custom name", 20, () -> {
            MinecraftServer s = mc.getSingleplayerServer();
            onServer(mc, () -> { GarrisonData.get(s).setCustomName(settlementId, ""); return null; });
            onServer(mc, () -> { ServerHandlers.openBoard(player(s), BOARD); return null; });
            String shown = onServer(mc, () -> GarrisonData.get(s).name(settlementId));
            LOG.info(P + "CHECK blank_restores_generated_name {} (shown '{}')", generated.equals(shown) ? "PASS" : "FAIL", shown);
        });

        // 6. break the waystone (both halves)
        cmd(mc, "setblock 6 -59 0 minecraft:air destroy", 20);
        cmd(mc, "setblock 6 -60 0 minecraft:air destroy", 20);
        add("list waystones after break", 20, () -> LOG.info(P + "after break: {}", describeAll(mc)));
        add("open board, waystone gone", 20, () -> {
            MinecraftServer s = mc.getSingleplayerServer();
            onServer(mc, () -> { ServerHandlers.openBoard(player(s), BOARD); return null; });
            String shown = onServer(mc, () -> GarrisonData.get(s).name(settlementId));
            LOG.info(P + "CHECK waystone_gone_generated_returns {} (shown '{}', generated '{}', names={})",
                    generated.equals(shown) ? "PASS" : "FAIL", shown, generated, onServer(mc, () -> GarrisonData.get(s).names(settlementId)));
        });
        add("leave world", 40, () -> mc.disconnectFromWorld(Component.literal("waystones driver")));
    }

    private static ServerPlayer player(MinecraftServer s) {
        return s.getPlayerList().getPlayers().getFirst();
    }

    private static void cmd(Minecraft mc, String command, int delay) {
        add("cmd " + command, delay, () -> {
            LOG.info(P + "/{}", command);
            mc.player.connection.sendCommand(command);
        });
    }

    // ---- reflection on Waystones: log-only helpers, no compile-time dependency --------------------------------------

    private static Collection<?> all(MinecraftServer server) throws Exception {
        Class<?> api = Class.forName("net.blay09.mods.waystones.api.WaystonesAPI");
        return (Collection<?>) api.getMethod("getAllWaystones", MinecraftServer.class).invoke(null, server);
    }

    private static Integer count(MinecraftServer server) {
        try {
            return all(server).size();
        } catch (Throwable t) {
            LOG.error(P + "getAllWaystones failed", t);
            return -1;
        }
    }

    private static String describeAll(Minecraft mc) {
        return onServer(mc, () -> {
            try {
                StringBuilder sb = new StringBuilder();
                for (Object w : all(mc.getSingleplayerServer())) {
                    Class<?> c = Class.forName("net.blay09.mods.waystones.api.Waystone");
                    sb.append("{name='").append(((Component) c.getMethod("getName").invoke(w)).getString())
                            .append("' effective='").append(((Component) c.getMethod("getEffectiveName").invoke(w)).getString())
                            .append("' kind=").append(c.getMethod("getWaystoneKind").invoke(w))
                            .append(" valid=").append(c.getMethod("isValid").invoke(w))
                            .append(" pos=").append(c.getMethod("getPos").invoke(w))
                            .append(" dim=").append(c.getMethod("getDimension").invoke(w)).append("} ");
                }
                return sb.isEmpty() ? "(none)" : sb.toString();
            } catch (Throwable t) {
                return "ERROR " + t;
            }
        });
    }

    /** Names the first waystone through the API's MutableWaystone (what the naming screen does server side). */
    private static String nameIt(MinecraftServer server, String name) {
        try {
            Object w = all(server).iterator().next();
            Class<?> mutable = Class.forName("net.blay09.mods.waystones.api.MutableWaystone");
            if (!mutable.isInstance(w)) return "NOT MUTABLE: " + w.getClass();
            mutable.getMethod("setName", Component.class).invoke(w, Component.literal(name));
            return "ok on " + w.getClass().getName();
        } catch (Throwable t) {
            return "ERROR " + t;
        }
    }

    private static String placeViaApi(MinecraftServer server) {
        try {
            Class<?> api = Class.forName("net.blay09.mods.waystones.api.WaystonesAPI");
            Class<?> types = Class.forName("net.blay09.mods.waystones.api.WaystoneTypes");
            Class<?> type = Class.forName("net.blay09.mods.waystones.api.WaystoneType");
            Object andesite = types.getField("ANDESITE").get(null);
            Method place = api.getMethod("placeWaystone", ServerLevel.class, BlockPos.class, type);
            return String.valueOf(place.invoke(null, server.overworld(), STONE, andesite));
        } catch (Throwable t) {
            return "ERROR " + t;
        }
    }
}
