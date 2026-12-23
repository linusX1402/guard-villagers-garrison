package io.github.linusx1402.garrison.gametest.client;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.gametest.TestRoutes;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.PlayerStanding;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.RectArea;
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
import java.util.UUID;
import java.util.function.UnaryOperator;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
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
    private static boolean structures;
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
                    dump(mc);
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
            dump(mc);
            finish(mc);
        }
    }

    /** What the open screen offers, for finding out why a step could not find its widget. */
    private static void dump(Minecraft mc) {
        Screen screen = mc.gui.screen();
        if (screen == null) {
            LOG.info(P + "dump: no screen open");
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (AbstractWidget w : widgets(screen)) {
            sb.append('[').append(w.getClass().getSimpleName()).append(w.isVisible() ? "" : " hidden").append(": ").append(w.getMessage().getString()).append("] ");
        }
        LOG.info(P + "dump: screen {} widgets {}", screen.getClass().getSimpleName(), sb);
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
        structures = set.equals("m4");
        enterWorld(mc);
        switch (set) {
            case "m1" -> planM1(mc);
            case "m2" -> planM2(mc);
            case "m2tail" -> planM2Tail(mc);
            case "m3" -> planM3(mc);
            case "m4" -> planM4(mc);
            case "m5" -> planM5(mc);
            case "m4small" -> {
                mapPage(mc, "territories-map-small", "Northern Watch", null, 10, new int[][] {{1280, 540, 3}, {1280, 480, 3}});
            }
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
                mc.createWorldOpenFlows().createFreshLevel(world, settings, new WorldOptions(1402L, structures, false),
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

    /**
     * M2 pages. Needs a world where the commander rank was never granted (the rank is permanent): pass a new world
     * name. Reputation, kills and a second known player are set on the integrated server from here (dev only), as there
     * is no command for kills and creative players earn nothing; everything the screens do goes through real payloads.
     */
    private static void planM2(Minecraft mc) {
        add("scene", 0, () -> {
            command(mc, "setblock " + xyz(board) + " guardvillagersgarrison:garrison_board");
            command(mc, "kill @e[type=guardvillagers:guard]");
        });
        add("wait kill", 20, () -> {});
        // Without the rank.
        page(mc, "guards-empty", "guards", null, null);
        page(mc, "territories-empty-norank", "territories", null, null);
        page(mc, "trust-empty-norank", "trust", null, null);
        standing(mc, 0, 0, false);
        page(mc, "standing-nothing", "standing", null, null);
        page(mc, "standing-tip-both", "standing", null, () -> hover(mc, LANG + "board.confirm"), 30);
        standing(mc, 120, 0, false);
        page(mc, "standing-reputation-only", "standing", null, null);
        standing(mc, 60, 3, false);
        page(mc, "standing-not-ready", "standing", null, null);
        standing(mc, 60, 25, false);
        page(mc, "standing-service-only", "standing", null, null);
        standing(mc, 120, 0, false);
        page(mc, "standing-tip-service", "standing", null, () -> hover(mc, LANG + "board.confirm"), 30);
        standing(mc, 60, 25, false);
        page(mc, "standing-tip-reputation", "standing", null, () -> hover(mc, LANG + "board.confirm"), 30);
        standing(mc, 120, 25, false);
        page(mc, "standing-ready", "standing", null, null);
        // Confirm for real, then the commander state.
        openBoard(mc);
        add("go standing", 10, () -> click(mc, LANG + "board.menu.standing"));
        add("confirm rank", 20, () -> click(mc, LANG + "board.confirm"));
        add("close", 10, () -> mc.gui.setScreen(null));
        page(mc, "standing-commander", "standing", null, null);
        page(mc, "territories-empty", "territories", null, null);
        page(mc, "trust-empty", "trust", null, null);
        // Territories.
        add("create territories", 0, () -> {
            ClientPacketDistributor.sendToServer(new BoardActionPayload(board, new BoardAction.CreateTerritory("Northern Watch")));
            ClientPacketDistributor.sendToServer(new BoardActionPayload(board, new BoardAction.CreateTerritory("Mill Quarter")));
        });
        add("settle territories", 30, () -> {});
        add("fill territory", 0, () -> onServer(mc, server -> {
            GarrisonData data = GarrisonData.get(server);
            var settlement = data.settlementAt(mc.level.dimension(), board).orElseThrow();
            for (var t : data.territoriesOf(settlement.id())) {
                if (!t.name().equals("Northern Watch")) continue;
                data.putTerritory(t.withAreas(List.of(
                                new AreaEntry(UUID.randomUUID(), RectArea.of(base.getX() - 8, base.getY() - 2, base.getZ() - 8, base.getX() + 8, base.getY() + 8, base.getZ() + 8)),
                                new AreaEntry(UUID.randomUUID(), RectArea.of(base.getX() + 12, base.getY() - 2, base.getZ() + 4, base.getX() + 20, base.getY() + 8, base.getZ() + 14))))
                        .withPosts(List.of(new Post(UUID.randomUUID(), base.offset(0, 0, 6))))
                        .withRoutes(TestRoutes.of(List.of(base.offset(-6, 0, -6), base.offset(6, 0, -6), base.offset(6, 0, 6)))));
            }
        }));
        add("settle fill", 20, () -> {});
        page(mc, "territories-filled", "territories", () -> clickList(mc), null);
        openBoard(mc);
        add("go territories", 10, () -> click(mc, LANG + "board.menu.territories"));
        add("select", 10, () -> clickList(mc));
        add("delete", 10, () -> click(mc, LANG + "board.delete"));
        shoot(mc, "territories-delete-confirm");
        add("close", 10, () -> mc.gui.setScreen(null));
        // Trust: a second known player, trusted through the real payload.
        add("second player", 0, () -> onServer(mc, server -> GarrisonData.get(server).recordName(UUID.nameUUIDFromBytes("uishots-alexandra".getBytes(StandardCharsets.UTF_8)), "Alexandra")));
        add("trust", 10, () -> ClientPacketDistributor.sendToServer(new BoardActionPayload(board, new BoardAction.AddTrust("Alexandra"))));
        add("settle trust", 20, () -> {});
        page(mc, "trust-filled", "trust", null, null);
        // Guards.
        add("summon", 0, () -> {
            for (int i = 0; i < 3; i++) command(mc, "summon guardvillagers:guard " + (board.getX() + 1 + i) + " " + base.getY() + " " + (base.getZ() + 3));
        });
        add("settle guards", 40, () -> {});
        page(mc, "guards-list", "guards", () -> clickList(mc), null);
        page(mc, "guards-orders-scrolled", "guards", () -> clickList(mc), () -> scroll(mc, 40));
        page(mc, "guards-assign", "guards", () -> clickList(mc), null, LANG + "guard.card.assign");
        page(mc, "guards-manage", "guards", () -> clickList(mc), null, LANG + "guard.card.rename");
        page(mc, "guards-release-confirm", "guards", () -> clickList(mc), null, LANG + "guard.card.release");
        // Help.
        page(mc, "help-top", "help", null, null);
        page(mc, "help-bottom", "help", null, () -> scroll(mc, 200));
        for (int notches : new int[] {4, 8, 12, 16, 20, 24, 28, 32}) page(mc, "help-scroll" + notches, "help", null, () -> scroll(mc, notches));
    }

    /** The end of m2 (guards release confirm, help scroll positions) for a world that already ran m2. */
    private static void planM2Tail(Minecraft mc) {
        add("scene", 0, () -> {
            command(mc, "setblock " + xyz(board) + " guardvillagersgarrison:garrison_board");
            command(mc, "kill @e[type=guardvillagers:guard]");
        });
        add("wait kill", 20, () -> {});
        add("summon", 0, () -> {
            for (int i = 0; i < 3; i++) command(mc, "summon guardvillagers:guard " + (board.getX() + 1 + i) + " " + base.getY() + " " + (base.getZ() + 3));
        });
        add("settle guards", 40, () -> {});
        page(mc, "guards-release-confirm", "guards", () -> clickList(mc), null, LANG + "guard.card.release");
        page(mc, "help-top", "help", null, null);
        page(mc, "help-bottom", "help", null, () -> scroll(mc, 200));
        for (int notches : new int[] {4, 8, 12, 16, 20, 24, 28, 32}) page(mc, "help-scroll" + notches, "help", null, () -> scroll(mc, notches));
    }

    /** A larger GUI than the two default sizes: 640x360 GUI px. */
    private static final int[][] WIDE = {{640, 480, 2}, {1280, 720, 3}, {1920, 1080, 3}};

    private static final String GUARD = "guardvillagers:guard";

    /**
     * M3: recent activity, the guard orders screen (sneak + right-click on a guard) and the reworked guard panel. Needs
     * a pristine world (pass a new name): the first part runs without the rank and without log entries.
     *
     * <p>Log entries come from real gameplay in survival mode: the player attacks entities with
     * {@code MultiPlayerGameMode.attack}. The only dev hook is the zombie: {@code /summon} marks mobs as unearned (no
     * reward), so the zombies are created on the integrated server without a spawn reason and then killed by the player.
     */
    private static void planM3(Minecraft mc) {
        add("scene", 0, () -> {
            command(mc, "setblock " + xyz(board) + " guardvillagersgarrison:garrison_board");
            command(mc, "kill @e[type=" + GUARD + "]");
            command(mc, "kill @e[type=minecraft:villager]");
        });
        add("wait kill", 20, () -> {});
        // 1. No entries yet.
        page(mc, "hub-activity-empty", "home", null, null);
        page(mc, "standing-activity-empty", "standing", null, null);
        // 2. Own recruit without the rank: only the simple orders.
        cmd(mc, "gamemode survival", 10);
        cmd(mc, "item replace entity @s weapon.mainhand with minecraft:iron_sword", 5);
        add("summon recruit", 0, () -> command(mc, "summon minecraft:villager ~ ~ ~2 {NoAI:1b,Silent:1b,VillagerData:{profession:\"minecraft:none\",type:\"minecraft:plains\",level:1}}"));
        add("settle recruit", 20, () -> {});
        add("recruit", 0, () -> {
            Entity v = nearest(mc, "minecraft:villager");
            if (v == null) throw new IllegalStateException("no villager to recruit");
            mc.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, v.getEyePosition());
            LOG.info(P + "interact villager -> {}", mc.gameMode.interact(mc.player, v, new EntityHitResult(v), InteractionHand.MAIN_HAND));
        });
        add("settle conversion", 60, () -> LOG.info(P + "guard present: {}", nearest(mc, GUARD) != null));
        add("recruit fallback", 0, () -> {
            if (mc.gui.screen() != null) mc.gui.setScreen(null);
            if (nearest(mc, GUARD) != null) return;
            LOG.info(P + "conversion did not happen; fallback: guard with the player as commander set on the server");
            command(mc, "summon guardvillagers:guard ~ ~ ~2 {NoAI:1b}");
            onServer(mc, server -> server.execute(() -> {}));
        });
        add("settle fallback", 30, () -> onServer(mc, server -> {
            var sp = server.getPlayerList().getPlayer(mc.player.getUUID());
            for (var g : sp.level().getEntitiesOfClass(tallestegg.guardvillagers.common.entities.Guard.class, sp.getBoundingBox().inflate(8))) {
                var duty = g.getData(io.github.linusx1402.garrison.registry.ModAttachments.GUARD_DUTY);
                g.setData(io.github.linusx1402.garrison.registry.ModAttachments.GUARD_DUTY, duty.withCommander(java.util.Optional.of(sp.getUUID())));
            }
        }));
        add("settle commander", 20, () -> {});
        cmd(mc, "item replace entity @s weapon.mainhand with minecraft:air", 10);
        orders(mc, "orders-simple-only", null, SIZES);
        add("remove recruit", 0, () -> command(mc, "kill @e[type=" + GUARD + "]"));
        add("settle remove", 20, () -> {});
        // 3. Activity: two kills, a villager killed, a villager hurt three times, a guard killed, a kill.
        cmd(mc, "difficulty easy", 5);
        cmd(mc, "time set midnight", 5);
        cmd(mc, "item replace entity @s weapon.mainhand with minecraft:netherite_sword", 40);
        for (int i = 0; i < 2; i++) {
            spawnZombie(mc);
            hits(mc, "minecraft:zombie", 4);
        }
        spawnTarget(mc, "minecraft:villager");
        hits(mc, "minecraft:villager", 4);
        cmd(mc, "item replace entity @s weapon.mainhand with minecraft:air", 30);
        spawnTarget(mc, "minecraft:villager");
        hits(mc, "minecraft:villager", 3);
        add("remove villager", 0, () -> command(mc, "kill @e[type=minecraft:villager]"));
        cmd(mc, "item replace entity @s weapon.mainhand with minecraft:netherite_sword", 40);
        spawnTarget(mc, GUARD);
        hits(mc, GUARD, 5);
        spawnZombie(mc);
        hits(mc, "minecraft:zombie", 4);
        cmd(mc, "item replace entity @s weapon.mainhand with minecraft:air", 10);
        cmd(mc, "gamemode creative", 10);
        cmd(mc, "difficulty peaceful", 10);
        cmd(mc, "time set day", 10);
        add("log done", 20, () -> command(mc, "kill @e[type=minecraft:zombie]"));
        page(mc, "hub-with-activity", "home", null, null);
        page(mc, "standing-with-activity", "standing", null, null);
        page(mc, "standing-with-activity-bottom", "standing", null, () -> scroll(mc, 60));
        // 4. The rank, territories and guards.
        add("grant", 0, () -> command(mc, "garrison commander grant @s"));
        add("settle grant", 20, () -> {});
        add("create territories", 0, () -> {
            for (String name : List.of("Northern Watch", "Mill Quarter", "Harbour Gate", "Old Quarry", "East Orchard", "Grain Fields", "Market Square"))
                ClientPacketDistributor.sendToServer(new BoardActionPayload(board, new BoardAction.CreateTerritory(name)));
        });
        add("settle territories", 40, () -> {});
        add("fill territory", 0, () -> onServer(mc, server -> {
            GarrisonData data = GarrisonData.get(server);
            var settlement = data.settlementAt(mc.level.dimension(), board).orElseThrow();
            for (var t : data.territoriesOf(settlement.id())) {
                if (!t.name().equals("Northern Watch")) continue;
                data.putTerritory(t.withAreas(List.of(
                                new AreaEntry(UUID.randomUUID(), RectArea.of(base.getX() - 8, base.getY() - 2, base.getZ() - 8, base.getX() + 8, base.getY() + 8, base.getZ() + 8))))
                        .withPosts(List.of(new Post(UUID.randomUUID(), base.offset(0, 0, 6)), new Post(UUID.randomUUID(), base.offset(5, 0, 6))))
                        .withRoutes(TestRoutes.of(List.of(base.offset(-6, 0, -6), base.offset(6, 0, -6), base.offset(6, 0, 6)))));
            }
        }));
        add("settle fill", 20, () -> {});
        add("summon guards", 0, () -> {
            for (int i = 0; i < 3; i++) command(mc, "summon guardvillagers:guard ~" + (i - 1) + " ~ ~3 {NoAI:1b}");
        });
        add("settle guards", 40, () -> {});
        page(mc, "board-guards-detail", "guards", () -> clickList(mc), null);
        page(mc, "board-guards-assign", "guards", () -> clickList(mc), null, LANG + "guard.card.assign");
        page(mc, "board-guards-assign-bottom", "guards", () -> clickList(mc), () -> scroll(mc, 60), LANG + "guard.card.assign");
        orders(mc, "orders-main", null, WIDE);
        orders(mc, "orders-assign", null, WIDE, LANG + "guard.card.assign");
        orders(mc, "orders-assign-bottom", () -> scroll(mc, 60), SIZES, LANG + "guard.card.assign");
        orders(mc, "orders-manage-rename", null, SIZES, LANG + "guard.card.rename");
        orders(mc, "orders-release-confirm", null, SIZES, LANG + "guard.card.release");
        // 5. Trust with the widest possible name.
        add("second player", 0, () -> onServer(mc, server -> GarrisonData.get(server).recordName(UUID.nameUUIDFromBytes("uishots-wide".getBytes(StandardCharsets.UTF_8)), "WWWWWWWWWWWWWWWW")));
        add("trust", 10, () -> ClientPacketDistributor.sendToServer(new BoardActionPayload(board, new BoardAction.AddTrust("WWWWWWWWWWWWWWWW"))));
        add("settle trust", 20, () -> {});
        page(mc, "trust-long-name", "trust", null, null);
    }

    // ---- m5: the 3D guard preview -------------------------------------------------------------------------------

    /** Guard Orders sizes of M5. */
    private static final int[][] M5_ORDERS = {{640, 480, 2}, {1280, 720, 2}, {1280, 720, 3}};
    /** The board detail shows the preview only from 300 GUI px height: also 1280x720 s2 and 1920x1080 s3; 640x480 s2 confirms the hidden layout. */
    private static final int[][] M5_BOARD = {{640, 480, 2}, {1280, 720, 2}, {1280, 720, 3}, {1920, 1080, 3}};
    private static final String[] M5_GEAR = {"head iron_helmet", "chest diamond_chestplate", "legs iron_leggings", "feet diamond_boots",
            "weapon.mainhand iron_sword", "weapon.offhand shield"};
    private static int farGuardId = -1;

    /** Replaces all guards by one (no AI) 3 blocks south of the player: with the full kit, or with every gear slot emptied (a fresh guard spawns with a default leather kit). */
    private static void m5Guard(Minecraft mc, boolean armed) {
        add("kill guards", 0, () -> command(mc, "kill @e[type=" + GUARD + "]"));
        add("settle kill", 20, () -> {});
        add("summon guard", 0, () -> command(mc, "summon " + GUARD + " ~ ~ ~3 {NoAI:1b,Silent:1b,PersistenceRequired:1b}"));
        add("settle guard", 30, () -> {});
        String[] kit = armed ? M5_GEAR : new String[] {"head air", "chest air", "legs air", "feet air", "weapon.mainhand air", "weapon.offhand air"};
        for (String g : kit) {
            String[] p = g.split(" ");
            String slot = p[0].contains(".") ? p[0] : "armor." + p[0];
            add("equip " + p[0], 3, () -> command(mc, "item replace entity @e[type=" + GUARD + ",limit=1,sort=nearest] " + slot + " with minecraft:" + p[1]));
        }
        add("settle gear", 30, () -> {});
    }

    /** M5: the preview in Guard Orders and on the Board Guards page; armoured, bare, far away, idle motion. Needs a pristine world. */
    private static void planM5(Minecraft mc) {
        add("scene", 0, () -> {
            command(mc, "setblock " + xyz(board) + " guardvillagersgarrison:garrison_board");
            command(mc, "kill @e[type=minecraft:villager]");
        });
        add("settle scene", 20, () -> {});
        cmd(mc, "garrison commander grant @s", 20);
        add("territory", 0, () -> ClientPacketDistributor.sendToServer(new BoardActionPayload(board, new BoardAction.CreateTerritory("Northern Watch"))));
        add("settle territory", 30, () -> {});
        // 1. Armoured guard: orders, board (selected, near).
        m5Guard(mc, true);
        orders(mc, "m5-orders-armoured", null, M5_ORDERS);
        m5Board(mc, "m5-board-armoured-near", null);
        // 2. Idle motion: the same orders screen shot twice, a while apart.
        add("sneak motion", 15, () -> mc.options.keyShift.setDown(true));
        add("interact motion", 0, () -> {
            Entity g = nearest(mc, GUARD);
            if (g == null) throw new IllegalStateException("no guard near the player");
            mc.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, g.getEyePosition());
            mc.gameMode.interact(mc.player, g, new EntityHitResult(g), InteractionHand.MAIN_HAND);
        });
        until("orders screen motion", () -> screenIs(mc, "GuardOrdersScreen"), () -> mc.options.keyShift.setDown(false));
        int[][] one = {{1280, 720, 2}};
        shoot(mc, "m5-motion-a", () -> LOG.info(P + "motion a at game time {}", mc.level.getGameTime()), 10, one);
        add("wait motion", 30, () -> {});
        shoot(mc, "m5-motion-b", () -> LOG.info(P + "motion b at game time {}", mc.level.getGameTime()), 10, one);
        add("close motion", 10, () -> mc.gui.setScreen(null));
        // 3. Bare guard.
        m5Guard(mc, false);
        orders(mc, "m5-orders-bare", null, M5_ORDERS);
        m5Board(mc, "m5-board-bare-near", null);
        // 4. Far guard: armoured, selected on the board, then moved 50 blocks away (render distance 2): not loaded on the client.
        m5Guard(mc, true);
        m5Board(mc, "m5-board-far", () -> {
            Entity g = nearest(mc, GUARD);
            farGuardId = g == null ? -1 : g.getId();
            mc.options.renderDistance().set(2);
            command(mc, "tp @e[type=" + GUARD + ",limit=1,sort=nearest] ~50 ~ ~");
        });
        add("far check", 0, () -> LOG.info(P + "far: guard {} loaded on the client: {}", farGuardId, mc.level.getEntity(farGuardId) != null));
    }

    /** Board Guards page with the first guard selected; {@code afterSelect} runs once, then it waits 80 ticks (chunks unload). Shoots M5_BOARD. */
    private static void m5Board(Minecraft mc, String shot, Runnable afterSelect) {
        openBoard(mc);
        add("go guards", 10, () -> click(mc, LANG + "board.menu.guards"));
        until("rows of " + shot, () -> hasRow(mc), () -> {});
        add("select in " + shot, 10, () -> clickList(mc));
        if (afterSelect != null) add("after select " + shot, 80, afterSelect);
        shoot(mc, shot, null, 10, M5_BOARD);
        add("close", 10, () -> mc.gui.setScreen(null));
    }

    // ---- m4: the territory map ---------------------------------------------------------------------------------

    /** The sizes at which the map shows: the two standard ones plus 1280x720 at scale 2 (GUI 640x360), where it fits. */
    private static final int[][] MAP_SIZES = {{640, 480, 2}, {1280, 720, 3}, {1280, 720, 2}};

    private static BlockPos village;
    private static BlockPos centre = BlockPos.ZERO;

    /**
     * M4: the read-only territory map. Needs a pristine world (pass a new name). The player is teleported to the
     * nearest village (found on the integrated server with the same lookup as {@code /locate}), the board is placed
     * there. Territories are created by the real payload; their areas, posts and patrol are put in on the server
     * (as in m2/m3, there is no command that writes a patrol of several points).
     */
    private static void planM4(Minecraft mc) {
        add("locate village", 0, () -> onServer(mc, server -> {
            var level = server.overworld();
            var found = level.findNearestMapStructure(net.minecraft.tags.StructureTags.VILLAGE, BlockPos.ZERO, 100, false);
            if (found == null) throw new IllegalStateException("no village within 100 chunks");
            int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, found.getX(), found.getZ());
            village = new BlockPos(found.getX(), y, found.getZ());
            LOG.info(P + "village at {}", village);
        }));
        until("village found", () -> village != null, () -> command(mc, "tp @s " + village.getX() + " 200 " + village.getZ()));
        add("settle tp", 100, () -> {});
        until("landed", () -> mc.player.onGround() && mc.level.hasChunk(mc.player.blockPosition().getX() >> 4, mc.player.blockPosition().getZ() >> 4), () -> {
            base = mc.player.blockPosition();
            board = base.offset(2, 0, 0);
            LOG.info(P + "at the village: player {}, board {}", base, board);
        });
        add("scene", 0, () -> {
            command(mc, "setblock " + xyz(board) + " guardvillagersgarrison:garrison_board");
            command(mc, "kill @e[type=" + GUARD + "]");
            command(mc, "garrison commander grant @s");
        });
        add("settle scene", 30, () -> {});
        // Hub unchanged, no territory yet (this also registers the settlement).
        page(mc, "hub", "home", null, null);
        add("create north", 0, () -> ClientPacketDistributor.sendToServer(new BoardActionPayload(board, new BoardAction.CreateTerritory("Northern Watch"))));
        add("settle north", 30, () -> {});
        add("fill north", 0, () -> onServer(mc, server -> {
            GarrisonData data = GarrisonData.get(server);
            var settlement = data.settlementAt(mc.level.dimension(), board).orElseThrow();
            centre = settlement.center();
            LOG.info(P + "settlement centre {}", centre);
            int cx = centre.getX(), cz = centre.getZ(), y = base.getY();
            for (var t : data.territoriesOf(settlement.id())) {
                if (!t.name().equals("Northern Watch")) continue;
                data.putTerritory(t.withAreas(List.of(
                                new AreaEntry(UUID.randomUUID(), RectArea.of(cx - 30, y - 10, cz - 25, cx - 5, y + 20, cz)),
                                new AreaEntry(UUID.randomUUID(), CircleArea.of(cx + 25, cz + 20, 14, y - 10, y + 20))))
                        .withPosts(List.of(new Post(UUID.randomUUID(), new BlockPos(cx - 18, y, cz - 12)), new Post(UUID.randomUUID(), new BlockPos(cx + 25, y, cz + 20))))
                        .withRoutes(TestRoutes.of(List.of(new BlockPos(cx - 28, y, cz - 22), new BlockPos(cx - 6, y, cz - 22), new BlockPos(cx - 6, y, cz - 2), new BlockPos(cx - 28, y, cz - 2)))));
            }
        }));
        add("settle fill north", 30, () -> {});
        mapPage(mc, "territories-map-village", "Northern Watch", null, 10, MAP_SIZES);
        mapPage(mc, "territories-map-narrow", "Northern Watch", null, 10, new int[][] {{640, 480, 2}});
        mapPage(mc, "territories-map-small", "Northern Watch", null, 10, new int[][] {{1280, 720, 4}});
        // Territory 2 and 3 (3 runs off the east edge of the 192-block square).
        add("create others", 0, () -> {
            ClientPacketDistributor.sendToServer(new BoardActionPayload(board, new BoardAction.CreateTerritory("Mill Quarter")));
            ClientPacketDistributor.sendToServer(new BoardActionPayload(board, new BoardAction.CreateTerritory("East Fields")));
        });
        add("settle others", 30, () -> {});
        add("fill others", 0, () -> onServer(mc, server -> {
            GarrisonData data = GarrisonData.get(server);
            var settlement = data.settlementAt(mc.level.dimension(), board).orElseThrow();
            int cx = centre.getX(), cz = centre.getZ(), y = base.getY();
            for (var t : data.territoriesOf(settlement.id())) {
                if (t.name().equals("Mill Quarter")) {
                    data.putTerritory(t.withAreas(List.of(new AreaEntry(UUID.randomUUID(), RectArea.of(cx + 10, y - 10, cz - 50, cx + 45, y + 20, cz - 20))))
                            .withPosts(List.of(new Post(UUID.randomUUID(), new BlockPos(cx + 30, y, cz - 35))))
                            .withRoutes(TestRoutes.of(List.of(new BlockPos(cx + 14, y, cz - 46), new BlockPos(cx + 41, y, cz - 24)))));
                } else if (t.name().equals("East Fields")) {
                    data.putTerritory(t.withAreas(List.of(new AreaEntry(UUID.randomUUID(), RectArea.of(cx + 70, y - 10, cz - 10, cx + 130, y + 20, cz + 30))))
                            .withPosts(List.of(new Post(UUID.randomUUID(), new BlockPos(cx + 85, y, cz + 5))))
                            .withRoutes(TestRoutes.of(List.of(new BlockPos(cx + 80, y, cz), new BlockPos(cx + 120, y, cz + 10)))));
                }
            }
        }));
        add("settle fill others", 30, () -> {});
        mapPage(mc, "territories-map-two-territories", "Northern Watch", null, 10, MAP_SIZES);
        mapPage(mc, "territories-map-second-selected", "Mill Quarter", null, 10, MAP_SIZES);
        mapPage(mc, "territories-map-clipped", "East Fields", null, 10, MAP_SIZES);
        // Tooltips on the 640x360 GUI: a post, a patrol point, an area, another territory's area.
        mapPage(mc, "territories-map-tip-post", "Northern Watch", () -> hoverMap(mc, centre.getX() - 18, centre.getZ() - 12), 30, new int[][] {{1280, 720, 2}});
        mapPage(mc, "territories-map-tip-patrol", "Northern Watch", () -> hoverMap(mc, centre.getX() - 6, centre.getZ() - 22), 30, new int[][] {{1280, 720, 2}});
        mapPage(mc, "territories-map-tip-area", "Northern Watch", () -> hoverMap(mc, centre.getX() + 18, centre.getZ() + 20), 30, new int[][] {{1280, 720, 2}});
        mapPage(mc, "territories-map-tip-other", "Northern Watch", () -> hoverMap(mc, centre.getX() + 40, centre.getZ() - 30), 30, new int[][] {{1280, 720, 2}});
        // The red confirm.
        openBoard(mc);
        add("go territories", 10, () -> click(mc, LANG + "board.menu.territories"));
        until("rows delete", () -> hasRow(mc), () -> {});
        add("select for delete", 10, () -> clickRow(mc, "Northern Watch"));
        add("delete", 10, () -> click(mc, LANG + "board.delete"));
        shoot(mc, "territories-delete-confirm", null, 10, MAP_SIZES);
        add("close delete", 10, () -> mc.gui.setScreen(null));
        // Edge: render distance 2, so most of the square is outside the client's chunks.
        add("render distance 2", 0, () -> mc.options.renderDistance().set(2));
        add("settle chunks", 120, () -> {});
        mapPage(mc, "territories-map-edge", "Northern Watch", null, 10, MAP_SIZES);
        add("render distance back", 0, () -> mc.options.renderDistance().set(12));
        add("settle back", 60, () -> {});
    }

    /** Opens the board, goes to Territories, selects the territory by name, scrolls the details down to the map, shoots at the sizes, closes. */
    private static void mapPage(Minecraft mc, String shot, String territory, Runnable prep, int prepWait, int[][] sizes) {
        openBoard(mc);
        add("go territories", 10, () -> click(mc, LANG + "board.menu.territories"));
        until("rows of " + shot, () -> hasRow(mc), () -> {});
        add("select " + territory, 10, () -> clickRow(mc, territory));
        shoot(mc, shot, () -> scrollToMap(mc), prepWait, sizes, prep);
        add("close", 10, () -> mc.gui.setScreen(null));
    }

    /** Clicks the list row whose text contains the name. */
    private static void clickRow(Minecraft mc, String name) {
        Screen screen = mc.gui.screen();
        for (AbstractWidget w : widgets(screen)) {
            if (w.getClass().getSimpleName().equals("RowButton") && w.isVisible() && w.getMessage().getString().contains(name)) {
                press(screen, w.getX() + w.getWidth() / 2.0, w.getY() + w.getHeight() / 2.0);
                LOG.info(P + "clicked row '{}'", name);
                return;
            }
        }
        dump(mc);
        throw new IllegalStateException("no row '" + name + "'");
    }

    /** Moves the mouse onto a world column of the map (the widget reports where it drew it, whatever the zoom). */
    private static void hoverMap(Minecraft mc, int worldX, int worldZ) {
        Screen screen = mc.gui.screen();
        AbstractWidget map = null;
        for (AbstractWidget w : widgets(screen)) if (w.getClass().getSimpleName().equals("TerritoryMapWidget")) map = w;
        if (map == null) throw new IllegalStateException("no map widget on the page");
        int size = map.getWidth();
        int[] at = ((io.github.linusx1402.garrison.client.screen.map.TerritoryMapWidget) map).screenOf(worldX + 0.5, worldZ + 0.5);
        if (at == null) throw new IllegalStateException("the map has not been drawn yet");
        double gx = at[0];
        double gz = at[1];
        double guiScale = mc.getWindow().getGuiScale();
        try {
            for (String name : new String[] {"xpos", "ypos"}) {
                var f = mc.mouseHandler.getClass().getDeclaredField(name);
                f.setAccessible(true);
                f.setDouble(mc.mouseHandler, (name.equals("xpos") ? gx : gz) * guiScale);
            }
            screen.mouseMoved(gx, gz);
            LOG.info(P + "hover map block {},{} at gui {},{} (map {}px)", worldX, worldZ, gx, gz, size);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot move the mouse", e);
        }
    }

    private static Entity nearest(Minecraft mc, String typeId) {
        Entity best = null;
        for (Entity e : mc.level.getEntitiesOfClass(Entity.class, mc.player.getBoundingBox().inflate(8), x -> x.isAlive() && x != mc.player
                && net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(x.getType()).toString().equals(typeId))) {
            if (best == null || e.distanceToSqr(mc.player) < best.distanceToSqr(mc.player)) best = e;
        }
        return best;
    }

    /** A target two blocks in front of the player (south), without AI so it stays in reach. */
    private static void spawnTarget(Minecraft mc, String typeId) {
        add("spawn " + typeId, 0, () -> command(mc, "summon " + typeId + " ~ ~ ~2 {NoAI:1b,Silent:1b}"));
        add("settle " + typeId, 20, () -> {});
    }

    /** A zombie that counts as earned: created on the integrated server without a spawn reason (a summon command marks it unearned). */
    private static void spawnZombie(Minecraft mc) {
        add("spawn zombie", 0, () -> onServer(mc, server -> {
            var player = server.getPlayerList().getPlayer(mc.player.getUUID());
            var level = player.level();
            var zombie = net.minecraft.world.entity.EntityTypes.ZOMBIE.create(level, net.minecraft.world.entity.EntitySpawnReason.NATURAL);
            zombie.setPos(player.getX(), player.getY(), player.getZ() + 2);
            zombie.setNoAi(true);
            zombie.setPersistenceRequired();
            level.addFreshEntity(zombie);
        }));
        add("settle zombie", 20, () -> {});
    }

    /** Attacks the nearest entity of the type with the real client call; one swing per 20 ticks, skipped once it is gone. */
    private static void hits(Minecraft mc, String typeId, int swings) {
        for (int i = 0; i < swings; i++) {
            add("hit " + typeId, 20, () -> {
                Entity e = nearest(mc, typeId);
                if (e == null) return;
                mc.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, e.getEyePosition());
                mc.gameMode.attack(mc.player, e);
            });
        }
        add("after hits", 20, () -> {});
    }

    /**
     * Sneak + right-click on the nearest guard with an empty hand, as a player does: the shift key is held, the
     * server sees the sneaking input, then {@code MultiPlayerGameMode.interact} opens the orders view. Shoots, closes.
     */
    private static void orders(Minecraft mc, String shot, Runnable prep, int[][] sizes, String... tabKeys) {
        add("sneak", 15, () -> mc.options.keyShift.setDown(true));
        add("interact guard", 0, () -> {
            Entity g = nearest(mc, GUARD);
            if (g == null) throw new IllegalStateException("no guard near the player");
            mc.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, g.getEyePosition());
            LOG.info(P + "interact guard (sneaking {}) -> {}", mc.player.isShiftKeyDown(), mc.gameMode.interact(mc.player, g, new EntityHitResult(g), InteractionHand.MAIN_HAND));
        });
        until("orders screen", () -> screenIs(mc, "GuardOrdersScreen"), () -> mc.options.keyShift.setDown(false));
        for (String tab : tabKeys) {
            until("widget " + tab, () -> present(mc, tab), () -> {});
            add("tab " + tab, 10, () -> click(mc, tab));
        }
        shoot(mc, shot, prep, 10, sizes);
        add("close orders", 10, () -> mc.gui.setScreen(null));
    }

    private static void standing(Minecraft mc, double reputation, int kills, boolean raid) {
        add("standing " + reputation + "/" + kills, 20, () -> onServer(mc, server -> {
            UnaryOperator<PlayerStanding> change = s -> s.withReputation(reputation).withDefenceKills(kills).withRaidWon(raid);
            GarrisonData.get(server).updateStanding(mc.player.getUUID(), change);
        }));
    }

    private static void onServer(Minecraft mc, java.util.function.Consumer<net.minecraft.server.MinecraftServer> work) {
        var server = mc.getSingleplayerServer();
        server.execute(() -> work.accept(server));
    }

    /** Opens the board, goes to a page, optionally selects/clicks tabs, shoots, closes. */
    private static void page(Minecraft mc, String shot, String page, Runnable select, Runnable prep, String... tabKeys) {
        page(mc, shot, page, select, prep, 10, tabKeys);
    }

    /** As above; {@code prepWait} ticks pass between {@code prep} and the grab (a tooltip needs 10+). */
    private static void page(Minecraft mc, String shot, String page, Runnable select, Runnable prep, int prepWait, String... tabKeys) {
        openBoard(mc);
        if (!page.equals("home")) add("go " + page, 10, () -> click(mc, LANG + "board.menu." + page));
        // The snapshot reaches the client a moment after the screen opens; a list or card that is not there yet used to
        // make the m2 run select nothing and then fail on the next widget (the "stops after guards-orders-scrolled" bug).
        if (select != null) {
            until("rows of " + shot, () -> hasRow(mc), () -> {});
            add("select in " + shot, 10, select);
        }
        for (String tab : tabKeys) {
            until("widget " + tab, () -> present(mc, tab), () -> {});
            add("tab " + tab, 10, () -> click(mc, tab));
        }
        shoot(mc, shot, prep, prepWait);
        add("close", 10, () -> mc.gui.setScreen(null));
    }

    /** Moves the game's idea of the mouse onto the widget (scrolling it into view first), so its tooltip shows. */
    private static void hover(Minecraft mc, String key) {
        Screen screen = mc.gui.screen();
        String wanted = Component.translatable(key).getString();
        AbstractWidget target = find(screen, wanted);
        if (target == null) throw new IllegalStateException("no widget '" + wanted + "' on " + screen.getClass().getSimpleName());
        for (int i = 0; i < 12 && !target.isVisible(); i++) {
            screen.mouseScrolled(screen.width / 2.0, screen.height / 2.0, 0, -1);
            screen = mc.gui.screen();
            target = find(screen, wanted);
        }
        double scale = mc.getWindow().getGuiScale();
        double x = (target.getX() + target.getWidth() / 2.0) * scale;
        double y = (target.getY() + target.getHeight() / 2.0) * scale;
        try {
            for (String name : new String[] {"xpos", "ypos"}) {
                var f = mc.mouseHandler.getClass().getDeclaredField(name);
                f.setAccessible(true);
                f.setDouble(mc.mouseHandler, name.equals("xpos") ? x : y);
            }
            screen.mouseMoved(x / scale, y / scale);
            LOG.info(P + "hover '{}' at {},{}", wanted, x, y);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot move the mouse", e);
        }
    }

    /** Scrolls the content one notch at a time until the map widget is visible (it only shows when it fits whole), at most 20. */
    private static void scrollToMap(Minecraft mc) {
        Screen screen = mc.gui.screen();
        for (int i = 0; i < 20; i++) {
            boolean shown = false;
            for (AbstractWidget w : widgets(screen)) {
                if (w.getClass().getSimpleName().equals("TerritoryMapWidget") && w.isVisible()) shown = true;
            }
            if (shown) {
                LOG.info(P + "map visible after {} notches", i);
                return;
            }
            screen.mouseScrolled(screen.width / 2.0, screen.height / 2.0, 0, -1);
            screen = mc.gui.screen();
        }
        throw new IllegalStateException("the map never became visible");
    }

    private static void scroll(Minecraft mc, int notches) {
        Screen screen = mc.gui.screen();
        for (int i = 0; i < notches; i++) {
            screen.mouseScrolled(screen.width / 2.0, screen.height / 2.0, 0, -1);
            screen = mc.gui.screen();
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
        shoot(mc, name, null);
    }

    /** As {@link #shoot(Minecraft, String)}; {@code prep} runs after the layout of each size, before the grab. */
    private static void shoot(Minecraft mc, String name, Runnable prep) {
        shoot(mc, name, prep, 10);
    }

    private static void shoot(Minecraft mc, String name, Runnable prep, int prepWait) {
        shoot(mc, name, prep, prepWait, SIZES);
    }

    /** As above, for the given sizes ({window width, window height, GUI scale}). */
    private static void shoot(Minecraft mc, String name, Runnable prep, int prepWait, int[][] sizes) {
        shoot(mc, name, prep, prepWait, sizes, null);
    }

    /** As above; {@code after} runs one frame-wait after {@code prep} (for what needs the layout that prep caused to be drawn). */
    private static void shoot(Minecraft mc, String name, Runnable prep, int prepWait, int[][] sizes, Runnable after) {
        for (int[] size : sizes) {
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
            if (prep != null) add("prep " + name, prepWait, prep);
            if (after != null) add("after " + name, prepWait, after);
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

    /** As {@link #click}, but does nothing when the widget is absent (a state that survives the next size). */
    private static void clickIfPresent(Minecraft mc, String key) {
        if (find(mc.gui.screen(), Component.translatable(key).getString()) != null) click(mc, key);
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

    private static boolean hasRow(Minecraft mc) {
        Screen screen = mc.gui.screen();
        if (screen == null) return false;
        for (AbstractWidget w : widgets(screen)) if (w.getClass().getSimpleName().equals("RowButton") && w.isVisible()) return true;
        return false;
    }

    private static boolean present(Minecraft mc, String key) {
        Screen screen = mc.gui.screen();
        return screen != null && find(screen, Component.translatable(key).getString()) != null;
    }

    private static void press(Screen screen, double x, double y) {
        MouseButtonEvent ev = new MouseButtonEvent(x, y, new MouseButtonInfo(1, 0));
        screen.mouseClicked(ev, false);
        screen.mouseReleased(ev);
    }
}
