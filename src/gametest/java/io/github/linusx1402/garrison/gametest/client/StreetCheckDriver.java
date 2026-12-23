package io.github.linusx1402.garrison.gametest.client;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.gametest.dev.StreetDevCommands;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * Dev only (gametest source set, not in the jar): the in-game check of how many garrison buildings villages get.
 *
 * <p>Inert unless {@code <gameDir>/streetcheck.txt} exists. Start {@code runClientBackground} with that file in
 * {@code runs/clientBackground}. The driver deletes and recreates the normal world {@value #WORLD} (fixed seed,
 * structures on), runs {@code /garrisondev streets 40 startsOnly} (see {@link StreetDevCommands}), then
 * {@code /garrisondev streets 6} (full generation) and takes screenshots from above of a few villages with garrison
 * buildings (GUI hidden). Then it deletes the flag file and stops the game.
 *
 * <p>Lines in the flag file change the run: {@code quick} skips the full mode and the screenshots, {@code perStyle N}
 * changes the starts-only sample, and each {@code regen c0 c1 c2 c3} line rebuilds the starts with those count weights
 * after the starts-only run. Results: {@code [streets]} lines in {@code logs/latest.log}, pictures in
 * {@code screenshots/}.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.CLIENT)
public final class StreetCheckDriver {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String P = "[streetcheck] ";
    static final String WORLD = "garrison streetcheck";
    static final long SEED = 20261223L;

    private static final Deque<Step> steps = new ArrayDeque<>();
    private static boolean started;
    private static boolean finished;
    private static int wait;
    private static int worldTicks;
    private static int stuck;
    private static File flag;

    private StreetCheckDriver() {}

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
            flag = new File(mc.gameDirectory, "streetcheck.txt");
            if (!flag.isFile()) return;
            started = true;
            LOG.info(P + "start");
            plan(mc, readFlag());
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
                if (++stuck > 20 * 1800) {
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

    private static List<String> readFlag() {
        try {
            return Files.readAllLines(flag.toPath()).stream().map(String::trim).filter(s -> !s.isEmpty()).toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    private static void finish(Minecraft mc) {
        finished = true;
        steps.clear();
        LOG.info(P + "done, stopping the game");
        if (flag != null) flag.delete();
        mc.stop();
    }

    private static void plan(Minecraft mc, List<String> options) {
        boolean quick = options.contains("quick");
        int perStyle = 40;
        List<String> regens = new ArrayList<>();
        for (String o : options) {
            if (o.startsWith("perStyle ")) perStyle = Integer.parseInt(o.substring(9).trim());
            if (o.startsWith("regen ")) regens.add(o);
        }
        LOG.info(P + "options {} (quick {}, perStyle {})", options, quick, perStyle);

        until("title screen", () -> mc.gui.screen() instanceof TitleScreen && mc.level == null, () -> {});
        add("create world", 20, () -> {
            delete(mc, WORLD);
            LevelSettings settings = new LevelSettings(WORLD, GameType.CREATIVE, LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(SEED, true, false),
                    WorldPresets::createNormalWorldDimensions, new TitleScreen());
        });
        inWorld(mc);
        cmd(mc, "gamerule advance_time false", 2);
        cmd(mc, "gamerule advance_weather false", 2);
        cmd(mc, "gamerule spawn_mobs false", 2);
        cmd(mc, "gamerule spawn_patrols false", 2);
        cmd(mc, "gamerule spawn_wandering_traders false", 2);
        cmd(mc, "time set noon", 2);
        cmd(mc, "weather clear", 2);
        dev(mc, "garrisondev streets " + perStyle + " startsOnly");
        for (String r : regens) dev(mc, "garrisondev streets " + r);
        if (quick) return;
        dev(mc, "garrisondev streets 6");
        cmd(mc, "gamemode spectator", 5);
        add("hide gui", 5, () -> { if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle(); });
        for (String style : List.of("plains", "desert", "savanna", "taiga", "snowy")) shot(mc, "street_" + style);
        add("show gui", 5, () -> { if (mc.gui.hud.isHidden()) mc.gui.hud.toggle(); });
    }

    private static void delete(Minecraft mc, String world) {
        if (!mc.getLevelSource().levelExists(world)) return;
        try (LevelStorageSource.LevelStorageAccess access = mc.getLevelSource().createAccess(world)) {
            access.deleteLevel();
            LOG.info(P + "deleted the old world {}", world);
        } catch (Exception e) {
            throw new IllegalStateException("could not delete " + world, e);
        }
    }

    private static void inWorld(Minecraft mc) {
        until("in world", () -> mc.player != null && mc.level != null && mc.gui.screen() == null && ++worldTicks > 100, () -> {
            mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
            mc.getWindow().setWindowed(1280, 720);
            mc.options.chunkSectionFadeInTime().set(0.0);
        });
    }

    /** Teleports to the camera spot the last full run left under {@code name} and saves a screenshot. */
    private static void shot(Minecraft mc, String name) {
        add("tp " + name, 100, () -> {
            String tp = StreetDevCommands.shots.get(name);
            if (tp == null) {
                LOG.warn(P + "no camera spot for {}", name);
                return;
            }
            LOG.info(P + "/tp @s {}", tp);
            mc.player.connection.sendCommand("tp @s " + tp);
        });
        until("sections compiled " + name, () -> mc.levelRenderer.hasRenderedAllSections(), () -> {});
        add("settle " + name, 60, () -> {});
        add("grab " + name, 10, () -> {
            if (StreetDevCommands.shots.get(name) == null) return;
            Screenshot.grab(mc.gameDirectory, name + ".png", mc.gameRenderer.mainRenderTarget(), 1,
                    msg -> LOG.info(P + "saved: {}", msg.getString()));
        });
    }

    /** Sends a /garrisondev command and waits until the server has finished it. */
    private static void dev(Minecraft mc, String command) {
        int[] before = new int[1];
        add("cmd " + command, 0, () -> {
            before[0] = StreetDevCommands.finished;
            LOG.info(P + "/{}", command);
            mc.player.connection.sendCommand(command);
        });
        until("finished " + command, () -> StreetDevCommands.finished > before[0], () -> {});
        add("after " + command, 20, () -> {});
    }

    private static void cmd(Minecraft mc, String command, int delay) {
        add("cmd " + command, delay, () -> {
            LOG.info(P + "/{}", command);
            mc.player.connection.sendCommand(command);
        });
    }
}
