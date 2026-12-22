package io.github.linusx1402.garrison.gametest.client;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.network.BoardAction;
import io.github.linusx1402.garrison.network.BoardActionPayload;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.slf4j.Logger;

/**
 * Dev only (gametest source set, not in the jar): takes the screenshots of the UI overhaul from the real client.
 *
 * <p>Inert unless {@code <gameDir>/uishots.txt} exists; its content names the scenario set ({@code m1}, ...). The
 * driver deletes the file when it is done and stops the game, so a run ends on its own. Progress goes to the log with
 * the prefix {@code [uishots]}. Later milestones add a scenario set in {@link #plan}.
 *
 * <p>Everything goes through the real paths: chat commands, a real {@code useItemOn} on the board, real payloads, and
 * clicks on the widgets of the open screen (found by their message). Pictures land in {@code <gameDir>/screenshots}.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.CLIENT)
public final class UiShotDriver {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String P = "[uishots] ";
        private static final String LANG = "screen." + GarrisonMod.MOD_ID + ".";
    /** Window size (physical px), GUI scale: 320x240 and 426x240 GUI px. */
    private static final int[][] SIZES = {{640, 480, 2}, {1280, 720, 3}};

    private static final Deque<Step> steps = new ArrayDeque<>();
    private static boolean started;
    private static boolean finished;
    private static int wait;
    private static int worldTicks;
    private static int stuck;
    private static File flag;
    /** World to use: the second word of the flag file, default {@code uishots}. A scenario that needs a pristine world (no rank yet) names a new one. */
    private static String world = "uishots";
    private static BlockPos board = BlockPos.ZERO;
    private static BlockPos base = BlockPos.ZERO;

    private UiShotDriver() {}

    /** One unit of work; {@code ready} is polled every tick (with a timeout) before {@code run} fires. */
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
            flag = new File(mc.gameDirectory, "uishots.txt");
            if (!flag.isFile()) return;
            started = true;
            String set;
            try {
                String[] words = Files.readString(flag.toPath(), StandardCharsets.UTF_8).trim().split("\\s+");
                set = words[0];
                if (words.length > 1) world = words[1];
            } catch (IOException e) {
                LOG.error(P + "cannot read flag", e);
                finish(mc);
                return;
            }
            LOG.info(P + "start, scenario set '{}', world '{}'", set, world);
            plan(mc, set);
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
                if (++stuck > 20 * 120) {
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

    // ---- planning --------------------------------------------------------------------------------------------

    private static void plan(Minecraft mc, String set) {
        enterWorld(mc);
        switch (set) {
            case "m1" -> planM1(mc);
            default -> {
                LOG.error(P + "unknown scenario set '{}'", set);
                steps.add(new Step("unknown set", 0, () -> true, () -> {}));
            }
        }
    }

    private static void enterWorld(Minecraft mc) {
        until("title screen", () -> mc.gui.screen() instanceof TitleScreen && mc.level == null, () -> {});
        add("open world", 20, () -> {
            if (mc.getLevelSource().levelExists(world)) {
                LOG.info(P + "opening existing world");
                mc.createWorldOpenFlows().openWorld(world, () -> {});
            } else {
                LOG.info(P + "creating world");
                LevelSettings settings = new LevelSettings(world, GameType.CREATIVE, LevelSettings.DifficultySettings.DEFAULT, true, WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel(world, settings, new WorldOptions(1402L, false, false),
                        WorldPresets::createNormalWorldDimensions, new TitleScreen());
            }
        });
        until("in world", () -> mc.player != null && mc.level != null && mc.gui.screen() == null && ++worldTicks > 100 && mc.player.onGround(), () -> {
            base = mc.player.blockPosition();
            board = base.offset(2, 0, 0);
            LOG.info(P + "player at {}, board at {}", base, board);
            mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
        });
        cmd(mc, "difficulty peaceful", 10);
        cmd(mc, "time set day", 10);
    }

    private static void planM1(Minecraft mc) {
        // Scene: board, three guards, reputation 60 without the rank.
        add("scene", 0, () -> {
            command(mc, "setblock " + xyz(board) + " guardvillagersgarrison:garrison_board");
            command(mc, "kill @e[type=guardvillagers:guard]");
        });
        add("wait kill", 20, () -> {});
        add("summon", 0, () -> {
            for (int i = 0; i < 3; i++) command(mc, "summon guardvillagers:guard " + (board.getX() + 1 + i) + " " + base.getY() + " " + (base.getZ() + 3));
            command(mc, "garrison reputation set @s 60");
            command(mc, "garrison territory delete \"Northern Watch\"");
        });
        add("settle", 40, () -> {});
        openBoard(mc);
        shoot(mc, "hub-not-commander");
        add("close", 10, () -> mc.gui.setScreen(null));
        add("grant", 0, () -> {
            command(mc, "garrison commander grant @s");
        });
        add("create territory", 20, () -> ClientPacketDistributor.sendToServer(new BoardActionPayload(board, new BoardAction.CreateTerritory("Northern Watch"))));
        add("settle 2", 30, () -> {});
        openBoard(mc);
        shoot(mc, "hub-commander");
        for (String page : List.of("standing", "guards", "territories", "trust", "help")) {
            add("go " + page, 10, () -> click(mc, LANG + "board.menu." + page));
            if (page.equals("guards") || page.equals("territories")) {
                add("select in " + page, 10, () -> clickList(mc));
            }
            shoot(mc, page);
            add("back from " + page, 10, () -> click(mc, LANG + "back"));
        }
    }

    // ---- building blocks -------------------------------------------------------------------------------------

    private static void cmd(Minecraft mc, String command, int delay) {
        add("cmd " + command, delay, () -> command(mc, command));
    }

    private static void command(Minecraft mc, String command) {
        LOG.info(P + "/{}", command);
        mc.player.connection.sendCommand(command);
    }

    private static String xyz(BlockPos p) {
        return p.getX() + " " + p.getY() + " " + p.getZ();
    }

    private static void openBoard(Minecraft mc) {
        add("use board", 0, () -> {
            Vec3 at = Vec3.atCenterOf(board);
            mc.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, at);
            var result = mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(at, Direction.UP, board, false));
            LOG.info(P + "useItemOn -> {}", result);
        });
        until("board screen", () -> screenIs(mc, "BoardScreen"), () -> {});
    }

    private static boolean screenIs(Minecraft mc, String simpleName) {
        Screen s = mc.gui.screen();
        return s != null && s.getClass().getSimpleName().equals(simpleName);
    }

    /** Sets each size, waits for the layout, grabs {@code <name>-<w>x<h>-s<scale>.png}. */
    private static void shoot(Minecraft mc, String name) {
        for (int[] size : SIZES) {
            int w = size[0], h = size[1], scale = size[2];
            add("size " + w + "x" + h, 0, () -> mc.getWindow().setWindowed(w, h));
            until("size applied " + w, () -> mc.getWindow().getWidth() == w && mc.getWindow().getHeight() == h, () -> {});
            // The scale option is clamped to what the current window allows, so it is set after the size.
            add("scale " + name, 5, () -> {
                mc.options.guiScale().set(scale);
                mc.resizeGui();
                LOG.info(P + "scale option {} -> window scale {}, window {}x{}, framebuffer {}x{}", mc.options.guiScale().get(), mc.getWindow().getGuiScale(),
                        mc.getWindow().getWidth(), mc.getWindow().getHeight(), mc.gameRenderer.mainRenderTarget().width, mc.gameRenderer.mainRenderTarget().height);
            });
            add("layout " + name, 20, () -> mc.resizeGui());
            add("grab " + name, 10, () -> {
                String file = name + "-" + mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight() + "-s" + mc.getWindow().getGuiScale() + ".png";
                LOG.info(P + "grab {} (gui {}x{}) screen={}", file, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight(),
                        mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getSimpleName());
                Screenshot.grab(mc.gameDirectory, file, mc.gameRenderer.mainRenderTarget(), 1, msg -> LOG.info(P + "saved: {}", msg.getString()));
            });
            add("grabbed " + name, 10, () -> {});
        }
    }

    private static List<AbstractWidget> widgets(Screen screen) {
        List<AbstractWidget> out = new ArrayList<>();
        for (GuiEventListener child : screen.children()) if (child instanceof AbstractWidget w) out.add(w);
        return out;
    }

    /** The widget whose message is {@code wanted}; the screen rebuilds its widgets on every scroll, so look again each time. */
    private static AbstractWidget find(Screen screen, String wanted) {
        AbstractWidget found = null;
        for (AbstractWidget w : widgets(screen)) if (w.getMessage().getString().equals(wanted)) found = w;
        return found;
    }

    /** Clicks the widget whose message is the translation of {@code key}; scrolls the content first if it is hidden. */
    private static void click(Minecraft mc, String key) {
        Screen screen = mc.gui.screen();
        String wanted = Component.translatable(key).getString();
        AbstractWidget target = find(screen, wanted);
        if (target == null) throw new IllegalStateException("no widget '" + wanted + "' on " + screen.getClass().getSimpleName());
        for (int i = 0; i < 12 && !target.isVisible(); i++) {
            screen.mouseScrolled(screen.width / 2.0, screen.height / 2.0, 0, -1);
            screen = mc.gui.screen();
            target = find(screen, wanted);
        }
        if (!target.isVisible()) throw new IllegalStateException("widget '" + wanted + "' stays hidden");
        press(screen, target.getX() + target.getWidth() / 2.0, target.getY() + target.getHeight() / 2.0);
        LOG.info(P + "clicked '{}'", wanted);
    }

    /** Clicks the first row button of the page's list, if the page has one. */
    private static void clickList(Minecraft mc) {
        Screen screen = mc.gui.screen();
        for (AbstractWidget w : widgets(screen)) {
            if (w.getClass().getSimpleName().equals("RowButton") && w.isVisible()) {
                press(screen, w.getX() + w.getWidth() / 2.0, w.getY() + w.getHeight() / 2.0);
                LOG.info(P + "clicked first list row");
                return;
            }
        }
        LOG.info(P + "page has no list row to select");
    }

    private static void press(Screen screen, double x, double y) {
        MouseButtonEvent ev = new MouseButtonEvent(x, y, new MouseButtonInfo(1, 0));
        screen.mouseClicked(ev, false);
        screen.mouseReleased(ev);
    }
}
