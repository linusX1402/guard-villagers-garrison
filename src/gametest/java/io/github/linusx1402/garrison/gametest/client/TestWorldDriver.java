package io.github.linusx1402.garrison.gametest.client;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.gametest.dev.DevCommands;
import java.io.File;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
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
 * Dev only (gametest source set, not in the jar): builds the persistent test world and checks guard spawning.
 *
 * <p>Inert unless {@code <gameDir>/testworld.txt} exists. Start {@code runClientBackground} with that file in
 * {@code runs/clientBackground}. The driver
 * <ol>
 *   <li>creates (or opens) the superflat world {@value #TEST_WORLD}: creative, cheats on, no structures, time and
 *       weather frozen, no natural mob spawning, and builds the grid with {@code /garrisondev grid} (see
 *       {@link io.github.linusx1402.garrison.gametest.dev.DevCommands}); then {@code /garrisondev spearcheck} and a few
 *       screenshots;</li>
 *   <li>creates a throwaway normal world {@value #VILLAGE_WORLD} and runs {@code /garrisondev villages 3} and the spear
 *       test there.</li>
 * </ol>
 * Then it deletes the flag file and stops the game. Progress goes to the log with the prefixes {@code [testworld]} and
 * {@code [garrisondev]}. Copy {@code runs/clientBackground/saves/Garrison Test Flat} to {@code run/saves/} to use the
 * world in the normal dev client.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.CLIENT)
public final class TestWorldDriver {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String P = "[testworld] ";
    static final String TEST_WORLD = "Garrison Test Flat";
    static final String VILLAGE_WORLD = "garrison villagecheck";

    private static final Deque<Step> steps = new ArrayDeque<>();
    private static boolean started;
    private static boolean finished;
    private static int wait;
    private static int worldTicks;
    private static int stuck;
    private static File flag;

    private TestWorldDriver() {}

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
            flag = new File(mc.gameDirectory, "testworld.txt");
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

    private static void plan(Minecraft mc) {
        // 1. the persistent superflat test world
        until("title screen", () -> mc.gui.screen() instanceof TitleScreen && mc.level == null, () -> {});
        add("open test world", 20, () -> {
            if (mc.getLevelSource().levelExists(TEST_WORLD)) {
                mc.createWorldOpenFlows().openWorld(TEST_WORLD, () -> {});
            } else {
                LevelSettings settings = new LevelSettings(TEST_WORLD, GameType.CREATIVE, LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel(TEST_WORLD, settings, new WorldOptions(1402L, false, false),
                        r -> r.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                        new TitleScreen());
            }
        });
        inWorld(mc);
        cmd(mc, "gamerule advance_time false", 2);
        cmd(mc, "gamerule advance_weather false", 2);
        cmd(mc, "gamerule spawn_mobs false", 2);
        cmd(mc, "gamerule spawn_patrols false", 2);
        cmd(mc, "gamerule spawn_wandering_traders false", 2);
        cmd(mc, "kill @e[type=!player,type=!guardvillagers:guard]", 2);
        cmd(mc, "time set noon", 2);
        cmd(mc, "weather clear", 2);
        cmd(mc, "setworldspawn 60 -60 -14", 2);
        cmd(mc, "tp @s 60 -60 -14 facing 60 -60 40", 40);
        dev(mc, "garrisondev grid");
        dev(mc, "garrisondev spearcheck");
        cmd(mc, "gamemode spectator", 5);
        add("hide gui", 5, () -> { if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle(); });
        shot(mc, "grid_overview", "tp @s -22 -38 -26 facing 30 -60 40");
        shot(mc, "plains_buildings_guards", "tp @s 20 -52 -16 facing 20 -58 6");
        shot(mc, "edit_grid", "tp @s 62 -44 -22 facing 105 -60 30");
        add("show gui", 5, () -> { if (mc.gui.hud.isHidden()) mc.gui.hud.toggle(); });
        cmd(mc, "gamemode creative", 5);
        cmd(mc, "tp @s 60 -60 -14 facing 60 -60 40", 20);
        add("leave test world", 40, () -> mc.disconnectFromWorld(Component.literal("testworld driver")));

        // 2. villages of a normal world: guard counts and the spear test
        until("title screen again", () -> mc.gui.screen() instanceof TitleScreen && mc.level == null, () -> { worldTicks = 0; });
        add("open village world", 20, () -> {
            if (mc.getLevelSource().levelExists(VILLAGE_WORLD)) {
                mc.createWorldOpenFlows().openWorld(VILLAGE_WORLD, () -> {});
            } else {
                LevelSettings settings = new LevelSettings(VILLAGE_WORLD, GameType.CREATIVE, LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel(VILLAGE_WORLD, settings, new WorldOptions(20261222L, true, false),
                        WorldPresets::createNormalWorldDimensions, new TitleScreen());
            }
        });
        inWorld(mc);
        cmd(mc, "difficulty normal", 2);
        dev(mc, "garrisondev villages 3");
        cmd(mc, "gamemode spectator", 5);
        cmd(mc, "tp @s 0 200 0", 40);
        cmd(mc, "fill -8 199 -8 16 199 8 stone", 5);
        dev(mc, "execute positioned 0 200 0 run garrisondev speartest");
        add("let them fight", 400, () -> {});
        dev(mc, "execute positioned 0 200 0 run garrisondev speartest check");
    }

    private static void inWorld(Minecraft mc) {
        until("in world", () -> mc.player != null && mc.level != null && mc.gui.screen() == null && ++worldTicks > 100, () -> {
            mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
            mc.getWindow().setWindowed(1280, 720);
            mc.options.chunkSectionFadeInTime().set(0.0);
        });
    }

    private static void shot(Minecraft mc, String name, String tp) {
        cmd(mc, tp, 60);
        until("sections compiled " + name, () -> mc.levelRenderer.hasRenderedAllSections(), () -> {});
        add("settle " + name, 40, () -> {});
        add("grab " + name, 10, () -> Screenshot.grab(mc.gameDirectory, name + ".png", mc.gameRenderer.mainRenderTarget(), 1,
                msg -> LOG.info(P + "saved: {}", msg.getString())));
    }

    /** Sends a /garrisondev command and waits until the server has finished it. */
    private static void dev(Minecraft mc, String command) {
        int[] before = new int[1];
        add("cmd " + command, 0, () -> {
            before[0] = DevCommands.finished;
            LOG.info(P + "/{}", command);
            mc.player.connection.sendCommand(command);
        });
        until("finished " + command, () -> DevCommands.finished > before[0], () -> {});
        add("after " + command, 20, () -> {});
    }

    private static void cmd(Minecraft mc, String command, int delay) {
        add("cmd " + command, delay, () -> {
            LOG.info(P + "/{}", command);
            mc.player.connection.sendCommand(command);
        });
    }
}
