package io.github.linusx1402.garrison.gametest.client;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.gametest.dev.LootDevCommands;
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
import net.minecraft.world.level.storage.LevelStorageSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * Dev only (gametest source set, not in the jar): the in-game check of the garrison building loot and decor.
 *
 * <p>Inert unless {@code <gameDir>/lootcheck.txt} exists. Start {@code runClientBackground} with that file in
 * {@code runs/clientBackground}. The driver
 * <ol>
 *   <li>deletes and recreates the superflat world {@value #LOOT_WORLD} (cheats on, the game rules of the test world),
 *       force-loads the check area, runs {@code /garrisondev lootcheck} (see {@link LootDevCommands}) and takes
 *       screenshots with the GUI hidden: a plains armoury and a snowy barracks from inside, a chiseled bookshelf close up
 *       and an overview;</li>
 *   <li>deletes and recreates the normal world {@value #VILLAGE_WORLD}, runs {@code /garrisondev lootvillages 20} on the
 *       garrison buildings of naturally generated villages and takes a few screenshots of them.</li>
 * </ol>
 * Then it deletes the flag file and stops the game. Results: {@code [lootcheck]} lines in {@code logs/latest.log},
 * pictures in {@code screenshots/}.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.CLIENT)
public final class LootCheckDriver {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String P = "[lootcheck] ";
    static final String LOOT_WORLD = "garrison lootcheck";
    static final String VILLAGE_WORLD = "garrison lootcheck villages";

    private static final Deque<Step> steps = new ArrayDeque<>();
    private static boolean started;
    private static boolean finished;
    private static int wait;
    private static int worldTicks;
    private static int stuck;
    private static File flag;

    private LootCheckDriver() {}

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
            flag = new File(mc.gameDirectory, "lootcheck.txt");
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
                if (++stuck > 20 * 600) {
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
        // 1. superflat: 90 placements, checks and screenshots
        until("title screen", () -> mc.gui.screen() instanceof TitleScreen && mc.level == null, () -> {});
        add("create loot world", 20, () -> {
            delete(mc, LOOT_WORLD);
            LevelSettings settings = new LevelSettings(LOOT_WORLD, GameType.CREATIVE, LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel(LOOT_WORLD, settings, new WorldOptions(1402L, false, false),
                    r -> r.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                    new TitleScreen());
        });
        inWorld(mc);
        gamerules(mc);
        cmd(mc, "time set noon", 2);
        cmd(mc, "weather clear", 2);
        cmd(mc, "tp @s 70 -40 -20", 20);
        cmd(mc, "forceload add 0 0 143 359", 200);
        dev(mc, "garrisondev lootcheck");
        cmd(mc, "gamemode spectator", 5);
        add("hide gui", 5, () -> { if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle(); });
        for (String name : new String[]{"plains_armoury_interior", "snowy_barracks_interior", "snowy_barracks_shelves", "tower_bookshelf", "lootcheck_overview"}) shot(mc, name);
        add("show gui", 5, () -> { if (mc.gui.hud.isHidden()) mc.gui.hud.toggle(); });
        cmd(mc, "gamemode creative", 5);
        add("leave loot world", 40, () -> mc.disconnectFromWorld(Component.literal("lootcheck driver")));

        // 2. naturally generated villages: the WorldGenRegion path
        until("title screen again", () -> mc.gui.screen() instanceof TitleScreen && mc.level == null, () -> { worldTicks = 0; });
        add("create village world", 20, () -> {
            delete(mc, VILLAGE_WORLD);
            LevelSettings settings = new LevelSettings(VILLAGE_WORLD, GameType.CREATIVE, LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel(VILLAGE_WORLD, settings, new WorldOptions(20261223L, true, false),
                    WorldPresets::createNormalWorldDimensions, new TitleScreen());
        });
        inWorld(mc);
        gamerules(mc);
        cmd(mc, "time set noon", 2);
        cmd(mc, "weather clear", 2);
        dev(mc, "garrisondev lootvillages 20");
        cmd(mc, "gamemode spectator", 5);
        add("hide gui", 5, () -> { if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle(); });
        for (String name : new String[]{"natural_snowy_exterior", "natural_armoury_interior", "natural_barracks_interior", "natural_tower_exterior"}) shot(mc, name);
        add("show gui", 5, () -> { if (mc.gui.hud.isHidden()) mc.gui.hud.toggle(); });
    }

    private static void gamerules(Minecraft mc) {
        cmd(mc, "gamerule advance_time false", 2);
        cmd(mc, "gamerule advance_weather false", 2);
        cmd(mc, "gamerule spawn_mobs false", 2);
        cmd(mc, "gamerule spawn_patrols false", 2);
        cmd(mc, "gamerule spawn_wandering_traders false", 2);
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

    /** Teleports to the camera spot the last lootcheck command left under {@code name} and saves a screenshot. */
    private static void shot(Minecraft mc, String name) {
        add("tp " + name, 80, () -> {
            String tp = LootDevCommands.shots.get(name);
            if (tp == null) {
                LOG.warn(P + "no camera spot for {}", name);
                return;
            }
            LOG.info(P + "/tp @s {}", tp);
            mc.player.connection.sendCommand("tp @s " + tp);
        });
        until("sections compiled " + name, () -> mc.levelRenderer.hasRenderedAllSections(), () -> {});
        add("settle " + name, 40, () -> {});
        add("grab " + name, 10, () -> {
            if (LootDevCommands.shots.get(name) == null) return;
            Screenshot.grab(mc.gameDirectory, name + ".png", mc.gameRenderer.mainRenderTarget(), 1,
                    msg -> LOG.info(P + "saved: {}", msg.getString()));
        });
    }

    /** Sends a lootcheck command and waits until the server has finished it. */
    private static void dev(Minecraft mc, String command) {
        int[] before = new int[1];
        add("cmd " + command, 0, () -> {
            before[0] = LootDevCommands.finished;
            LOG.info(P + "/{}", command);
            mc.player.connection.sendCommand(command);
        });
        until("finished " + command, () -> LootDevCommands.finished > before[0], () -> {});
        add("after " + command, 20, () -> {});
    }

    private static void cmd(Minecraft mc, String command, int delay) {
        add("cmd " + command, delay, () -> {
            LOG.info(P + "/{}", command);
            mc.player.connection.sendCommand(command);
        });
    }
}
