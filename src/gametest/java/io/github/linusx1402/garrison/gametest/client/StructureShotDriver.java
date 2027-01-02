package io.github.linusx1402.garrison.gametest.client;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonMod;
import java.io.File;
import java.util.ArrayDeque;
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
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * Dev only (gametest source set, not in the jar): screenshots every placeholder village building from the real client.
 *
 * <p>Inert unless {@code <gameDir>/structureshots.txt} exists. Start {@code runClientBackground} with that file in
 * {@code runs/clientBackground}; the driver creates the world {@code structureshots}, places each template with
 * {@code /place template} on a platform high in the sky, removes the jigsaw and marker blocks, looks at it from the
 * front left, grabs {@code <biome>_<type>.png} into {@code <gameDir>/screenshots} and clears the spot again. At the end it deletes the flag file and
 * stops the game. Progress goes to the log with the prefix {@code [structureshots]}.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.CLIENT)
public final class StructureShotDriver {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String P = "[structureshots] ";
    private static final String WORLD = "structureshots";
    private static final int Y = 200;

    private static final List<String> BIOMES = List.of("plains", "desert", "savanna", "taiga", "snowy");

    /** A building type, its template size and the biomes that have it. */
    private record Piece(String type, int sx, int sy, int sz, List<String> biomes) {}

    private static final List<Piece> PIECES = List.of(
            new Piece("barracks", 10, 9, 13, List.of("desert")), new Piece("barracks_1", 10, 10, 9, List.of("taiga")), new Piece("barracks_1", 10, 10, 13, List.of("snowy")), new Piece("barracks_1", 9, 8, 13, List.of("savanna")), new Piece("barracks", 7, 11, 11, List.of("plains")),
            new Piece("guard_tower", 9, 19, 9, List.of("desert", "taiga", "snowy")), new Piece("guard_tower_1", 11, 15, 6, List.of("savanna")),
            new Piece("guard_tower_1", 9, 19, 9, List.of("plains")), new Piece("guard_tower_2", 11, 14, 11, List.of("plains")),
            new Piece("armoury", 11, 10, 10, List.of("plains", "desert", "savanna", "snowy")), new Piece("armoury_1", 9, 6, 8, List.of("taiga")), new Piece("stable", 14, 13, 13, List.of("plains")),
            new Piece("stable", 16, 13, 14, List.of("desert")));
    private static final List<String> GROUND = List.of("grass_block", "sandstone", "grass_block", "podzol", "snow_block");

    private static final Deque<Step> steps = new ArrayDeque<>();
    private static boolean started;
    private static boolean finished;
    private static int wait;
    private static int worldTicks;
    private static int stuck;
    private static File flag;

    private StructureShotDriver() {}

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
            flag = new File(mc.gameDirectory, "structureshots.txt");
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
                if (++stuck > 20 * 180) {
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
        until("title screen", () -> mc.gui.screen() instanceof TitleScreen && mc.level == null, () -> {});
        add("open world", 20, () -> {
            if (mc.getLevelSource().levelExists(WORLD)) {
                mc.createWorldOpenFlows().openWorld(WORLD, () -> {});
            } else {
                LevelSettings settings = new LevelSettings(WORLD, GameType.CREATIVE, LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(1402L, false, false),
                        WorldPresets::createNormalWorldDimensions, new TitleScreen());
            }
        });
        until("in world", () -> mc.player != null && mc.level != null && mc.gui.screen() == null && ++worldTicks > 100, () -> {
            mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
            mc.getWindow().setWindowed(1280, 720);
            // New sections fade in over time; screenshots must not catch them half transparent.
            mc.options.chunkSectionFadeInTime().set(0.0);
        });
        cmd(mc, "difficulty peaceful", 5);
        cmd(mc, "gamemode spectator", 5);
        cmd(mc, "weather clear 100000", 5);
        add("hide gui", 5, () -> { if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle(); });

        for (int b = 0; b < BIOMES.size(); b++) {
            for (int t = 0; t < PIECES.size(); t++) {
                String biome = BIOMES.get(b);
                Piece piece = PIECES.get(t);
                if (!piece.biomes.contains(biome)) continue;
                int x = 0, z = 0;
                double cx = x + piece.sx / 2.0, cz = z + piece.sz / 2.0, cy = Y + piece.sy * 0.4;
                double d = Math.max(piece.sx, piece.sy) * 1.05 + 3;
                String camera = fmt(cx - d * 0.75) + " " + fmt(Y + piece.sy * 0.55 + d * 0.45) + " " + fmt(cz - d);
                String look = fmt(cx) + " " + fmt(cy) + " " + fmt(cz);
                String name = biome + "_" + piece.type;
                cmd(mc, "tp @s " + camera + " facing " + look, b + t == 0 ? 200 : 20);
                cmd(mc, "fill " + (x - 6) + " " + (Y - 1) + " " + (z - 6) + " " + (x + piece.sx + 5) + " " + (Y - 1) + " " + (z + piece.sz + 5) + " " + GROUND.get(b), 2);
                cmd(mc, "place template " + GarrisonMod.MOD_ID + ":village/" + biome + "/" + piece.type + " " + x + " " + (Y - 1) + " " + z, 5);
                String box = x + " " + (Y - 1) + " " + z + " " + (x + piece.sx - 1) + " " + (Y - 2 + piece.sy) + " " + (z + piece.sz - 1);
                cmd(mc, "fill " + box + " air replace minecraft:structure_block", 2);
                cmd(mc, "fill " + box + " air replace minecraft:jigsaw", 2);
                cmd(mc, "time set noon", 20);
                until("sections compiled " + name, () -> mc.levelRenderer.hasRenderedAllSections(), () -> {});
                add("settle " + name, 40, () -> {});
                add("grab " + name, 10, () -> Screenshot.grab(mc.gameDirectory, name + ".png", mc.gameRenderer.mainRenderTarget(), 1,
                        msg -> LOG.info(P + "saved: {}", msg.getString())));
                add("grabbed " + name, 10, () -> {});
                cmd(mc, "fill " + (x - 6) + " " + (Y - 1) + " " + (z - 6) + " " + (x + piece.sx + 5) + " " + (Y + piece.sy) + " " + (z + piece.sz + 5) + " air", 5);
                cmd(mc, "kill @e[type=item]", 5);
                if (piece.type.equals("stable")) cmd(mc, "kill @e[type=cushion]", 5);
            }
        }
    }

    private static String fmt(double v) {
        return String.format(java.util.Locale.ROOT, "%.1f", v);
    }

    private static void cmd(Minecraft mc, String command, int delay) {
        add("cmd " + command, delay, () -> {
            LOG.info(P + "/{}", command);
            mc.player.connection.sendCommand(command);
        });
    }
}
