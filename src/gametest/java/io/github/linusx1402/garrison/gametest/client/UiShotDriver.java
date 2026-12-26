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
import io.github.linusx1402.garrison.client.orders.OrdersClient;
import io.github.linusx1402.garrison.client.orders.OrdersMode;
import io.github.linusx1402.garrison.client.orders.StandableCache;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.registry.ModItems;
import java.util.Map;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import tallestegg.guardvillagers.common.entities.Guard;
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
    static final Logger LOG = LogUtils.getLogger();
    static final String P = "[uishots] ";
        private static final String LANG = "screen." + GarrisonMod.MOD_ID + ".";
    /** Window size (physical px), GUI scale: 320x240 and 426x240 GUI px. */
    static final int[][] SIZES = {{640, 480, 2}, {1280, 720, 3}};

    static int[][] defaultSizes = SIZES;
    static final Deque<Step> steps = new ArrayDeque<>();
    private static boolean started;
    private static boolean finished;
    private static int wait;
    private static int worldTicks;
    private static int stuck;
    private static File flag;
    /** World to use: the second word of the flag file, default {@code uishots}. A scenario that needs a pristine world (no rank yet) names a new one. */
    static String world = "uishots";
    private static boolean structures;
    /** A superflat world instead of the normal one (set mnt2f). */
    private static boolean flat;
    static BlockPos board = BlockPos.ZERO;
    static BlockPos base = BlockPos.ZERO;

    private UiShotDriver() {}

    /** One unit of work; {@code ready} is polled every tick (with a timeout) before {@code run} fires. */
    private record Step(String name, int delay, BooleanSupplier ready, Runnable run) {}

    static void add(String name, int delay, Runnable run) {
        steps.add(new Step(name, delay, () -> true, run));
    }

    static void until(String name, BooleanSupplier ready, Runnable run) {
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
                List<String> named = new ArrayList<>();
                for (int i = 2; i < words.length; i++) {
                    if (words[i].equals("sizes=fix")) {
                        fixSizes = true;
                    } else if (words[i].startsWith("base=")) {
                        String[] xyz = words[i].substring(5).split(",");
                        baseOverride = new BlockPos(Integer.parseInt(xyz[0]), Integer.parseInt(xyz[1]), Integer.parseInt(xyz[2]));
                    } else {
                        named.add(words[i]);
                    }
                }
                parts = named.toArray(new String[0]);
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
                    if (keepGoing) {
                        steps.poll();
                        stuck = 0;
                    } else finish(mc);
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
            if (!keepGoing) finish(mc);
        }
    }

    /** A set that sets this logs a failed step and goes on with the next one, so one bad step does not lose the session. */
    static boolean keepGoing;

    /** What the open screen offers, for finding out why a step could not find its widget. */
    static void dump(Minecraft mc) {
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
        restoreCaps();
        if (flag != null) flag.delete();
        mc.stop();
    }

    // ---- planning --------------------------------------------------------------------------------------------

    static void plan(Minecraft mc, String set) {
        flat = set.equals("mnt2f");
        structures = set.equals("mnt2") || set.equals("mnt2v") || set.equals("m4") || set.equals("u1") || set.equals("u42");
        if (!set.equals("ownall")) enterWorld(mc);
        switch (set) {
            case "mnt1" -> MountedShots.plan(mc);
            case "mnt3" -> MountedShots.plan3(mc);
            case "mnt4" -> MountedShots.plan4(mc);
            case "mnt2" -> MountedWorldShots.planVillage(mc);
            case "mnt2v" -> MountedWorldShots.planVillage8(mc);
            case "mnt2f" -> MountedWorldShots.planFlat(mc);
            case "m1" -> planM1(mc);
            case "m2" -> planM2(mc);
            case "m2tail" -> planM2Tail(mc);
            case "m3" -> planM3(mc);
            case "m4" -> planM4(mc);
            case "u1" -> planU1(mc);
            case "u42" -> planU42(mc);
            case "m5" -> planM5(mc);
            case "sp3" -> planSp3(mc);
            case "sp4" -> planSp4(mc);
            case "own1" -> planOwn1(mc);
            case "own2" -> planOwn2(mc);
            case "own3a" -> planOwn3a(mc);
            case "own3b" -> planOwn3b(mc);
            case "ownall" -> planOwnAll(mc);
            case "own1config" -> {
                ownNames = true;
                defaultSizes = OWN1;
                String gameplay = "guardvillagersgarrison.configuration.section.guardvillagersgarrison.synced.toml";
                configScreen(mc, "own1_config_duty", new String[] {gameplay, "guardvillagersgarrison.configuration.duty"});
            }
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
                        flat ? r -> r.lookupOrThrow(net.minecraft.core.registries.Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions()
                                : WorldPresets::createNormalWorldDimensions, new TitleScreen());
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
        until("orders screen motion", () -> screenIs(mc, "GuardScreen"), () -> mc.options.keyShift.setDown(false));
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

    // ---- sp3: previews, names and routes of the orders scroll ----------------------------------------------------

    /** In-world pictures: one size, GUI scale 2 (hotbar and action bar readable). */
    private static final int[][] WORLD = {{1280, 720, 2}};
    /** The name prompt at the two standard sizes and at GUI scale 4. */
    private static final int[][] NAME_SIZES = {{640, 480, 2}, {1280, 720, 2}, {1920, 1080, 4}};
    static final Map<String, UUID> territoryIds = new java.util.concurrent.ConcurrentHashMap<>();
    private static BlockPos barrier;
    private static volatile boolean measuring;
    private static long frameLast;
    private static long frameCount;
    private static long frameSlow;
    private static double frameSum;
    private static double frameMax;
    private static int scanTicks;
    private static int scanStable;
    private static int scanLastSize;

    @SubscribeEvent
    static void onFrame(RenderFrameEvent.Pre event) {
        long now = System.nanoTime();
        if (measuring && frameLast != 0) {
            double ms = (now - frameLast) / 1e6;
            frameCount++;
            frameSum += ms;
            frameMax = Math.max(frameMax, ms);
            if (ms > 50) frameSlow++;
        }
        frameLast = now;
    }

    /** Scene centre: the spot level (feet on the floor) 20 blocks north of the player's start. */
    private static BlockPos sc() {
        return base.offset(0, 0, -20);
    }

    /** The ground block (the floor, one below the spot) at the offset from the scene centre. */
    private static BlockPos gnd(int dx, int dz) {
        return sc().offset(dx, -1, dz);
    }

    private static String bar(Minecraft mc) {
        try {
            var f = io.github.linusx1402.garrison.client.WrappedOverlay.class.getDeclaredField("message");
            f.setAccessible(true);
            Object o = f.get(null);
            return o == null ? "(none)" : ((Component) o).getString();
        } catch (ReflectiveOperationException e) {
            return "(unreadable: " + e + ")";
        }
    }

    private static void logState(Minecraft mc, String label) {
        add("state " + label, 0, () -> {
            var st = OrdersClient.INSTANCE.state;
            var held = OrdersClient.INSTANCE.held();
            StringBuilder sb = new StringBuilder();
            if (held != null && held.active() != null) {
                var t = held.active();
                sb.append("territory '").append(t.name()).append("' areas=").append(t.areas().size()).append(" posts=[");
                t.posts().forEach(p -> sb.append(p.name()).append("@").append(p.pos().toShortString()).append("; "));
                sb.append("] routes=[");
                t.routes().forEach(r -> sb.append(r.name()).append(":").append(r.points().size()).append(" join=").append(r.join()).append("; "));
                sb.append("]");
            } else {
                sb.append("no active territory");
            }
            LOG.info(P + "state[{}]: mode={} pending={} routeSel={} hasSel={} screen={} bar='{}' {}", label, st.mode(), st.pending(), st.routeId(),
                    OrdersClient.INSTANCE.state.hasRouteSelection(), mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getSimpleName(), bar(mc), sb);
        });
    }

    static void sv(Minecraft mc, java.util.function.Consumer<ServerLevel> work) {
        UUID id = mc.player.getUUID();
        onServer(mc, server -> work.accept(server.getPlayerList().getPlayer(id).level()));
    }

    private static void fill(ServerLevel level, int x1, int y1, int z1, int x2, int y2, int z2, BlockState state) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = x1; x <= x2; x++) for (int z = z1; z <= z2; z++) for (int y = y1; y <= y2; y++) level.setBlock(p.set(x, y, z), state, 2);
    }

    /** One z-slice of the plateau: dirt, a grass floor at the player's feet level minus one, air above (clears trees). */
    private static void terrain(Minecraft mc, int slice) {
        int bx = base.getX(), by = base.getY(), bz = base.getZ();
        int z1 = bz - 90 + slice * 18;
        int z2 = Math.min(bz + 50, z1 + 17);
        sv(mc, l -> {
            fill(l, bx - 70, by - 5, z1, bx + 70, by - 2, z2, Blocks.DIRT.defaultBlockState());
            fill(l, bx - 70, by - 1, z1, bx + 70, by - 1, z2, Blocks.GRASS_BLOCK.defaultBlockState());
            fill(l, bx - 70, by, z1, bx + 70, by + 25, z2, Blocks.AIR.defaultBlockState());
        });
    }

    /** Hill, three-storey tower with full-block floors, soul sand / dirt path / stairs / slab / carpet, slab and carpet patches. */
    private static void features(Minecraft mc) {
        BlockPos s = sc();
        int sx = s.getX(), sy = s.getY(), sz = s.getZ();
        int g = sy - 1;
        sv(mc, l -> {
            BlockState grass = Blocks.GRASS_BLOCK.defaultBlockState();
            fill(l, sx - 15, g + 1, sz - 16, sx - 7, g + 1, sz - 8, grass);
            fill(l, sx - 14, g + 2, sz - 15, sx - 8, g + 2, sz - 9, grass);
            fill(l, sx - 13, g + 3, sz - 14, sx - 9, g + 3, sz - 10, grass);
            fill(l, sx - 12, g + 4, sz - 13, sx - 10, g + 4, sz - 11, grass);
            BlockState bricks = Blocks.STONE_BRICKS.defaultBlockState();
            for (int y : new int[] {g + 4, g + 8, g + 12}) fill(l, sx + 6, y, sz - 16, sx + 14, y, sz - 8, bricks);
            for (int x : new int[] {sx + 6, sx + 14}) for (int z : new int[] {sz - 16, sz - 8}) fill(l, x, g + 1, z, x, g + 12, z, Blocks.COBBLESTONE.defaultBlockState());
            l.setBlock(new BlockPos(sx - 6, g, sz + 10), Blocks.SOUL_SAND.defaultBlockState(), 2);
            l.setBlock(new BlockPos(sx - 2, g, sz + 10), Blocks.DIRT_PATH.defaultBlockState(), 2);
            l.setBlock(new BlockPos(sx + 2, g + 1, sz + 10), Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH), 2);
            l.setBlock(new BlockPos(sx + 6, g + 1, sz + 10), Blocks.OAK_SLAB.defaultBlockState(), 2);
            l.setBlock(new BlockPos(sx + 10, g + 1, sz + 10), Blocks.CARPET.red().defaultBlockState(), 2);
            fill(l, sx - 4, g + 1, sz - 12, sx - 2, g + 1, sz - 10, Blocks.OAK_SLAB.defaultBlockState());
            fill(l, sx, g + 1, sz - 12, sx + 2, g + 1, sz - 10, Blocks.CARPET.red().defaultBlockState());
        });
    }

    /** Moves the camera: {@code dist} blocks from the target (offsets from the scene centre) towards the south, {@code pitch} degrees down. */
    private static void cam(Minecraft mc, double dx, double dy, double dz, double dist, double pitch) {
        add("camera " + dx + "," + dz + " d" + dist, 10, () -> {
            BlockPos s = sc();
            double tx = s.getX() + 0.5 + dx, ty = s.getY() + dy, tz = s.getZ() + 0.5 + dz;
            double rad = Math.toRadians(pitch);
            double ex = tx, ey = ty + dist * Math.sin(rad), ez = tz + dist * Math.cos(rad);
            BlockPos stand = BlockPos.containing(ex, ey - 1.62, ez).below();
            BlockPos old = barrier;
            barrier = stand;
            sv(mc, l -> {
                if (old != null) l.setBlock(old, Blocks.AIR.defaultBlockState(), 2);
                l.setBlock(stand, Blocks.BARRIER.defaultBlockState(), 2);
            });
            command(mc, String.format(java.util.Locale.ROOT, "tp @s %.2f %d %.2f", stand.getX() + 0.5, stand.getY() + 1, stand.getZ() + 0.5));
        });
        add("aim camera", 5, () -> {
            BlockPos s = sc();
            aim(mc, new Vec3(s.getX() + 0.5 + dx, s.getY() + dy, s.getZ() + 0.5 + dz));
        });
    }

    static void aim(Minecraft mc, Vec3 at) {
        mc.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, at);
    }

    private static void aimAt(Minecraft mc, java.util.function.Supplier<BlockPos> block, double top, int delay) {
        add("aim " + top, delay, () -> {
            BlockPos b = block.get();
            aim(mc, new Vec3(b.getX() + 0.5, b.getY() + top, b.getZ() + 0.5));
        });
    }

    /** A real use-key click on the aimed block, optionally with sneak held; {@code after} ticks pass before the next step. */
    private static void clickAt(Minecraft mc, java.util.function.Supplier<BlockPos> block, double top, boolean sneak, int after) {
        if (sneak) add("sneak on", 6, () -> mc.options.keyShift.setDown(true));
        aimAt(mc, block, top, 4);
        add("use key", 8, () -> KeyMapping.click(mc.options.keyUse.getKey()));
        add("bar after click", Math.max(0, after - 8), () -> LOG.info(P + "bar after click: {} (sneak {}, screen {})", bar(mc), mc.player.isShiftKeyDown(),
                mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getSimpleName()));
        if (sneak) add("sneak off", 6, () -> mc.options.keyShift.setDown(false));
    }

    static void click(Minecraft mc, int dx, int dz) {
        clickAt(mc, () -> gnd(dx, dz), 0.97, false, 25);
    }

    private static void mode(Minecraft mc, OrdersMode target) {
        add("mode " + target, 6, () -> {
            for (int i = 0; i < 6 && OrdersClient.INSTANCE.state.mode() != target; i++) {
                Runnable r = OrdersClient.INSTANCE.scrollAction(-1, true, false, false);
                if (r == null) throw new IllegalStateException("the scroll is not ready");
                r.run();
            }
            LOG.info(P + "mode is now {}", OrdersClient.INSTANCE.state.mode());
        });
    }

    private static void wheel(Minecraft mc, String what, int times, boolean heightKey) {
        add(what + " x" + times, 4, () -> {
            for (int i = 0; i < times; i++) {
                Runnable r = OrdersClient.INSTANCE.scrollAction(1, false, heightKey, false);
                if (r == null) throw new IllegalStateException("scroll action not available for " + what);
                r.run();
            }
        });
    }

    static void select(Minecraft mc, String name) {
        add("to the board", 12, () -> command(mc, String.format(java.util.Locale.ROOT, "tp @s %.2f %d %.2f", base.getX() + 0.5, base.getY(), base.getZ() + 1.5)));
        add("select " + name, 10, () -> ClientPacketDistributor.sendToServer(
                new BoardActionPayload(board, new BoardAction.SelectTerritory(territoryIds.get(name)))));
        until("scroll on " + name, () -> {
            var held = OrdersClient.INSTANCE.held();
            return held != null && held.ready() && held.active().id().equals(territoryIds.get(name));
        }, () -> {});
        add("settled " + name, 10, () -> {});
    }

    private static void shot(Minecraft mc, String name) {
        shot(mc, name, WORLD);
    }

    private static void shot(Minecraft mc, String name, int[][] sizes) {
        add("bar " + name, 0, () -> LOG.info(P + "bar[{}]: {}", name, bar(mc)));
        shoot(mc, name, null, 5, sizes);
    }

    /** Waits for the name prompt, shoots it (when {@code shot} is set), types {@code typed}, then confirms or cancels. */
    private static void nameScreen(Minecraft mc, String shot, String typed, boolean confirm) {
        until("name screen", () -> screenIs(mc, "NameScreen"), () -> {});
        add("name box", 5, () -> {
            for (var w : mc.gui.screen().children()) if (w instanceof EditBox b) LOG.info(P + "name box shows '{}', title '{}'", b.getValue(), mc.gui.screen().getTitle().getString());
        });
        if (shot != null) shoot(mc, shot, null, 5, NAME_SIZES);
        if (typed != null) {
            add("type " + typed, 5, () -> {
                for (var w : mc.gui.screen().children()) if (w instanceof EditBox b) b.setValue(typed);
            });
        }
        add(confirm ? "done" : "cancel", 30, () -> click(mc, confirm ? "gui.done" : "gui.cancel"));
    }

    private static void logDuty(Minecraft mc, String label) {
        add("duty " + label, 0, () -> sv(mc, l -> {
            var player = l.getPlayerByUUID(mc.player.getUUID());
            for (Guard g : l.getEntitiesOfClass(Guard.class, new AABB(player.blockPosition()).inflate(80))) {
                var duty = g.getData(ModAttachments.GUARD_DUTY);
                LOG.info(P + "duty[{}]: guard at {} role={} territory={} route={} commander={}", label, g.blockPosition().toShortString(), duty.role(),
                        duty.territoryId(), duty.routeId(), duty.commander());
            }
        }));
    }

    private static void planSp3(Minecraft mc) {
        add("hide chat", 0, () -> mc.options.chatVisibility().set(net.minecraft.world.entity.player.ChatVisiblity.HIDDEN));
        add("settle", 20, () -> {});
        for (int s = 0; s < 8; s++) {
            int slice = s;
            add("terrain " + s, 25, () -> terrain(mc, slice));
        }
        add("features", 60, () -> features(mc));
        add("board", 20, () -> command(mc, "setblock " + xyz(board) + " guardvillagersgarrison:garrison_board"));
        cmd(mc, "garrison commander grant @s", 20);
        for (String name : List.of("Northern Watch", "Mill Quarter", "Gate Duty")) {
            add("create " + name, 20, () -> ClientPacketDistributor.sendToServer(new BoardActionPayload(board, new BoardAction.CreateTerritory(name))));
        }
        add("find territories", 20, () -> {
            var dim = mc.level.dimension();
            BlockPos at = board;
            onServer(mc, server -> {
                GarrisonData data = GarrisonData.get(server);
                var settlement = data.settlementAt(dim, at).orElseThrow();
                for (var t : data.territoriesOf(settlement.id())) territoryIds.put(t.name(), t.id());
                LOG.info(P + "territories {}", territoryIds);
            });
        });
        until("territory ids", () -> territoryIds.size() >= 3, () -> {});
        cmd(mc, "item replace entity @s weapon.mainhand with guardvillagersgarrison:orders_scroll", 15);

        // ---- Mill Quarter: the dim second territory --------------------------------------------------------------
        select(mc, "Mill Quarter");
        cam(mc, 0, 1, -16, 24, 35);
        click(mc, -4, -24);
        click(mc, 5, -12);
        logState(mc, "mill-area");

        // ---- Northern Watch: areas --------------------------------------------------------------------------------
        select(mc, "Northern Watch");
        cam(mc, -11, 1, -12, 26, 35);
        click(mc, -18, -18);
        aimAt(mc, () -> gnd(-5, -6), 0.97, 12);
        shot(mc, "rect-candidate");
        click(mc, -5, -6);
        logState(mc, "after-hill-area");
        mode(mc, OrdersMode.CIRCLE);
        wheel(mc, "height up", 8, true);
        click(mc, 0, -12);
        wheel(mc, "radius up", 4, false);
        cam(mc, 0, 1, -12, 28, 38);
        add("settle r12", 40, () -> {});
        shot(mc, "circle-candidate-r12");
        // r64, tall (tower floors inside): camera far above, then measure the first scan.
        cam(mc, 0, 1, -12, 66, 65);
        add("scan start", 0, () -> {
            scanTicks = 0;
            scanStable = 0;
            scanLastSize = -1;
            frameCount = 0;
            frameSlow = 0;
            frameSum = 0;
            frameMax = 0;
            measuring = true;
            LOG.info(P + "r64: cache size {} before", StandableCache.INSTANCE.size());
            for (int i = 0; i < 52; i++) {
                Runnable r = OrdersClient.INSTANCE.scrollAction(1, false, false, false);
                if (r == null) throw new IllegalStateException("no radius action");
                r.run();
            }
            LOG.info(P + "r64: radius is now {}", OrdersClient.INSTANCE.state.radius());
        });
        until("scan r64 complete", () -> {
            scanTicks++;
            int size = StandableCache.INSTANCE.size();
            scanStable = size == scanLastSize ? scanStable + 1 : 0;
            scanLastSize = size;
            if (scanTicks % 5 != 0 && scanStable < 40) return false;
            var st = OrdersClient.INSTANCE.state;
            var area = st.areaAt(st.anchorX(), st.anchorY(), st.anchorZ());
            var status = StandableCache.INSTANCE.cells(area, new it.unimi.dsi.fastutil.longs.LongOpenHashSet(), 3_000_000);
            return status == StandableCache.Status.OK || scanStable >= 40 || scanTicks > 1500;
        }, () -> {
            measuring = false;
            LOG.info(P + "r64 scan: {} ticks, cache size {}, worst scan step {} ms, last step {} columns; frames {} avg {} ms max {} ms, over 50 ms: {}",
                    scanTicks, StandableCache.INSTANCE.size(), StandableCache.INSTANCE.worstScanNanos() / 1e6, StandableCache.INSTANCE.lastScanColumns(),
                    frameCount, frameCount == 0 ? 0 : frameSum / frameCount, frameMax, frameSlow);
        });
        add("settle r64", 40, () -> {});
        shot(mc, "circle-candidate-r64");
        // First scan of a big multi-floor area is over: a short window with the warm cache for comparison.
        add("measure warm", 0, () -> {
            frameCount = 0;
            frameSlow = 0;
            frameSum = 0;
            frameMax = 0;
            measuring = true;
        });
        add("warm 100 ticks", 100, () -> {});
        add("measure warm done", 0, () -> {
            measuring = false;
            LOG.info(P + "r64 warm: frames {} avg {} ms max {} ms, over 50 ms: {}", frameCount, frameCount == 0 ? 0 : frameSum / frameCount, frameMax, frameSlow);
        });
        // Cancel the pending circle with sneak + click.
        add("sneak on", 5, () -> mc.options.keyShift.setDown(true));
        add("cancel pending", 10, () -> KeyMapping.click(mc.options.keyUse.getKey()));
        add("sneak off", 8, () -> mc.options.keyShift.setDown(false));
        logState(mc, "after-cancel");

        // Second area over the tower (overlapping the hill rectangle), tall: tower floors.
        mode(mc, OrdersMode.RECTANGLE);
        cam(mc, 3, 1, -12, 26, 36);
        click(mc, -10, -19);
        click(mc, 16, -5);
        logState(mc, "after-tower-area");
        cam(mc, 3, 2, -12, 32, 36);
        shot(mc, "areas-overlap");
        cam(mc, 10, 5, -12, 20, 32);
        shot(mc, "tower-floors");
        mode(mc, OrdersMode.REMOVE);
        cam(mc, -11, 2, -12, 22, 36);
        shot(mc, "delete-hover-area");

        // ---- Gate Duty: posts -------------------------------------------------------------------------------------
        select(mc, "Gate Duty");
        mode(mc, OrdersMode.POST);
        cam(mc, -2, 1, 10, 20, 35);
        aimAt(mc, () -> gnd(-6, 10), 0.8, 10);
        shot(mc, "post-candidate");
        clickAt(mc, () -> gnd(-6, 10), 0.8, false, 10);
        nameScreen(mc, "post-name-prompt", null, true);
        add("settle post 1", 25, () -> {});
        clickAt(mc, () -> gnd(-2, 10), 0.85, false, 10);
        nameScreen(mc, null, "North Gate", true);
        add("settle post 2", 25, () -> {});
        clickAt(mc, () -> gnd(2, 10).above(), 0.9, false, 10);
        nameScreen(mc, null, null, true);
        add("settle post 3", 25, () -> {});
        clickAt(mc, () -> gnd(6, 10).above(), 0.4, false, 8);
        shot(mc, "post-refused-slab");
        cam(mc, 4, 1, 10, 20, 35);
        shot(mc, "posts-saved");
        cam(mc, 0, 1, 11, 10, 30);
        shot(mc, "posts-saved-near");
        logState(mc, "posts");

        // ---- Gate Duty: routes ------------------------------------------------------------------------------------
        mode(mc, OrdersMode.PATROL);
        cam(mc, 0, 1, 0, 20, 35);
        click(mc, -8, 0);
        nameScreen(mc, null, null, true);
        add("settle route 1", 35, () -> {});
        click(mc, -4, -2);
        click(mc, 0, 0);
        click(mc, 4, -2);
        click(mc, 8, 0);
        click(mc, 4, 3);
        logState(mc, "route-1-built");
        click(mc, 4, 3); // the selected last point: plain click deselects
        cam(mc, -6, 1, 15, 20, 35);
        click(mc, -12, 14);
        nameScreen(mc, null, null, true);
        add("settle route 2", 35, () -> {});
        click(mc, -6, 16);
        click(mc, 0, 14);
        click(mc, 0, 14);
        logState(mc, "route-2-built");
        cam(mc, -4, 1, 8, 34, 40);
        shot(mc, "routes-two");

        cam(mc, 0, 1, 0, 20, 35);
        click(mc, -4, -2); // select B
        logState(mc, "b-selected");
        aimAt(mc, () -> gnd(-2, -3), 0.97, 12);
        shot(mc, "route-selected-insert");
        click(mc, -4, -2); // deselect B
        clickAt(mc, () -> gnd(0, 0), 0.97, true, 30); // finish at C
        aimAt(mc, () -> gnd(2, 4), 0.97, 10);
        logState(mc, "joined-c");
        shot(mc, "route-joined-c");
        mode(mc, OrdersMode.REMOVE);
        click(mc, 0, 0); // remove C: A B D E F C'
        aimAt(mc, () -> gnd(2, 4), 0.97, 10);
        logState(mc, "c-removed");
        shot(mc, "route-remove-join");
        add("sneak on", 5, () -> mc.options.keyShift.setDown(true));
        aimAt(mc, () -> gnd(-4, -2), 0.97, 10);
        shot(mc, "remove-route-hover");
        add("sneak off", 8, () -> mc.options.keyShift.setDown(false));
        mode(mc, OrdersMode.PATROL);
        click(mc, 12, 5);
        nameScreen(mc, "route-new-prompt", null, false);

        // ---- Guard -------------------------------------------------------------------------------------------------
        add("summon guard", 0, () -> {
            BlockPos s = sc();
            command(mc, "summon guardvillagers:guard " + (s.getX() - 9) + " " + s.getY() + " " + (s.getZ() + 15) + " {NoAI:1b}");
        });
        add("settle guard", 40, () -> {});
        add("guard commander", 20, () -> sv(mc, l -> {
            var player = l.getPlayerByUUID(mc.player.getUUID());
            for (Guard g : l.getEntitiesOfClass(Guard.class, new AABB(player.blockPosition()).inflate(80))) {
                g.setData(ModAttachments.GUARD_DUTY, g.getData(ModAttachments.GUARD_DUTY).withCommander(java.util.Optional.of(player.getUUID())));
            }
        }));
        cam(mc, -9, 1, 15, 3, 12);
        add("aim guard", 5, () -> {
            Guard g = mc.level.getEntitiesOfClass(Guard.class, mc.player.getBoundingBox().inflate(30)).stream().findFirst().orElseThrow();
            aim(mc, g.getBoundingBox().getCenter());
            LOG.info(P + "guard at {}", g.blockPosition());
        });
        add("use on guard", 12, () -> KeyMapping.click(mc.options.keyUse.getKey()));
        logState(mc, "guard-pending");
        shot(mc, "guard-assign-pending");
        cam(mc, -6, 1, 15, 20, 35);
        click(mc, -6, 16);
        add("guard ai on", 0, () -> sv(mc, l -> {
            var player = l.getPlayerByUUID(mc.player.getUUID());
            for (Guard g : l.getEntitiesOfClass(Guard.class, new AABB(player.blockPosition()).inflate(80))) g.setNoAi(false);
        }));
        add("guard walks", 300, () -> {});
        logDuty(mc, "after-assign");
        add("settle duty log", 10, () -> {});
        cam(mc, -6, 1, 15, 22, 40);
        shot(mc, "guard-on-route");

        // ---- Rename key ---------------------------------------------------------------------------------------------
        cam(mc, -2, 1, 10, 12, 35);
        aimAt(mc, () -> gnd(-2, 10), 0.85, 10);
        add("rename key", 6, () -> KeyMapping.click(OrdersClient.RENAME_KEY.getKey()));
        nameScreen(mc, "rename-key", null, false);

        // ---- The item and the recipe ----------------------------------------------------------------------------
        add("slot 1", 3, () -> mc.player.getInventory().setSelectedSlot(1));
        add("slot 0", 3, () -> mc.player.getInventory().setSelectedSlot(0));
        shoot(mc, "scroll-item-hotbar", null, 0, WORLD);
        add("open creative", 5, () -> {
            try {
                for (var tab : net.minecraft.core.registries.BuiltInRegistries.CREATIVE_MODE_TAB) {
                    var key = net.minecraft.core.registries.BuiltInRegistries.CREATIVE_MODE_TAB.getKey(tab);
                    if (key != null && key.getNamespace().equals(GarrisonMod.MOD_ID)) {
                        var f = CreativeModeInventoryScreen.class.getDeclaredField("selectedTab");
                        f.setAccessible(true);
                        f.set(null, tab);
                        LOG.info(P + "creative tab {}", key);
                    }
                }
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
            mc.gui.setScreen(new CreativeModeInventoryScreen(mc.player, mc.player.connection.enabledFeatures(), false));
        });
        until("creative screen", () -> screenIs(mc, "CreativeModeInventoryScreen"), () -> {});
        Runnable hoverScroll = () -> {
            var screen = (CreativeModeInventoryScreen) mc.gui.screen();
            for (var slot : screen.getMenu().slots) {
                if (!slot.getItem().is(ModItems.ORDERS_SCROLL.get())) continue;
                double scale = mc.getWindow().getGuiScale();
                double x = (screen.getLeftPos() + slot.x + 8) * scale, y = (screen.getTopPos() + slot.y + 8) * scale;
                try {
                    for (String name : new String[] {"xpos", "ypos"}) {
                        var f = mc.mouseHandler.getClass().getDeclaredField(name);
                        f.setAccessible(true);
                        f.setDouble(mc.mouseHandler, name.equals("xpos") ? x : y);
                    }
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException(e);
                }
                screen.mouseMoved(x / scale, y / scale);
                LOG.info(P + "hover scroll slot at {},{}", x, y);
                return;
            }
            LOG.info(P + "no scroll in the creative tab");
        };
        shoot(mc, "scroll-creative-tab", hoverScroll, 15, WORLD);
        add("close creative", 10, () -> mc.gui.setScreen(null));

        add("table", 0, () -> {
            command(mc, "setblock " + (base.getX() - 3) + " " + base.getY() + " " + (base.getZ() + 3) + " minecraft:crafting_table");
            command(mc, "give @s minecraft:paper 2");
            command(mc, "give @s minecraft:string 1");
            command(mc, "give @s minecraft:ink_sac 1");
        });
        add("to the table", 20, () -> command(mc, String.format(java.util.Locale.ROOT, "tp @s %.2f %d %.2f", base.getX() - 3 + 0.5, base.getY(), base.getZ() + 1.5)));
        add("use table", 10, () -> {
            BlockPos table = base.offset(-3, 0, 3);
            Vec3 at = Vec3.atCenterOf(table);
            mc.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, at);
            LOG.info(P + "useItemOn table -> {}", mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(at, Direction.UP, table, false)));
        });
        until("crafting screen", () -> screenIs(mc, "CraftingScreen"), () -> {});
        add("settle crafting", 10, () -> {});
        add("paper", 4, () -> slotClick(mc, net.minecraft.world.item.Items.PAPER, 0));
        add("paper 1", 4, () -> gridClick(mc, 1, 1));
        add("paper 2", 4, () -> gridClick(mc, 2, 1));
        add("string", 4, () -> slotClick(mc, net.minecraft.world.item.Items.STRING, 0));
        add("string in", 4, () -> gridClick(mc, 3, 0));
        add("ink", 4, () -> slotClick(mc, net.minecraft.world.item.Items.INK_SAC, 0));
        add("ink in", 20, () -> gridClick(mc, 4, 0));
        add("recipe result", 0, () -> LOG.info(P + "crafting result slot: {}", mc.player.containerMenu.getSlot(0).getItem()));
        shoot(mc, "scroll-recipe", null, 5, WORLD);
        add("take result", 6, () -> gridClick(mc, 0, 0));
        add("put result away", 10, () -> {
            AbstractContainerMenu menu = mc.player.containerMenu;
            for (int i = 10; i < menu.slots.size(); i++) {
                if (menu.getSlot(i).getItem().isEmpty()) {
                    mc.gameMode.handleContainerInput(menu.containerId, i, 0, ContainerInput.PICKUP, mc.player);
                    LOG.info(P + "put the result into slot {}", i);
                    return;
                }
            }
        });
        add("check result", 5, () -> {
            AbstractContainerMenu menu = mc.player.containerMenu;
            int n = 0;
            for (int i = 10; i < menu.slots.size(); i++) if (menu.getSlot(i).getItem().is(ModItems.ORDERS_SCROLL.get())) n++;
            LOG.info(P + "scrolls in the inventory slots of the menu: {}", n);
            mc.gui.setScreen(null);
        });
        add("show chat again", 0, () -> mc.options.chatVisibility().set(net.minecraft.world.entity.player.ChatVisiblity.FULL));
    }

    /** Left (or {@code button}) click on the first inventory slot of the open menu that holds {@code item}. */
    private static void slotClick(Minecraft mc, net.minecraft.world.item.Item item, int button) {
        AbstractContainerMenu menu = mc.player.containerMenu;
        for (int i = 10; i < menu.slots.size(); i++) {
            if (menu.getSlot(i).getItem().is(item)) {
                mc.gameMode.handleContainerInput(menu.containerId, i, button, ContainerInput.PICKUP, mc.player);
                return;
            }
        }
        throw new IllegalStateException("no " + item + " in the menu");
    }

    private static void gridClick(Minecraft mc, int slot, int button) {
        AbstractContainerMenu menu = mc.player.containerMenu;
        mc.gameMode.handleContainerInput(menu.containerId, slot, button, ContainerInput.PICKUP, mc.player);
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


    private static final int[][] U1_SIZES = {{1280, 720, 2}, {1280, 720, 3}, {640, 480, 2}, {960, 720, 3}};

    /** U1/U4.1: the Territories page with the map in the left column, nothing selected and one selected. */
    private static void planU1(Minecraft mc) {
        u1Scene(mc);
        u1Shots(mc);
    }

    /** The village, the board and three territories with areas, posts and routes. */
    private static void u1Scene(Minecraft mc) {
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
    }

    private static void u1Shots(Minecraft mc) {
        for (String[] sel : new String[][] {{"territories-none", null}, {"territories-selected", "Northern Watch"}}) {
            openBoard(mc);
            add("go territories", 10, () -> click(mc, LANG + "board.menu.territories"));
            until("rows of " + sel[0], () -> hasRow(mc), () -> {});
            if (sel[1] != null) add("select " + sel[1], 10, () -> clickRow(mc, sel[1]));
            shoot(mc, sel[0], null, 10, U1_SIZES);
            add("close", 10, () -> mc.gui.setScreen(null));
        }
    }

    private static final int[][] U42_SIZES = {{1280, 720, 2}, {1280, 720, 3}, {640, 480, 2}};

    /** U4.2: Marked places of Northern Watch grouped and sorted: groups open, one row expanded, groups folded. */
    private static void planU42(Minecraft mc) {
        u1Scene(mc);
        cmd(mc, "item replace entity @s weapon.offhand with guardvillagersgarrison:orders_scroll", 15);
        add("name places", 0, () -> onServer(mc, server -> {
            GarrisonData data = GarrisonData.get(server);
            var settlement = data.settlementAt(mc.level.dimension(), board).orElseThrow();
            int cx = centre.getX(), cz = centre.getZ(), y = base.getY();
            for (var t : data.territoriesOf(settlement.id())) {
                if (!t.name().equals("Northern Watch")) continue;
                List<AreaEntry> areas = new ArrayList<>(t.areas());
                areas.set(0, areas.get(0).withName("Orchard"));
                areas.set(1, areas.get(1).withName("Barley field"));
                List<Post> posts = new ArrayList<>();
                String[] names = {"Gate 10", "Gate 2", "gate 1", "Well", "Archery"};
                for (int i = 0; i < names.length; i++) posts.add(new Post(UUID.randomUUID(), new BlockPos(cx - 20 + i * 3, y, cz - 12), names[i]));
                List<io.github.linusx1402.garrison.model.PatrolRoute> routes = new ArrayList<>();
                String[] rn = {"Wall walk", "Alley 12", "Alley 3"};
                for (int i = 0; i < rn.length; i++) {
                    routes.add(TestRoutes.of(List.of(new BlockPos(cx - 28, y, cz - 22 + i), new BlockPos(cx - 6, y, cz - 22 + i), new BlockPos(cx - 6, y, cz - 2 + i))).get(0).withName(rn[i]));
                }
                data.putTerritory(t.withAreas(areas).withPosts(posts).withRoutes(routes));
            }
        }));
        add("settle names", 30, () -> {});
        openBoard(mc);
        add("go territories", 10, () -> click(mc, LANG + "board.menu.territories"));
        until("rows", () -> hasRow(mc), () -> {});
        add("select", 10, () -> clickRow(mc, "Northern Watch"));
        shoot(mc, "marked-open", () -> reveal(mc, w("SectionHeader", "Posts"), 0), 10, U42_SIZES);
        add("expand Gate 2", 10, () -> clickW(mc, w("RowButton", "Gate 2"), 0));
        shoot(mc, "marked-expanded", () -> reveal(mc, w("SpriteButton", "Remove"), 0), 10, U42_SIZES);
        add("ask remove", 10, () -> clickW(mc, w("SpriteButton", "Remove"), 0));
        shoot(mc, "marked-confirm", () -> reveal(mc, w("SpriteButton", "Cancel"), 0), 10, U42_SIZES);
        add("cancel", 10, () -> clickW(mc, w("SpriteButton", "Cancel"), 0));
        add("rename", 10, () -> clickW(mc, w("SpriteButton", "Rename"), 1));
        shoot(mc, "marked-rename", () -> reveal(mc, w("EditBox", null), 1), 10, U42_SIZES);
        add("fold areas", 10, () -> clickW(mc, w("SectionHeader", "Areas"), 0));
        add("fold routes", 10, () -> clickW(mc, w("SectionHeader", "Routes"), 0));
        shoot(mc, "marked-folded", () -> reveal(mc, w("SectionHeader", "Routes"), 0), 10, U42_SIZES);
        add("close", 10, () -> mc.gui.setScreen(null));
    }
    /** Opens the board, goes to Territories, selects the territory by name, scrolls the details down to the map, shoots at the sizes, closes. */
    private static void mapPage(Minecraft mc, String shot, String territory, Runnable prep, int prepWait, int[][] sizes) {
        openBoard(mc);
        add("go territories", 10, () -> click(mc, LANG + "board.menu.territories"));
        until("rows of " + shot, () -> hasRow(mc), () -> {});
        add("select " + territory, 10, () -> clickRowScrolling(mc, territory));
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

    /** As {@link #clickRow}, but scrolls the list (mouse over its rows) until the row is visible. */
    static void clickRowScrolling(Minecraft mc, String name) {
        for (int i = 0; i < 20; i++) {
            Screen screen = mc.gui.screen();
            AbstractWidget any = null;
            for (AbstractWidget w : widgets(screen)) {
                if (!w.getClass().getSimpleName().equals("RowButton")) continue;
                if (w.isVisible() && w.getMessage().getString().contains(name)) {
                    clickRow(mc, name);
                    return;
                }
                if (w.isVisible()) any = w;
            }
            if (any == null) break;
            screen.mouseScrolled(any.getX() + any.getWidth() / 2.0, any.getY() + any.getHeight() / 2.0, 0, -1);
        }
        clickRow(mc, name);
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
        until("orders screen", () -> screenIs(mc, "GuardScreen"), () -> mc.options.keyShift.setDown(false));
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

    static void onServer(Minecraft mc, java.util.function.Consumer<net.minecraft.server.MinecraftServer> work) {
        var server = mc.getSingleplayerServer();
        server.execute(() -> {
            try {
                work.accept(server);
            } catch (Throwable t) {
                LOG.error(P + "FAILED on the server thread", t);
            }
        });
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

    static void scroll(Minecraft mc, int notches) {
        Screen screen = mc.gui.screen();
        for (int i = 0; i < notches; i++) {
            screen.mouseScrolled(screen.width / 2.0, screen.height / 2.0, 0, -1);
            screen = mc.gui.screen();
        }
    }

    // ---- sp4: guard orders route picker, board lists and rename/delete, help folds --------------------------------

    /** 320x240 (smallest window, scale 1), then GUI scales 2 and 4 (scale 4 needs 1920x1080). */
    private static final int[][] SP4 = {{320, 240, 1}, {640, 480, 2}, {1920, 1080, 4}};
    private static final Map<String, UUID> routeIds = new java.util.concurrent.ConcurrentHashMap<>();
    private static final String LONG_ROUTE = "Old Mill Road Night Watch Loop";
    private static int sizeWait;

    private static void plateau(Minecraft mc, int slice) {
        int bx = base.getX(), by = base.getY(), bz = base.getZ();
        int z1 = bz - 55 + slice * 28;
        int z2 = z1 + 27;
        sv(mc, l -> {
            fill(l, bx - 45, by - 5, z1, bx + 45, by - 2, z2, Blocks.DIRT.defaultBlockState());
            fill(l, bx - 45, by - 1, z1, bx + 45, by - 1, z2, Blocks.GRASS_BLOCK.defaultBlockState());
            fill(l, bx - 45, by, z1, bx + 45, by + 25, z2, Blocks.AIR.defaultBlockState());
        });
    }

    private static java.util.function.Predicate<AbstractWidget> w(String cls, String text) {
        return x -> x.getClass().getSimpleName().equals(cls) && (text == null || x.getMessage().getString().contains(text));
    }

    private static AbstractWidget pick(Screen screen, java.util.function.Predicate<AbstractWidget> p, int index) {
        List<AbstractWidget> all = new ArrayList<>();
        for (AbstractWidget x : widgets(screen)) if (p.test(x)) all.add(x);
        if (all.isEmpty()) return null;
        return index < 0 ? all.get(all.size() - 1) : index < all.size() ? all.get(index) : null;
    }

    private static void scrollAt(Minecraft mc, double gx, int notches) {
        double notchesDir = notches < 0 ? 1 : -1;
        notches = Math.abs(notches);
        for (int i = 0; i < notches; i++) {
            Screen s = mc.gui.screen();
            s.mouseScrolled(gx, s.height / 2.0, 0, notchesDir);
        }
    }

    /** Scrolls the detail column (x of its first Rename button) until the widget is visible; the list and page scroll where the mouse is. */
    private static AbstractWidget reveal(Minecraft mc, java.util.function.Predicate<AbstractWidget> p, int index) {
        Screen screen = mc.gui.screen();
        AbstractWidget t = pick(screen, p, index);
        if (t == null) {
            dump(mc);
            throw new IllegalStateException("no widget to reveal");
        }
        for (int i = 0; i < 40 && !t.isVisible(); i++) {
            screen.mouseScrolled(t.getX() + 2, screen.height / 2.0, 0, -1);
            screen = mc.gui.screen();
            t = pick(screen, p, index);
            if (t == null) throw new IllegalStateException("widget lost while scrolling");
        }
        LOG.info(P + "reveal: {} '{}' visible={} at {},{}", t.getClass().getSimpleName(), t.getMessage().getString(), t.isVisible(), t.getX(), t.getY());
        return t;
    }

    private static void clickW(Minecraft mc, java.util.function.Predicate<AbstractWidget> p, int index) {
        AbstractWidget t = reveal(mc, p, index);
        press(mc.gui.screen(), t.getX() + t.getWidth() / 2.0, t.getY() + t.getHeight() / 2.0);
        LOG.info(P + "clicked '{}'", t.getMessage().getString());
    }

    private static void setMouse(Minecraft mc, double gx, double gy) {
        double scale = mc.getWindow().getGuiScale();
        try {
            for (String name : new String[] {"xpos", "ypos"}) {
                var f = mc.mouseHandler.getClass().getDeclaredField(name);
                f.setAccessible(true);
                f.setDouble(mc.mouseHandler, (name.equals("xpos") ? gx : gy) * scale);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot move the mouse", e);
        }
        mc.gui.screen().mouseMoved(gx, gy);
    }

    /** Rests the mouse on the button inside the config screen's option list whose label starts with {@code label}. */
    private static void hoverInList(Minecraft mc, String label) {
        for (var child : mc.gui.screen().children()) {
            if (!(child instanceof net.minecraft.client.gui.components.ContainerObjectSelectionList<?> list)) continue;
            for (var entry : list.children()) {
                for (var part : entry.children()) {
                    if (part instanceof AbstractWidget w && w.getMessage().getString().startsWith(label)) {
                        setMouse(mc, w.getX() + w.getWidth() / 2.0, w.getY() + w.getHeight() / 2.0);
                        LOG.info(P + "hover '{}'", w.getMessage().getString());
                        return;
                    }
                }
            }
        }
        throw new IllegalStateException("no button '" + label + "' in the option list");
    }

    private static void hoverW(Minecraft mc, java.util.function.Predicate<AbstractWidget> p, int index) {
        AbstractWidget t = reveal(mc, p, index);
        setMouse(mc, t.getX() + t.getWidth() / 2.0, t.getY() + t.getHeight() / 2.0);
        LOG.info(P + "hover '{}'", t.getMessage().getString());
    }

    private static void typeInto(Minecraft mc, String fieldMessage, String text) {
        for (var c : mc.gui.screen().children()) {
            if (c instanceof EditBox b && b.getMessage().getString().equals(fieldMessage)) {
                b.setValue(text);
                return;
            }
        }
        dump(mc);
        throw new IllegalStateException("no edit box '" + fieldMessage + "'");
    }

    /** As scrollToMap, but a map that never shows (the page hides it when the column is too narrow) is only logged. */
    private static void tryMap(Minecraft mc) {
        for (int i = 0; i < 60; i++) mc.gui.screen().mouseScrolled(mc.gui.screen().width / 2.0, mc.gui.screen().height / 2.0, 0, 1);
        try {
            scrollToMap(mc);
        } catch (IllegalStateException e) {
            LOG.info(P + "NO MAP on this size: {}", e.getMessage());
        }
    }

    private static boolean hasMap(Minecraft mc) {
        for (AbstractWidget x : widgets(mc.gui.screen())) if (x.getClass().getSimpleName().equals("TerritoryMapWidget") && x.isVisible()) return true;
        return false;
    }

    private static TerritoryMapWidgetRef map(Minecraft mc) {
        AbstractWidget m = pick(mc.gui.screen(), w("TerritoryMapWidget", null), 0);
        if (m == null) throw new IllegalStateException("no map widget");
        return new TerritoryMapWidgetRef((io.github.linusx1402.garrison.client.screen.map.TerritoryMapWidget) m);
    }

    private record TerritoryMapWidgetRef(io.github.linusx1402.garrison.client.screen.map.TerritoryMapWidget widget) {
        int[] at(double wx, double wz) {
            int[] a = widget.screenOf(wx + 0.5, wz + 0.5);
            if (a == null) throw new IllegalStateException("the map has not been drawn yet");
            return a;
        }
    }

    /** Resets the map to the fit (double click), then zooms {@code notches} wheel notches in around the world column. */
    private static void zoomMap(Minecraft mc, int wx, int wz, int notches) {
        if (!hasMap(mc)) return;
        Screen s = mc.gui.screen();
        var m = map(mc);
        int[] at = m.at(wx, wz);
        MouseButtonEvent ev = new MouseButtonEvent(at[0], at[1], new MouseButtonInfo(0, 0));
        s.mouseClicked(ev, true);
        s.mouseReleased(ev);
        for (int i = 0; i < notches; i++) {
            at = map(mc).at(wx, wz);
            s.mouseScrolled(at[0], at[1], 0, 1);
        }
        LOG.info(P + "zoomed map by {} around {},{}", notches, wx, wz);
    }

    private static void hoverMapPoint(Minecraft mc, int wx, int wz) {
        if (!hasMap(mc)) return;
        int[] at = map(mc).at(wx, wz);
        setMouse(mc, at[0], at[1]);
        LOG.info(P + "hover map {},{} at gui {},{}", wx, wz, at[0], at[1]);
    }

    private static void planSp4(Minecraft mc) {
        add("settle", 20, () -> {});
        for (int s = 0; s < 3; s++) {
            int slice = s;
            add("plateau " + s, 30, () -> plateau(mc, slice));
        }
        add("board", 20, () -> command(mc, "setblock " + xyz(board) + " guardvillagersgarrison:garrison_board"));
        cmd(mc, "garrison commander grant @s", 20);
        for (String name : List.of("Gate Duty", "Mill Quarter")) {
            add("create " + name, 20, () -> ClientPacketDistributor.sendToServer(new BoardActionPayload(board, new BoardAction.CreateTerritory(name))));
        }
        add("find territories", 20, () -> {
            var dim = mc.level.dimension();
            BlockPos at = board;
            onServer(mc, server -> {
                GarrisonData data = GarrisonData.get(server);
                var settlement = data.settlementAt(dim, at).orElseThrow();
                for (var t : data.territoriesOf(settlement.id())) territoryIds.put(t.name(), t.id());
                LOG.info(P + "territories {}", territoryIds);
            });
        });
        until("territory ids", () -> territoryIds.size() >= 2, () -> {});
        // Data (dev-only hook, like m4): two areas, three posts (one unnamed), three routes (join at a middle point, loop, one point).
        add("fill territories", 10, () -> onServer(mc, server -> {
            GarrisonData data = GarrisonData.get(server);
            int bx = base.getX(), by = base.getY(), bz = base.getZ();
            for (var t : data.territoriesOf(data.settlementAt(mc.level.dimension(), board).orElseThrow().id())) {
                if (t.name().equals("Gate Duty")) {
                    var wall = new io.github.linusx1402.garrison.model.PatrolRoute(UUID.randomUUID(), "Wall Patrol", List.of(
                            new BlockPos(bx - 28, by, bz - 38), new BlockPos(bx - 8, by, bz - 38), new BlockPos(bx - 8, by, bz - 18),
                            new BlockPos(bx - 28, by, bz - 18), new BlockPos(bx - 18, by, bz - 28)), java.util.Optional.of(2));
                    var loop = new io.github.linusx1402.garrison.model.PatrolRoute(UUID.randomUUID(), LONG_ROUTE, List.of(
                            new BlockPos(bx + 15, by, bz - 25), new BlockPos(bx + 25, by, bz - 35), new BlockPos(bx + 35, by, bz - 25),
                            new BlockPos(bx + 25, by, bz - 15)));
                    var lookout = new io.github.linusx1402.garrison.model.PatrolRoute(UUID.randomUUID(), "Lookout", List.of(new BlockPos(bx - 18, by, bz - 8)));
                    routeIds.put("Wall Patrol", wall.id());
                    routeIds.put(LONG_ROUTE, loop.id());
                    routeIds.put("Lookout", lookout.id());
                    data.putTerritory(t.withAreas(List.of(
                                    new AreaEntry(UUID.randomUUID(), RectArea.of(bx - 30, by - 5, bz - 40, bx - 5, by + 10, bz - 15)),
                                    new AreaEntry(UUID.randomUUID(), CircleArea.of(bx + 25, bz - 25, 12, by - 5, by + 10))))
                            .withPosts(List.of(new Post(UUID.randomUUID(), new BlockPos(bx - 28, by, bz - 38), "North Gate"),
                                    new Post(UUID.randomUUID(), new BlockPos(bx - 8, by, bz - 18), "Mill Bridge"),
                                    new Post(UUID.randomUUID(), new BlockPos(bx + 25, by, bz - 25), "")))
                            .withRoutes(List.of(wall, loop, lookout)));
                } else if (t.name().equals("Mill Quarter")) {
                    data.putTerritory(t.withAreas(List.of(new AreaEntry(UUID.randomUUID(), RectArea.of(bx + 10, by - 5, bz, bx + 40, by + 10, bz + 20))))
                            .withPosts(List.of(new Post(UUID.randomUUID(), new BlockPos(bx + 25, by, bz + 10), "Granary"))));
                }
            }
        }));
        add("settle data", 30, () -> {});
        cmd(mc, "item replace entity @s weapon.offhand with guardvillagersgarrison:orders_scroll", 15);
        add("summon guard", 0, () -> command(mc, "summon " + GUARD + " ~ ~ ~3 {NoAI:1b,Silent:1b,PersistenceRequired:1b,CustomName:\"Captain Aldric\"}"));
        add("settle guard", 30, () -> {});
        add("guard commander", 10, () -> sv(mc, l -> {
            var player = l.getPlayerByUUID(mc.player.getUUID());
            for (Guard g : l.getEntitiesOfClass(Guard.class, new AABB(player.blockPosition()).inflate(80))) {
                g.setData(ModAttachments.GUARD_DUTY, g.getData(ModAttachments.GUARD_DUTY).withCommander(java.util.Optional.of(player.getUUID())));
            }
        }));
        add("settle commander", 20, () -> {});

        // ---- Board home ---------------------------------------------------------------------------------------
        openBoard(mc);
        shoot(mc, "board-home", null, 10, SP4);
        // ---- Territories --------------------------------------------------------------------------------------
        add("go territories", 10, () -> click(mc, LANG + "board.menu.territories"));
        until("rows", () -> hasRow(mc), () -> {});
        add("select Gate Duty", 10, () -> clickRow(mc, "Gate Duty"));
        shoot(mc, "territories-detail", null, 10, SP4);
        shoot(mc, "territories-marked", () -> reveal(mc, w("IconButton", "North Gate"), 0), 10, SP4, () -> scrollAt(mc, pick(mc.gui.screen(), w("SpriteButton", "Rename"), 0).getX() + 2, 1));
        shoot(mc, "territories-detail-end", () -> scrollAt(mc, pick(mc.gui.screen(), w("SpriteButton", "Rename"), 0).getX() + 2, 80), 10, SP4);
        // The map: fitted, zoomed, and a route point's tooltip.
        shoot(mc, "territories-map-fit", () -> tryMap(mc), 10, SP4, () -> zoomMap(mc, base.getX(), base.getZ() - 28, 0));
        shoot(mc, "territories-map-zoomed", () -> tryMap(mc), 10, SP4, () -> zoomMap(mc, base.getX() - 18, base.getZ() - 28, 2));
        shoot(mc, "territories-map-tooltip-route", () -> tryMap(mc), 10, SP4, () -> zoomMap(mc, base.getX() - 18, base.getZ() - 28, 2),
                () -> hoverMapPoint(mc, base.getX() - 18, base.getZ() - 28));
        add("map reset", 5, () -> zoomMap(mc, base.getX(), base.getZ() - 28, 0));
        // Rename a route (opens the inline field), then save it.
        add("open rename route", 10, () -> clickW(mc, w("SpriteButton", "Rename"), 4));
        shoot(mc, "territories-rename-route", () -> reveal(mc, w("EditBox", "New name"), 0), 10, SP4);
        add("type name", 5, () -> typeInto(mc, "New name", "Wall Patrol East"));
        add("save rename", 5, () -> clickW(mc, w("SpriteButton", "Rename"), 4));
        add("settle rename", 30, () -> {});
        shoot(mc, "territories-route-renamed", () -> reveal(mc, w("IconButton", "Wall Patrol East"), 0), 10, SP4);
        // Route delete asks first.
        add("trash route", 10, () -> clickW(mc, w("IconButton", LONG_ROUTE), 0));
        shoot(mc, "territories-route-delete-confirm", () -> reveal(mc, w("SpriteButton", "Really delete?"), 0), 10, SP4);
        add("cancel route delete", 10, () -> clickW(mc, w("SpriteButton", "Cancel"), 0));
        // Post delete: the tooltip, then the delete (no confirm).
        shoot(mc, "territories-post-trash-tooltip", () -> hoverW(mc, w("IconButton", "North Gate"), 0), 20, SP4);
        add("trash post", 10, () -> clickW(mc, w("IconButton", "North Gate"), 0));
        add("settle post delete", 30, () -> {});
        shoot(mc, "territories-post-deleted", () -> reveal(mc, w("IconButton", "Mill Bridge"), 0), 10, SP4);
        add("close board", 10, () -> mc.gui.setScreen(null));

        // ---- Guard orders -------------------------------------------------------------------------------------
        add("sneak", 15, () -> mc.options.keyShift.setDown(true));
        add("interact guard", 0, () -> {
            Entity g = nearest(mc, GUARD);
            if (g == null) throw new IllegalStateException("no guard near the player");
            mc.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, g.getEyePosition());
            LOG.info(P + "interact guard -> {}", mc.gameMode.interact(mc.player, g, new EntityHitResult(g), InteractionHand.MAIN_HAND));
        });
        until("orders screen", () -> screenIs(mc, "GuardScreen"), () -> mc.options.keyShift.setDown(false));
        shoot(mc, "orders-main-before", null, 10, SP4);
        add("assign card", 10, () -> click(mc, "screen." + GarrisonMod.MOD_ID + ".guard.card.assign"));
        add("pick territory", 10, () -> clickRow(mc, "Gate Duty"));
        shoot(mc, "orders-assign-area", null, 10, SP4);
        add("duty patrol", 10, () -> click(mc, "screen." + GarrisonMod.MOD_ID + ".guard.duty.patrol"));
        shoot(mc, "orders-assign-patrol-default", () -> reveal(mc, w("RowButton", "Wall Patrol East"), 0), 10, SP4);
        add("pick route", 10, () -> clickW(mc, w("RowButton", LONG_ROUTE), 0));
        shoot(mc, "orders-assign-patrol", () -> reveal(mc, w("RowButton", LONG_ROUTE), 0), 10, SP4);
        shoot(mc, "orders-assign-short-tooltip", () -> hoverW(mc, w("RowButton", "Lookout"), 0), 20, SP4);
        add("apply", 10, () -> click(mc, "screen." + GarrisonMod.MOD_ID + ".guard.apply"));
        add("settle apply", 40, () -> {});
        logDuty(mc, "after-apply");
        shoot(mc, "orders-main-route", null, 10, SP4);
        add("close orders", 10, () -> mc.gui.setScreen(null));

        // ---- Help ---------------------------------------------------------------------------------------------
        openBoard(mc);
        add("go help", 10, () -> click(mc, LANG + "board.menu.help"));
        shoot(mc, "help-folded", null, 10, SP4);
        add("unfold orders", 10, () -> click(mc, LANG + "board.help.h.orders"));
        shoot(mc, "help-orders", null, 10, SP4);
        shoot(mc, "help-orders-end", () -> scrollAt(mc, mc.gui.screen().width / 2.0, 12), 10, SP4);
        add("close help", 10, () -> mc.gui.setScreen(null));
    }

    // ---- own1: guard ownership M1 (stuck guards, blocked posts, nothing to guard, help, config screen) ------------

    /** Window x height @ GUI scale; scale 0 is "auto" (1600x1000 resolves to 4). 640x480 @2 is the 320x240 GUI minimum. */
    private static final int[][] OWN1 = {{640, 480, 2}, {1280, 720, 2}, {1280, 720, 3}, {1920, 1080, 4}, {1600, 1000, 0}};
    private static boolean ownNames;

    /** Marks a guard stuck on a shape the way DutyState does after enough failed trips (the state is private; dev only). */
    private static void forceStuck(Guard g, UUID target) {
        try {
            var st = io.github.linusx1402.garrison.ai.DutyState.of(g);
            var cls = io.github.linusx1402.garrison.ai.DutyState.class;
            var tf = cls.getDeclaredField("stuck");
            tf.setAccessible(true);
            ((io.github.linusx1402.garrison.ai.StuckTracker) tf.get(st)).restore(g.level().getGameTime() + 10_000_000L);
            var spot = cls.getDeclaredField("stuckSpot");
            spot.setAccessible(true);
            spot.set(st, g.blockPosition());
            var tgt = cls.getDeclaredField("stuckTarget");
            tgt.setAccessible(true);
            tgt.set(st, target);
            var duty = cls.getDeclaredField("stuckDuty");
            duty.setAccessible(true);
            duty.set(st, g.getData(ModAttachments.GUARD_DUTY));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot force the stuck state", e);
        }
    }

    /** As {@link #clickDeep}, but nothing when the screen does not list the button (the mod's own root screen already is the gameplay page). */
    static void clickDeepIfListed(Minecraft mc, String key) {
        String wanted = Component.translatable(key).getString();
        Screen screen = mc.gui.screen();
        if (findDeep(screen, wanted) != null || findDeep(screen, wanted + "...") != null) clickDeep(mc, key);
        else LOG.info(P + "no '{}' on {}: already on the page", wanted, screen.getClass().getSimpleName());
    }

    /** Presses the widget (searched through lists and nested containers) whose message equals the translation of {@code key}. */
    private static void clickDeep(Minecraft mc, String key) {
        Screen screen = mc.gui.screen();
        String wanted = Component.translatable(key).getString();
        AbstractWidget target = findDeep(screen, wanted);
        if (target == null) target = findDeep(screen, wanted + "...");
        if (target == null) {
            StringBuilder sb = new StringBuilder();
            collect(screen, sb);
            LOG.info(P + "dump deep: screen {} widgets {}", screen.getClass().getSimpleName(), sb);
            throw new IllegalStateException("no widget '" + wanted + "' on " + screen.getClass().getSimpleName());
        }
        press(screen, target.getX() + target.getWidth() / 2.0, target.getY() + target.getHeight() / 2.0);
        LOG.info(P + "clicked (deep) '{}'", wanted);
    }

    /** Moves the game's idea of the mouse to the top-left corner, over no widget, so no tooltip or hover state shows. */
    static void mouseAway(Minecraft mc) {
        try {
            for (String name : new String[] {"xpos", "ypos"}) {
                var f = mc.mouseHandler.getClass().getDeclaredField(name);
                f.setAccessible(true);
                f.setDouble(mc.mouseHandler, 0);
            }
            if (mc.gui.screen() != null) mc.gui.screen().mouseMoved(0, 0);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot move the mouse", e);
        }
    }

    /** Empties the chat, so the driver's own command feedback does not show behind a panel. */
    private static void clearChat(Minecraft mc) {
        mc.gui.hud.getChat().clearMessages(true);
    }

    /** Presses the "Edit..." button after the label of the config sub-section, scrolling the list one notch per call while the button is below the list. */
    static void scrollConfigSection(Minecraft mc, String key, boolean click) {
        Screen screen = mc.gui.screen();
        String label = Component.translatable(key).getString() + "...";
        List<AbstractWidget> flat = new ArrayList<>();
        flatten(screen, flat);
        for (int i = 0; i + 1 < flat.size(); i++) {
            if (!flat.get(i).getMessage().getString().equals(label)) continue;
            AbstractWidget edit = flat.get(i + 1);
            boolean inList = edit.getY() >= 32 && edit.getY() + edit.getHeight() <= screen.height - 36;
            if (click) {
                if (!inList) throw new IllegalStateException("config section '" + label + "' stays out of the list (y=" + edit.getY() + ", screen " + screen.height + ")");
                press(screen, edit.getX() + edit.getWidth() / 2.0, edit.getY() + edit.getHeight() / 2.0);
                LOG.info(P + "clicked config section '{}'", label);
            } else if (!inList) {
                screen.mouseScrolled(screen.width / 2.0, screen.height / 2.0, 0, -1);
            }
            return;
        }
        throw new IllegalStateException("no config section '" + label + "'");
    }

    /** In a config section list a sub-section is a label "Name..." followed by its "Edit..." button: presses that button. */
    private static void clickConfigSection(Minecraft mc, String key) {
        Screen screen = mc.gui.screen();
        String label = Component.translatable(key).getString() + "...";
        List<AbstractWidget> flat = new ArrayList<>();
        flatten(screen, flat);
        for (int i = 0; i + 1 < flat.size(); i++) {
            if (flat.get(i).getMessage().getString().equals(label)) {
                AbstractWidget edit = flat.get(i + 1);
                press(screen, edit.getX() + edit.getWidth() / 2.0, edit.getY() + edit.getHeight() / 2.0);
                LOG.info(P + "clicked config section '{}'", label);
                return;
            }
        }
        throw new IllegalStateException("no config section '" + label + "'");
    }

    static void flatten(net.minecraft.client.gui.components.events.ContainerEventHandler parent, List<AbstractWidget> out) {
        for (GuiEventListener child : parent.children()) {
            if (child instanceof AbstractWidget w) out.add(w);
            if (child instanceof net.minecraft.client.gui.components.events.ContainerEventHandler c) flatten(c, out);
        }
    }

    static AbstractWidget findDeep(net.minecraft.client.gui.components.events.ContainerEventHandler parent, String wanted) {
        for (GuiEventListener child : parent.children()) {
            if (child instanceof AbstractWidget w && w.getMessage().getString().equals(wanted)) return w;
            if (child instanceof net.minecraft.client.gui.components.events.ContainerEventHandler c) {
                AbstractWidget found = findDeep(c, wanted);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static void collect(net.minecraft.client.gui.components.events.ContainerEventHandler parent, StringBuilder sb) {
        for (GuiEventListener child : parent.children()) {
            if (child instanceof AbstractWidget w) sb.append('[').append(w.getClass().getSimpleName()).append(": ").append(w.getMessage().getString()).append("] ");
            if (child instanceof net.minecraft.client.gui.components.events.ContainerEventHandler c) collect(c, sb);
        }
    }

    /** As {@link #scrollToMap} but a map that never fits (the smallest window) is only logged, so the shot is still taken. */
    /** After the map came into view: scrolls back up one notch at a time while it stays whole, so the header above it shows too. */
    private static void scrollBackWhileMapFits(Minecraft mc) {
        Screen screen = mc.gui.screen();
        for (int i = 0; i < 20; i++) {
            screen.mouseScrolled(screen.width / 2.0, screen.height / 2.0, 0, 1);
            screen = mc.gui.screen();
            boolean shown = false;
            for (AbstractWidget w : widgets(screen)) {
                if (w.getClass().getSimpleName().equals("TerritoryMapWidget") && w.isVisible()) shown = true;
            }
            if (!shown) {
                screen.mouseScrolled(screen.width / 2.0, screen.height / 2.0, 0, -1);
                LOG.info(P + "map kept in view, scrolled back {} notches", i);
                return;
            }
        }
    }

    /** Scrolls down until the heading with this text is visible, then {@code extra} notches more so it sits nearer the top. */
    private static void scrollToHeading(Minecraft mc, String key, int extra) {
        String wanted = Component.translatable(key).getString();
        Screen screen = mc.gui.screen();
        for (int i = 0; i < 40; i++) {
            AbstractWidget w = find(screen, wanted);
            if (w != null && w.isVisible()) break;
            screen.mouseScrolled(screen.width / 2.0, screen.height / 2.0, 0, -1);
            screen = mc.gui.screen();
        }
        scroll(mc, extra);
    }

    /** Scrolls to the very top, then down until {@code match} is visible, then on while it stays visible: it ends up at the top of the view. */
    private static void scrollToTopAt(Minecraft mc, java.util.function.Predicate<AbstractWidget> match) {
        scrollBy(mc, 80, 1);
        Screen screen = mc.gui.screen();
        boolean seen = false;
        for (int i = 0; i < 80; i++) {
            boolean visible = false;
            for (AbstractWidget w : widgets(screen)) if (w.isVisible() && match.test(w)) visible = true;
            if (visible) {
                seen = true;
            } else if (seen) {
                scrollBy(mc, 3, 1); // "visible" means partly: back up so the whole target shows below the top edge
                LOG.info(P + "target at the top of the view after {} notches", i);
                return;
            }
            screen.mouseScrolled(screen.width / 2.0, screen.height / 2.0, 0, -1);
            screen = mc.gui.screen();
        }
        LOG.info(P + "target {}; stopped at the end of the content", seen ? "seen" : "NOT FOUND");
    }

    private static void scrollBy(Minecraft mc, int notches, int dir) {
        Screen screen = mc.gui.screen();
        for (int i = 0; i < notches; i++) {
            screen.mouseScrolled(screen.width / 2.0, screen.height / 2.0, 0, dir);
            screen = mc.gui.screen();
        }
    }

    private static void scrollToWarning(Minecraft mc) {
        scrollToTopAt(mc, w -> w.getMessage().getString().contains("beyond this settlement's reach"));
    }

    private static void scrollHeadingToTop(Minecraft mc, String key) {
        String wanted = Component.translatable(key).getString();
        scrollToTopAt(mc, w -> w.getMessage().getString().equals(wanted));
    }

    private static void scrollToMapIfFits(Minecraft mc) {
        try {
            scrollToMap(mc);
            scrollBackWhileMapFits(mc);
        } catch (IllegalStateException e) {
            LOG.info(P + "map not shown at this size ({}); shooting the page as it is", e.getMessage());
        }
    }

    private static void planOwn1(Minecraft mc) {
        ownNames = true;
        defaultSizes = OWN1;
        add("scene", 0, () -> {
            command(mc, "setblock " + xyz(board) + " guardvillagersgarrison:garrison_board");
            command(mc, "kill @e[type=" + GUARD + "]");
            command(mc, "kill @e[type=minecraft:villager]");
        });
        add("wait kill", 20, () -> {});
        cmd(mc, "garrison commander grant @s", 20);
        add("create territories", 0, () -> {
            ClientPacketDistributor.sendToServer(new BoardActionPayload(board, new BoardAction.CreateTerritory("Northern Watch")));
            ClientPacketDistributor.sendToServer(new BoardActionPayload(board, new BoardAction.CreateTerritory("Empty Camp")));
        });
        add("settle territories", 40, () -> {});
        // Northern Watch: an area, two posts (the second floats in the air: blocked, no floor) and a route.
        add("fill territory", 0, () -> onServer(mc, server -> {
            GarrisonData data = GarrisonData.get(server);
            var settlement = data.settlementAt(mc.level.dimension(), board).orElseThrow();
            for (var t : data.territoriesOf(settlement.id())) {
                if (!t.name().equals("Northern Watch")) continue;
                Post good = new Post(UUID.randomUUID(), base.offset(0, 0, 6), "North Gate");
                Post floating = new Post(UUID.randomUUID(), base.offset(7, 9, 6), "Watch Tower");
                data.putTerritory(t.withAreas(List.of(
                                new AreaEntry(UUID.randomUUID(), RectArea.of(base.getX() - 8, base.getY() - 2, base.getZ() - 8, base.getX() + 8, base.getY() + 8, base.getZ() + 8))))
                        .withPosts(List.of(good, floating))
                        .withRoutes(TestRoutes.of(List.of(base.offset(-6, 0, -6), base.offset(6, 0, -6), base.offset(6, 0, 6)))));
                data.markBlocked(t.id(), new io.github.linusx1402.garrison.model.BlockedSpot(floating.id(), io.github.linusx1402.garrison.model.BlockedSpot.POST, floating.pos(), "no_floor"));
                LOG.info(P + "territory {} filled, post {} blocked at {}", t.name(), floating.name(), floating.pos());
            }
        }));
        add("settle fill", 20, () -> {});
        add("summon guards", 0, () -> {
            for (int i = 0; i < 3; i++) command(mc, "summon guardvillagers:guard " + (board.getX() + 1 + i) + " " + base.getY() + " " + (base.getZ() + 3) + " {NoAI:1b,Silent:1b,Invulnerable:1b,PersistenceRequired:1b}");
        });
        add("settle guards", 40, () -> {});
        // Assignments set on the server, then one guard marked stuck.
        add("assign + stuck", 0, () -> onServer(mc, server -> {
            var sp = server.getPlayerList().getPlayer(mc.player.getUUID());
            var data = GarrisonData.get(server);
            var settlement = data.settlementAt(sp.level().dimension(), board).orElseThrow();
            var watch = data.territoriesOf(settlement.id()).stream().filter(t -> t.name().equals("Northern Watch")).findFirst().orElseThrow();
            List<Guard> found = new ArrayList<>(sp.level().getEntitiesOfClass(Guard.class, new AABB(board).inflate(12)));
            found.sort(java.util.Comparator.comparingDouble(Guard::getX));
            String[] names = {"Hanne", "Bruno", "Ida"};
            for (int i = 0; i < found.size(); i++) {
                Guard g = found.get(i);
                g.setCustomName(Component.literal(names[i % names.length]));
                var duty = g.getData(ModAttachments.GUARD_DUTY).withCommander(java.util.Optional.of(sp.getUUID()));
                if (i == 0) {
                    duty = duty.withRole(io.github.linusx1402.garrison.model.GuardRole.POST).withTerritoryId(java.util.Optional.of(watch.id()))
                            .withPostId(java.util.Optional.of(watch.posts().get(0).id()));
                } else if (i == 1) {
                    duty = duty.withRole(io.github.linusx1402.garrison.model.GuardRole.AREA).withTerritoryId(java.util.Optional.of(watch.id()));
                }
                g.setData(ModAttachments.GUARD_DUTY, duty);
                if (i == 0) forceStuck(g, watch.posts().get(0).id());
                LOG.info(P + "guard {} role {} stuck {}", names[i % names.length], duty.role(), io.github.linusx1402.garrison.ai.DutyState.of(g).isStuck());
            }
        }));
        add("settle assign", 40, () -> {});

        // Board Guards: the list with a stuck guard, then that guard's detail.
        page(mc, "own1_guards_list", "guards", null, null, 10);
        page(mc, "own1_guards_detail_stuck", "guards", () -> clickRow(mc, "Stuck"), null, 10);
        // Board Territories: list, the territory with the blocked post and the map (hover tooltips can't be shown), the empty one.
        page(mc, "own1_territories_list", "territories", null, null, 10);
        page(mc, "own1_territories_blocked_map", "territories", () -> clickRow(mc, "Northern Watch"), () -> scrollToMapIfFits(mc), 10);
        page(mc, "own1_territories_nothing_to_guard", "territories", () -> clickRow(mc, "Empty Camp"), null, 10);
        // Board Help.
        // Opened from the last heading up, so the headings still to be clicked stay where they are.
        String[] keys = {"about", "trust", "states", "roles", "orders", "rank"};
        String[] heads = new String[keys.length];
        for (int i = 0; i < keys.length; i++) heads[i] = io.github.linusx1402.garrison.client.screen.help.HelpKeys.LANG_PREFIX + "h." + keys[i];
        page(mc, "own1_board_help_folded", "help", null, null, 10);
        page(mc, "own1_board_help_open_top", "help", null, null, 10, heads);
        page(mc, "own1_board_help_open_bottom", "help", null, () -> scroll(mc, 300), 10, heads);
        // Guard roles and orders + "When a guard cannot do its duty" open, scrolled so the second heading shows.
        String[] statesHeads = {heads[2], heads[3]};
        String statesKey = heads[2];
        page(mc, "own1_board_help_states", "help", null, () -> scrollToHeading(mc, statesKey, 3), 10, statesHeads);
        // Standalone HelpScreen.
        helpScreen(mc, "own1_help_screen_states", () -> scrollToHeading(mc, statesKey, 3), statesHeads);
        helpScreen(mc, "own1_help_screen_folded", null, new String[0]);
        helpScreen(mc, "own1_help_screen_open_top", null, heads);
        helpScreen(mc, "own1_help_screen_open_bottom", () -> scroll(mc, 300), heads);
        // This mod's config screen (NeoForge ConfigurationScreen): top level, the gameplay section list, one section.
        String gameplay = "guardvillagersgarrison.configuration.section.guardvillagersgarrison.synced.toml";
        // With one config file NeoForge's root screen is the section list itself (no separate type list), so this is the top level.
        configScreen(mc, "own1_config_top", new String[0]);
        configScreen(mc, "own1_config_duty", new String[] {gameplay, "guardvillagersgarrison.configuration.duty"});
    }

    // ---- own2: guard ownership M2 (settlement names, Settlement page, dissolve, prompt, far shapes, help, config) ----

    private static final String LONG_SETTLEMENT = "Gro\u00dfwei\u00dfenbr\u00fcck an der Hohen Aue";

    /** Teleports to x,z at the base height, waits for the chunks, then builds a stone platform with clear air above. */
    private static void goTo(Minecraft mc, String what, java.util.function.IntSupplier xs, java.util.function.IntSupplier zs) {
        add("tp " + what, 100, () -> command(mc, "tp @s " + xs.getAsInt() + " " + base.getY() + " " + zs.getAsInt()));
        add("platform " + what, 30, () -> {
            int x = xs.getAsInt(), z = zs.getAsInt(), y = base.getY();
            command(mc, "fill " + (x - 6) + " " + (y - 4) + " " + (z - 6) + " " + (x + 6) + " " + (y - 1) + " " + (z + 6) + " minecraft:stone");
            command(mc, "fill " + (x - 6) + " " + y + " " + (z - 6) + " " + (x + 6) + " " + (y + 6) + " " + (z + 6) + " minecraft:air");
        });
        add("settle " + what, 20, () -> {});
    }

    private static void typeFocused(Minecraft mc, String fieldMessage, String text) {
        typeInto(mc, fieldMessage, text);
        for (var c : mc.gui.screen().children()) {
            if (c instanceof EditBox b && b.getMessage().getString().equals(fieldMessage)) mc.gui.screen().setFocused(b);
        }
    }

    private static void planOwn2(Minecraft mc) {
        ownNames = true;
        defaultSizes = OWN1;
        String settlementField = Component.translatable(LANG + "board.settlement.rename_field").getString();
        add("scene", 0, () -> {
            command(mc, "setblock " + xyz(board) + " guardvillagersgarrison:garrison_board");
            command(mc, "kill @e[type=" + GUARD + "]");
            command(mc, "kill @e[type=minecraft:villager]");
        });
        add("wait kill", 20, () -> {});
        // Without the rank (it is permanent, so these come first): the hub with the generated name, the Settlement page.
        page(mc, "own2_hub_name", "home", null, null, 10);
        page(mc, "own2_settlement_page_no_rank", "settlement", null, null, 10);
        cmd(mc, "garrison commander grant @s", 20);
        page(mc, "own2_settlement_page", "settlement", null, null, 10);
        page(mc, "own2_settlement_rename", "settlement", null, () -> typeFocused(mc, settlementField, "Ostwacht"), 10);
        // The confirmation is entered once (the tab click); the state survives the resizes of one screen.
        page(mc, "own2_dissolve_confirm", "settlement", null, () -> scroll(mc, 30), 10, LANG + "board.settlement.dissolve");
        // Rename for real to a 32-character name with umlauts and sharp s.
        openBoard(mc);
        add("go settlement", 10, () -> click(mc, LANG + "board.menu.settlement"));
        add("type long name", 10, () -> typeFocused(mc, settlementField, LONG_SETTLEMENT));
        add("press rename", 20, () -> click(mc, LANG + "board.rename"));
        add("settle rename", 30, () -> {});
        add("close", 10, () -> mc.gui.setScreen(null));
        page(mc, "own2_hub_long_name", "home", null, null, 10);
        page(mc, "own2_settlement_page_long_name", "settlement", null, null, 10);

        // Help: the new section, in the board and in the standalone screen.
        String settlementsHead = io.github.linusx1402.garrison.client.screen.help.HelpKeys.LANG_PREFIX + "h.settlements";
        page(mc, "own2_board_help_settlements", "help", null, () -> scrollHeadingToTop(mc, settlementsHead), 10, settlementsHead);
        page(mc, "own2_board_help_settlements_end", "help", null, () -> scrollBy(mc, 80, -1), 10, settlementsHead);
        helpScreen(mc, "own2_help_screen_settlements", () -> scrollHeadingToTop(mc, settlementsHead), new String[] {settlementsHead});
        helpScreen(mc, "own2_help_screen_settlements_end", () -> scrollBy(mc, 80, -1), new String[] {settlementsHead});
        // Config: this mod's synced section "Settlements".
        String gameplay = "guardvillagersgarrison.configuration.section.guardvillagersgarrison.synced.toml";
        configScreen(mc, "own2_config_settlements", new String[] {gameplay, "guardvillagersgarrison.configuration.settlements"});

        // The prompt: 1.5 x the radius from the first settlement's centre (inside the ring), a board placed there is used.
        BlockPos[] first = new BlockPos[1];
        add("remember first centre", 0, () -> first[0] = board);
        java.util.function.IntSupplier ringX = () -> first[0].getX() - io.github.linusx1402.garrison.GarrisonConfig.SETTLEMENT_RADIUS.get() * 3 / 2;
        java.util.function.IntSupplier ringZ = () -> first[0].getZ();
        goTo(mc, "ring", ringX, ringZ);
        add("board in the ring", 20, () -> {
            board = new BlockPos(ringX.getAsInt() + 2, base.getY(), ringZ.getAsInt());
            command(mc, "setblock " + xyz(board) + " guardvillagersgarrison:garrison_board");
        });
        add("use ring board", 0, () -> {
            Vec3 at = Vec3.atCenterOf(board);
            mc.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, at);
            LOG.info(P + "useItemOn -> {}", mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(at, Direction.UP, board, false)));
        });
        untilScreenRetrying(mc, "prompt screen", "BoardPromptScreen");
        shoot(mc, "own2_prompt", null, 10);
        add("close prompt", 10, () -> mc.gui.setScreen(null));

        // A village 400+ blocks away with a territory that reaches beyond its shape reach.
        int[] far = new int[2];
        add("far centre", 0, () -> {
            far[0] = first[0].getX() + 500;
            far[1] = first[0].getZ() + 500;
        });
        goTo(mc, "far village", () -> far[0], () -> far[1]);
        add("register village", 0, () -> onServer(mc, server ->
                GarrisonData.get(server).registerSettlement(io.github.linusx1402.garrison.model.SettlementKind.VILLAGE, mc.level.dimension(),
                        new BlockPos(far[0], base.getY(), far[1]))));
        add("far board", 20, () -> {
            board = new BlockPos(far[0] + 2, base.getY(), far[1]);
            command(mc, "setblock " + xyz(board) + " guardvillagersgarrison:garrison_board");
        });
        add("create far territory", 20, () -> ClientPacketDistributor.sendToServer(new BoardActionPayload(board, new BoardAction.CreateTerritory("Far Watch"))));
        add("settle far territory", 30, () -> {});
        add("fill far territory", 0, () -> onServer(mc, server -> {
            GarrisonData data = GarrisonData.get(server);
            var settlement = data.settlementAt(mc.level.dimension(), board).orElseThrow();
            LOG.info(P + "far settlement {} kind {}", data.name(settlement.id()), settlement.kind());
            int y = base.getY();
            for (var t : data.territoriesOf(settlement.id())) {
                if (!t.name().equals("Far Watch")) continue;
                data.putTerritory(t.withAreas(List.of(new AreaEntry(UUID.randomUUID(),
                                RectArea.of(far[0] + 50, y - 2, far[1] + 50, far[0] + 110, y + 8, far[1] + 110))))
                        .withPosts(List.of(new Post(UUID.randomUUID(), new BlockPos(far[0] + 150, y, far[1]), "Far Tower"))));
            }
        }));
        add("settle far fill", 20, () -> {});
        page(mc, "own2_territories_far_list", "territories", null, null, 10);
        page(mc, "own2_territories_far_warning", "territories", () -> clickRow(mc, "Far Watch"), () -> scrollToWarning(mc), 10);
    }

    // ---- own3a: guard ownership M3a (Guards page kinds/owners, unloaded roster rows, Guard kinds help, data config) ----

    private static final String UNLOADED_NAME = "Gr\u00e4fin R\u00fcdiger von Wei\u00dfenfels-Ostmark";

    /** The server-side guard with this custom name near the board. */
    private static Guard guardNamed(net.minecraft.server.level.ServerPlayer sp, BlockPos around, String name) {
        for (Guard g : sp.level().getEntitiesOfClass(Guard.class, new AABB(around).inflate(16))) {
            if (g.hasCustomName() && g.getCustomName().getString().equals(name)) return g;
        }
        throw new IllegalStateException("no guard named " + name);
    }

    private static void planOwn3a(Minecraft mc) {
        ownNames = true;
        defaultSizes = OWN1;
        UUID alexandra = UUID.nameUUIDFromBytes("uishots-alexandra".getBytes(StandardCharsets.UTF_8));
        String villageLong = LONG_SETTLEMENT; // 32 characters with umlauts and sharp s
        String lang = io.github.linusx1402.garrison.client.screen.help.HelpKeys.LANG_PREFIX;
        add("scene", 0, () -> {
            command(mc, "setblock " + xyz(board) + " guardvillagersgarrison:garrison_board");
            command(mc, "kill @e[type=" + GUARD + "]");
            command(mc, "kill @e[type=minecraft:villager]");
        });
        add("wait kill", 20, () -> {});
        cmd(mc, "garrison commander grant @s", 20);
        add("second player", 0, () -> onServer(mc, server -> GarrisonData.get(server).recordName(alexandra, "Alexandra")));
        add("create territory", 0, () -> ClientPacketDistributor.sendToServer(new BoardActionPayload(board, new BoardAction.CreateTerritory("Northern Watch"))));
        add("settle territory", 40, () -> {});
        add("fill territory", 0, () -> onServer(mc, server -> {
            GarrisonData data = GarrisonData.get(server);
            var settlement = data.settlementAt(mc.level.dimension(), board).orElseThrow();
            for (var t : data.territoriesOf(settlement.id())) {
                if (!t.name().equals("Northern Watch")) continue;
                data.putTerritory(t.withAreas(List.of(new AreaEntry(UUID.randomUUID(),
                                RectArea.of(base.getX() - 8, base.getY() - 2, base.getZ() - 8, base.getX() + 8, base.getY() + 8, base.getZ() + 8))))
                        .withPosts(List.of(new Post(UUID.randomUUID(), base.offset(0, 0, 6), "North Gate"))));
            }
        }));
        add("settle fill", 20, () -> {});
        add("summon guards", 0, () -> {
            for (int i = 0; i < 4; i++) command(mc, "summon guardvillagers:guard " + (board.getX() + 1 + i) + " " + base.getY() + " " + (base.getZ() + 3) + " {NoAI:1b,Silent:1b,Invulnerable:1b,PersistenceRequired:1b}");
        });
        add("settle guards", 40, () -> {});
        add("set membership", 0, () -> onServer(mc, server -> {
            var sp = server.getPlayerList().getPlayer(mc.player.getUUID());
            var data = GarrisonData.get(server);
            var settlement = data.settlementAt(sp.level().dimension(), board).orElseThrow();
            var watch = data.territoriesOf(settlement.id()).stream().filter(t -> t.name().equals("Northern Watch")).findFirst().orElseThrow();
            long now = io.github.linusx1402.garrison.ai.Rosters.now(server);
            List<Guard> found = new ArrayList<>(sp.level().getEntitiesOfClass(Guard.class, new AABB(board).inflate(12)));
            found.sort(java.util.Comparator.comparingDouble(Guard::getX));
            if (found.size() != 4) throw new IllegalStateException("expected 4 guards, found " + found.size());
            String[] names = {villageLong, "Hanne", "Bruno", "Ida"};
            for (int i = 0; i < 4; i++) found.get(i).setCustomName(Component.literal(names[i]));
            var member = io.github.linusx1402.garrison.model.Membership.NONE.joined(settlement.id(), now);
            // two village guards: members without an owner
            for (int i = 0; i < 2; i++) {
                Guard g = found.get(i);
                io.github.linusx1402.garrison.ai.GuardDuties.set(g, g.getData(ModAttachments.GUARD_DUTY).withCommander(java.util.Optional.empty()).withMembership(member));
            }
            // one owned member (owner Alexandra) on the area
            Guard owned = found.get(2);
            io.github.linusx1402.garrison.ai.GuardDuties.set(owned, owned.getData(ModAttachments.GUARD_DUTY)
                    .withCommander(java.util.Optional.of(alexandra)).withMembership(member)
                    .withRole(io.github.linusx1402.garrison.model.GuardRole.AREA).withTerritoryId(java.util.Optional.of(watch.id())));
            // the viewer's personal guard: owned by the player, not a member
            Guard mine = found.get(3);
            io.github.linusx1402.garrison.ai.GuardDuties.set(mine, mine.getData(ModAttachments.GUARD_DUTY)
                    .withCommander(java.util.Optional.of(sp.getUUID())).withMembership(io.github.linusx1402.garrison.model.Membership.NONE));
            // two unloaded members put straight on the roster (bypasses the real unload path): fake UUIDs, no entity
            var overworld = net.minecraft.core.GlobalPos.of(sp.level().dimension(), board.offset(120, 0, 40));
            var nether = net.minecraft.core.GlobalPos.of(net.minecraft.world.level.Level.NETHER, new BlockPos(-64, 70, 32));
            data.putRoster(new io.github.linusx1402.garrison.model.RosterEntry(UUID.nameUUIDFromBytes("uishots-unloaded-1".getBytes(StandardCharsets.UTF_8)),
                    UNLOADED_NAME, java.util.Optional.of(alexandra), java.util.Optional.of(settlement.id()),
                    io.github.linusx1402.garrison.model.GuardRole.AREA, java.util.Optional.of(watch.id()), overworld, now, now, false, false));
            data.putRoster(new io.github.linusx1402.garrison.model.RosterEntry(UUID.nameUUIDFromBytes("uishots-unloaded-2".getBytes(StandardCharsets.UTF_8)),
                    "Nethermann", java.util.Optional.empty(), java.util.Optional.of(settlement.id()),
                    io.github.linusx1402.garrison.model.GuardRole.UNASSIGNED, java.util.Optional.empty(), nether, now, now, false, false));
            LOG.info(P + "roster of {}: {} members, personal guards of the player: {}", settlement.id(), data.members(settlement.id()).size(), data.personalGuards(sp.getUUID()).size());
        }));
        add("settle membership", 40, () -> {});

        page(mc, "own3a_guards_mixed", "guards", null, () -> mouseAway(mc), 10);
        page(mc, "own3a_guards_unloaded_detail", "guards", () -> clickRowScrolling(mc, "Wei\u00dfenfels"), () -> mouseAway(mc), 10);
        page(mc, "own3a_guards_unloaded_nether", "guards", () -> clickRowScrolling(mc, "Nethermann"), () -> mouseAway(mc), 10);
        page(mc, "own3a_guards_village_detail", "guards", () -> clickRowScrolling(mc, "Gro\u00dfwei\u00dfen"), () -> mouseAway(mc), 10);
        page(mc, "own3a_guards_owned_detail", "guards", () -> clickRowScrolling(mc, "Bruno"), () -> mouseAway(mc), 10);

        // The Guard Orders screen of the personal guard, opened on the server like a sneak + right-click.
        add("open orders", 10, () -> onServer(mc, server -> {
            var sp = server.getPlayerList().getPlayer(mc.player.getUUID());
            io.github.linusx1402.garrison.network.GuardScreens.open(sp, guardNamed(sp, board, "Ida"));
        }));
        until("orders screen", () -> screenIs(mc, "GuardScreen"), () -> {});
        shoot(mc, "own3a_guard_orders_personal", null, 10);
        add("close orders", 10, () -> mc.gui.setScreen(null));

        // Help: the Guard kinds section, in the board and in the standalone screen.
        String guardsHead = lang + "h.guards";
        page(mc, "own3a_board_help_guards", "help", null, () -> scrollHeadingToTop(mc, guardsHead), 10, guardsHead);
        page(mc, "own3a_board_help_guards_end", "help", null, () -> scrollBy(mc, 80, -1), 10, guardsHead);
        helpScreen(mc, "own3a_help_screen_guards", () -> scrollHeadingToTop(mc, guardsHead), new String[] {guardsHead});
        helpScreen(mc, "own3a_help_screen_guards_end", () -> scrollBy(mc, 80, -1), new String[] {guardsHead});
        String gameplay = "guardvillagersgarrison.configuration.section.guardvillagersgarrison.synced.toml";
        configScreen(mc, "own3a_config_data", new String[] {gameplay, "guardvillagersgarrison.configuration.data"});
        // Does the NeoForge list scroll with the wheel? The rows below "Guards on duty" at the smallest size.
        configScreen(mc, "own3a_config_gameplay_scrolled", new String[] {gameplay}, () -> scrollBy(mc, 40, -1));

        // A second, fresh settlement 500 blocks away: no members, no own guard near.
        BlockPos[] first = new BlockPos[1];
        int[] far = new int[2];
        add("far centre", 0, () -> {
            first[0] = board;
            far[0] = board.getX() + 500;
            far[1] = board.getZ() + 500;
        });
        goTo(mc, "far village", () -> far[0], () -> far[1]);
        goTo(mc, "far village again", () -> far[0], () -> far[1]); // the first platform can fail while the far chunks load
        add("register village", 0, () -> onServer(mc, server ->
                GarrisonData.get(server).registerSettlement(io.github.linusx1402.garrison.model.SettlementKind.VILLAGE, mc.level.dimension(),
                        new BlockPos(far[0], base.getY(), far[1]))));
        add("far board", 20, () -> {
            board = new BlockPos(far[0] + 2, base.getY(), far[1]);
            command(mc, "setblock " + xyz(board) + " guardvillagersgarrison:garrison_board");
        });
        add("settle far board", 20, () -> {});
        page(mc, "own3a_guards_empty", "guards", null, () -> { clearChat(mc); mouseAway(mc); }, 10);
        add("back", 0, () -> {
            board = first[0];
            command(mc, "tp @s " + first[0].getX() + " " + base.getY() + " " + (first[0].getZ() - 2));
        });
        add("settle back", 40, () -> {});
    }

    // ---- own3b: guard ownership M3b (recruit, move in/out, ownership lines, Garrison card, getting help, guards config) ----

    /** The three sizes of the speed-up rules: 640x480@2 (the 320x240 minimum), 1280x720@2, 1600x1000@auto (resolves to 4). */
    private static final int[][] OWN_FAST = {{640, 480, 2}, {1280, 720, 2}, {1600, 1000, 0}};
    private static final String VILLAGE_GUARD_LONG = "Gr\u00fc\u00dfgott-Wei\u00dfenfelser Torw\u00e4chter"; // 32 characters
    private static final String UNLOADED_OWN = "Ritter Gr\u00fcnwald von Ostmark";
    private static final int CAP_DEFAULT = -1;
    private static final int CAP_COUNT = -2;
    private static boolean capsTouched;

    /** Puts the two guard caps back to their defaults (the plan does it after each scene; {@link #finish} again as a safety net). */
    private static void restoreCaps() {
        if (!capsTouched) return;
        try {
            io.github.linusx1402.garrison.GarrisonConfig.SETTLEMENT_GUARD_CAP.set(io.github.linusx1402.garrison.GarrisonConfig.SETTLEMENT_GUARD_CAP.getDefault());
            io.github.linusx1402.garrison.GarrisonConfig.PERSONAL_GUARD_CAP.set(io.github.linusx1402.garrison.GarrisonConfig.PERSONAL_GUARD_CAP.getDefault());
            capsTouched = false;
        } catch (RuntimeException e) {
            LOG.warn(P + "could not restore the caps", e);
        }
    }

    private static net.minecraft.server.level.ServerPlayer viewer(net.minecraft.server.MinecraftServer server, Minecraft mc) {
        return server.getPlayerList().getPlayer(mc.player.getUUID());
    }

    /** Reputation and the emeralds in the inventory of the viewer (survival: creative players pay nothing). */
    private static void own3bState(Minecraft mc, String what, double reputation, int emeralds) {
        add(what, 10, () -> onServer(mc, server -> {
            var sp = viewer(server, mc);
            GarrisonData.get(server).updateStanding(sp.getUUID(), s -> s.withReputation(reputation));
            var inv = sp.getInventory();
            for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).is(net.minecraft.world.item.Items.EMERALD)) inv.setItem(i, net.minecraft.world.item.ItemStack.EMPTY);
            if (emeralds > 0) inv.add(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.EMERALD, emeralds));
            LOG.info(P + "state: reputation {}, emeralds {}", reputation, emeralds);
        }));
    }

    /** A literal cap, {@link #CAP_DEFAULT}, or {@link #CAP_COUNT} (the current member count / the viewer's personal count). */
    private static void own3bCaps(Minecraft mc, String what, int settlementCap, int personalCap) {
        add(what, 10, () -> onServer(mc, server -> {
            capsTouched = true;
            var sp = viewer(server, mc);
            GarrisonData data = GarrisonData.get(server);
            var settlement = data.settlementAt(sp.level().dimension(), board).orElseThrow();
            var sc = io.github.linusx1402.garrison.GarrisonConfig.SETTLEMENT_GUARD_CAP;
            var pc = io.github.linusx1402.garrison.GarrisonConfig.PERSONAL_GUARD_CAP;
            int s = settlementCap == CAP_DEFAULT ? sc.getDefault() : settlementCap == CAP_COUNT ? io.github.linusx1402.garrison.settlement.Caps.members(data, settlement) : settlementCap;
            int p = personalCap == CAP_DEFAULT ? pc.getDefault() : personalCap == CAP_COUNT ? io.github.linusx1402.garrison.settlement.Caps.personal(data, sp.getUUID()) : personalCap;
            sc.set(s);
            pc.set(p);
            LOG.info(P + "caps: settlement {}, personal {}", sc.get(), pc.get());
        }));
    }

    /** The Guards page with {@code select} (a part of a row's text) selected, or nothing selected. */
    private static void guardsScene(Minecraft mc, String shot, String select) {
        page(mc, "own3b_" + shot, "guards", select == null ? null : () -> clickRowScrolling(mc, select), () -> mouseAway(mc), 10);
    }

    /** The Guard Orders screen of the named guard, opened on the server like a sneak + right-click. */
    private static void ordersScene(Minecraft mc, String shot, String guard, String cardKey) {
        add("open orders " + guard, 10, () -> onServer(mc, server -> {
            var sp = viewer(server, mc);
            io.github.linusx1402.garrison.network.GuardScreens.open(sp, guardNamed(sp, board, guard));
        }));
        until("orders screen " + shot, () -> screenIs(mc, "GuardScreen"), () -> {});
        if (cardKey != null) {
            until("card " + cardKey, () -> present(mc, cardKey), () -> {});
            add("click " + cardKey, 10, () -> click(mc, cardKey));
        }
        shoot(mc, "own3b_" + shot, () -> mouseAway(mc), 10);
        add("close orders", 10, () -> mc.gui.setScreen(null));
    }

    private static void planOwn3b(Minecraft mc) {
        ownNames = true;
        defaultSizes = OWN_FAST;
        UUID alexandra = UUID.nameUUIDFromBytes("uishots-alexandra".getBytes(StandardCharsets.UTF_8));
        String lang = io.github.linusx1402.garrison.client.screen.help.HelpKeys.LANG_PREFIX;
        add("scene", 0, () -> {
            command(mc, "setblock " + xyz(board) + " guardvillagersgarrison:garrison_board");
            command(mc, "kill @e[type=" + GUARD + "]");
            command(mc, "kill @e[type=minecraft:villager]");
        });
        add("wait kill", 20, () -> {});
        // Settlements and the territory are written straight into the data: the viewer has no rank yet and gets it later.
        add("settlements", 0, () -> onServer(mc, server -> {
            var sp = viewer(server, mc);
            GarrisonData data = GarrisonData.get(server);
            data.recordName(alexandra, "Alexandra");
            data.updateStanding(alexandra, s -> s.withTrusted(sp.getUUID(), true));
            var kind = io.github.linusx1402.garrison.model.SettlementKind.VILLAGE;
            var home = data.registerSettlement(kind, sp.level().dimension(), base);
            data.setCustomName(home.id(), LONG_SETTLEMENT);
            var far = data.registerSettlement(kind, sp.level().dimension(), new BlockPos(base.getX() + 600, base.getY(), base.getZ() + 600));
            data.setCustomName(far.id(), "Eichenhain");
            var watch = io.github.linusx1402.garrison.model.Territory.create(UUID.randomUUID(), "Northern Watch", home.id(), sp.getUUID())
                    .withAreas(List.of(new AreaEntry(UUID.randomUUID(), RectArea.of(base.getX() - 8, base.getY() - 2, base.getZ() - 8, base.getX() + 8, base.getY() + 8, base.getZ() + 8))))
                    .withPosts(List.of(new Post(UUID.randomUUID(), base.offset(0, 0, 6), "North Gate")));
            data.putTerritory(watch);
            sp.setGameMode(GameType.SURVIVAL);
            LOG.info(P + "settlement {} ({}), far {} ({})", home.id(), data.name(home.id()), far.id(), data.name(far.id()));
        }));
        add("settle settlements", 20, () -> {});
        add("summon guards", 0, () -> {
            for (int i = 0; i < 7; i++) command(mc, "summon guardvillagers:guard " + (board.getX() + 1 + i) + " " + base.getY() + " " + (base.getZ() + 3) + " {NoAI:1b,Silent:1b,Invulnerable:1b,PersistenceRequired:1b}");
        });
        add("settle guards", 40, () -> {});
        add("set guards", 0, () -> onServer(mc, server -> {
            var sp = viewer(server, mc);
            GarrisonData data = GarrisonData.get(server);
            var home = data.settlementAt(sp.level().dimension(), board).orElseThrow();
            var far = data.settlementAt(sp.level().dimension(), new BlockPos(base.getX() + 600, base.getY(), base.getZ() + 600)).orElseThrow();
            var watch = data.territoriesOf(home.id()).stream().findFirst().orElseThrow();
            long now = io.github.linusx1402.garrison.ai.Rosters.now(server);
            List<Guard> found = new ArrayList<>(sp.level().getEntitiesOfClass(Guard.class, new AABB(board).inflate(12)));
            found.sort(java.util.Comparator.comparingDouble(Guard::getX));
            if (found.size() != 7) throw new IllegalStateException("expected 7 guards, found " + found.size());
            String[] names = {VILLAGE_GUARD_LONG, "Hanne", "Ida", "Bruno", "Karl", "Mira", "Wanderer"};
            for (int i = 0; i < 7; i++) found.get(i).setCustomName(Component.literal(names[i]));
            var none = io.github.linusx1402.garrison.model.Membership.NONE;
            var member = none.joined(home.id(), now);
            // 0..2: village guards, members without an owner
            for (int i = 0; i < 3; i++) {
                Guard g = found.get(i);
                io.github.linusx1402.garrison.ai.GuardDuties.set(g, g.getData(ModAttachments.GUARD_DUTY).withCommander(java.util.Optional.empty()).withMembership(member));
            }
            // 3: owned member of S, owned by the viewer, recruited from T
            Guard owned = found.get(3);
            io.github.linusx1402.garrison.ai.GuardDuties.set(owned, owned.getData(ModAttachments.GUARD_DUTY)
                    .withCommander(java.util.Optional.of(sp.getUUID())).withMembership(member.withOrigin(java.util.Optional.of(far.id())))
                    .withRole(io.github.linusx1402.garrison.model.GuardRole.AREA).withTerritoryId(java.util.Optional.of(watch.id())));
            // 4: the viewer's personal guard (its origin is set late: an origin in S raises the recruit cost)
            Guard mine = found.get(4);
            io.github.linusx1402.garrison.ai.GuardDuties.set(mine, mine.getData(ModAttachments.GUARD_DUTY)
                    .withCommander(java.util.Optional.of(sp.getUUID())).withMembership(none));
            // 5: Alexandra's personal guard (she trusts the viewer)
            Guard hers = found.get(5);
            io.github.linusx1402.garrison.ai.GuardDuties.set(hers, hers.getData(ModAttachments.GUARD_DUTY)
                    .withCommander(java.util.Optional.of(alexandra)).withMembership(none));
            // 6: a stray
            Guard stray = found.get(6);
            io.github.linusx1402.garrison.ai.GuardDuties.set(stray, stray.getData(ModAttachments.GUARD_DUTY)
                    .withCommander(java.util.Optional.empty()).withMembership(none));
            // an unloaded owned member put straight on the roster
            data.putRoster(new io.github.linusx1402.garrison.model.RosterEntry(UUID.nameUUIDFromBytes("uishots-unloaded-own".getBytes(StandardCharsets.UTF_8)),
                    UNLOADED_OWN, java.util.Optional.of(sp.getUUID()), java.util.Optional.of(home.id()),
                    io.github.linusx1402.garrison.model.GuardRole.AREA, java.util.Optional.of(watch.id()),
                    net.minecraft.core.GlobalPos.of(sp.level().dimension(), board.offset(120, 0, 40)), now, now, false, false, java.util.Optional.of(far.id())));
            LOG.info(P + "members {}, personal guards {}", data.members(home.id()).size(), data.personalGuards(sp.getUUID()).size());
        }));
        add("settle membership", 40, () -> {});

        // ---- no rank ----
        own3bState(mc, "reputation 200, 20 emeralds", 200, 20);
        ordersScene(mc, "guard_orders_village_norank", "Hanne", null);
        own3bState(mc, "reputation 100", 100, 20);
        guardsScene(mc, "guards_village_recruit_norep", "Hanne");

        // ---- the commander rank (permanent) ----
        add("grant the rank", 10, () -> onServer(mc, server -> io.github.linusx1402.garrison.reputation.ReputationService.grantCommander(viewer(server, mc))));
        own3bState(mc, "reputation 200, 20 emeralds", 200, 20);
        guardsScene(mc, "guards_village_commander", "Hanne");
        guardsScene(mc, "guards_village_longname", "Gr\u00fc\u00dfgott");
        ordersScene(mc, "guard_orders_village_recruit", "Hanne", null);
        own3bState(mc, "3 emeralds", 200, 3);
        guardsScene(mc, "guards_village_recruit_noemeralds", "Hanne");
        ordersScene(mc, "guard_orders_village_recruit_disabled", "Hanne", null);
        own3bState(mc, "20 emeralds", 200, 20);
        own3bCaps(mc, "personal cap = count", CAP_DEFAULT, CAP_COUNT);
        guardsScene(mc, "guards_village_recruit_noslot", "Hanne");
        own3bCaps(mc, "caps default", CAP_DEFAULT, CAP_DEFAULT);

        // ---- the settlement cap ----
        own3bCaps(mc, "settlement cap 2", 2, CAP_DEFAULT);
        guardsScene(mc, "guards_overcap", null);
        page(mc, "own3b_settlement_garrison_overcap", "settlement", null, () -> { scrollBy(mc, 80, -1); mouseAway(mc); }, 10);
        own3bCaps(mc, "settlement cap = members", CAP_COUNT, CAP_DEFAULT);
        guardsScene(mc, "guards_personal_movein_full", "Karl");
        page(mc, "own3b_settlement_garrison_full", "settlement", null, () -> { scrollBy(mc, 80, -1); mouseAway(mc); }, 10);
        own3bCaps(mc, "caps default", CAP_DEFAULT, CAP_DEFAULT);
        guardsScene(mc, "guards_personal_movein", "Karl");
        guardsScene(mc, "guards_owned_moveout", "Bruno");
        own3bCaps(mc, "personal cap = count", CAP_DEFAULT, CAP_COUNT);
        guardsScene(mc, "guards_owned_moveout_noslot", "Bruno");
        own3bCaps(mc, "caps default", CAP_DEFAULT, CAP_DEFAULT);

        // ---- other kinds, the list, the hub and the Settlement page ----
        guardsScene(mc, "guards_trusted_personal", "Mira");
        guardsScene(mc, "guards_stray", "Wanderer");
        guardsScene(mc, "guards_unloaded_detail", "Ostmark");
        guardsScene(mc, "guards_mixed", null);
        page(mc, "own3b_settlement_garrison", "settlement", null, () -> mouseAway(mc), 10);
        page(mc, "own3b_settlement_garrison_end", "settlement", null, () -> { scrollBy(mc, 80, -1); mouseAway(mc); }, 10);
        page(mc, "own3b_board_hub", "home", null, () -> mouseAway(mc), 10);

        // The personal guard now has an origin (S), for the Guard Orders screen.
        add("origin of the personal guard", 10, () -> onServer(mc, server -> {
            var sp = viewer(server, mc);
            var home = GarrisonData.get(server).settlementAt(sp.level().dimension(), board).orElseThrow();
            Guard karl = guardNamed(sp, board, "Karl");
            var duty = karl.getData(ModAttachments.GUARD_DUTY);
            io.github.linusx1402.garrison.ai.GuardDuties.set(karl, duty.withMembership(duty.membership().withOrigin(java.util.Optional.of(home.id()))));
        }));
        ordersScene(mc, "guard_orders_personal", "Karl", LANG + "guard.card.assign");
        page(mc, "own3b_guard_release_page", "guards", () -> clickRowScrolling(mc, "Bruno"), () -> mouseAway(mc), 10, LANG + "guard.card.release");

        // ---- help and config ----
        String gettingHead = lang + "h.getting";
        String guardsHead = lang + "h.guards";
        page(mc, "own3b_board_help_getting", "help", null, () -> scrollHeadingToTop(mc, gettingHead), 10, gettingHead);
        page(mc, "own3b_board_help_getting_end", "help", null, () -> scrollBy(mc, 80, -1), 10, gettingHead);
        helpScreen(mc, "own3b_help_screen_getting", () -> scrollHeadingToTop(mc, gettingHead), new String[] {gettingHead});
        helpScreen(mc, "own3b_help_screen_getting_end", () -> scrollBy(mc, 80, -1), new String[] {gettingHead});
        page(mc, "own3b_board_help_guards", "help", null, () -> scrollHeadingToTop(mc, guardsHead), 10, guardsHead);
        String gameplay = "guardvillagersgarrison.configuration.section.guardvillagersgarrison.synced.toml";
        configScreen(mc, "own3b_config_guards", new String[] {gameplay, "guardvillagersgarrison.configuration.guards"});
        configScreen(mc, "own3b_config_guards_end", new String[] {gameplay, "guardvillagersgarrison.configuration.guards"}, () -> scrollBy(mc, 40, -1));
        add("restore caps", 10, () -> onServer(mc, server -> restoreCaps()));
    }

    // ---- ownall: the full sweep of M5 (every screen of the mod, all five sizes, in few client runs) ------------------

    private static final String GAMEPLAY = "guardvillagersgarrison.configuration.section.guardvillagersgarrison.synced.toml";
    private static final String CFG = "guardvillagersgarrison.configuration.";
    private static final String[] CONFIG_SECTIONS = {"reputation", "repeats", "service", "chase", "distances", "settlements", "duty",
            "data", "guards", "camp", "villageBuildings", "worldgenGuards", "mounted"};
    private static final String[] ALL_GUARDS = {VILLAGE_GUARD_LONG, "Hanne", "Ida", "Bruno", "Karl", "Mira", "Wanderer", "Greta", "Otto", "Fritz", "Linde"};
    private static final String PK = "screen." + GarrisonMod.MOD_ID + ".personal.";
    private static final UUID ALEXANDRA = UUID.nameUUIDFromBytes("uishots-alexandra".getBytes(StandardCharsets.UTF_8));
    private static final String GISELA = "Gisela die Weitgereiste";
    private static final String NETHERMANN = "Nethermann";
    private static String[] parts = new String[0];
    /** Flag word {@code sizes=fix}: the ownall sweep shoots only 640x480@2 and 1280x720@3 (a reshoot of fixed screens). */
    private static boolean fixSizes;
    private static final int[][] OWN_FIX = {{640, 480, 2}, {1280, 720, 3}};
    /** {@code base=x,y,z} in the flag file: the world's fixed scene origin (where the first run stood), so a later run that starts elsewhere still finds the board and the guards. */
    private static BlockPos baseOverride;

    /** Parts of the sweep named after the world in the flag file (A, B, C, D); none named means all of them. */
    private static boolean part(String p) {
        if (parts.length == 0) return true;
        for (String s : parts) if (s.equalsIgnoreCase(p) || s.equalsIgnoreCase(p.substring(0, 1))) return true;
        return false;
    }

    private static void planOwnAll(Minecraft mc) {
        ownNames = true;
        defaultSizes = fixSizes ? OWN_FIX : OWN1;
        if (part("T")) {
            // The disabled "Gameplay settings" button with its tooltip (the mouse rests on it).
            add("open config screen (tip)", 10, () -> mc.gui.setScreen(garrisonConfigScreen(net.neoforged.fml.ModList.get().getModContainerById(GarrisonMod.MOD_ID).orElseThrow())));
            until("config screen (tip)", () -> mc.gui.screen() != null && mc.gui.screen().getClass().getName().contains("Config"), () -> {});
            add("config settle (tip)", 10, () -> {});
            shoot(mc, "ownall_config_title_gameplay_tip", () -> hoverInList(mc, "Gameplay settings"), 40);
            add("close config screen (tip)", 10, () -> mc.gui.setScreen(null));
        }
        if (part("A")) {
            // On the title screen: no world, so the synced config shows its defaults.
            configScreen(mc, "ownall_config_title_top", new String[0]);
            configScreen(mc, "ownall_config_title_gameplay", new String[] {GAMEPLAY});
        }
        enterWorld(mc);
        if (baseOverride != null) {
            add("to the base", 40, () -> {
                base = baseOverride;
                board = base.offset(2, 0, 0);
                command(mc, String.format(java.util.Locale.ROOT, "tp @s %.1f %d %.1f", base.getX() + 0.5, base.getY(), base.getZ() + 0.5));
            });
            add("settle at the base", 160, () -> LOG.info(P + "base fixed at {}, board at {}", base, board));
        }
        if (part("A")) ownAllA(mc);
        if (part("B1")) ownAllB1(mc);
        if (part("B2")) ownAllB2(mc);
        if (part("B3")) ownAllB3(mc, true);
        if (part("B3A")) ownAllB3(mc, false);
        if (part("B4")) ownAllB4(mc);
        if (part("C")) ownAllC(mc);
        if (part("D")) ownAllD(mc);
        if (part("E")) ownAllE(mc);
        if (part("F")) ownAllF(mc);
        if (part("G")) ownAllG(mc);
        add("restore", 10, () -> onServer(mc, server -> restoreCaps()));
    }

    private static void allGuards(Minecraft mc, String shot, String select, String... tabKeys) {
        page(mc, "ownall_" + shot, "guards", select == null ? null : () -> clickRowScrolling(mc, select), () -> mouseAway(mc), 10, tabKeys);
    }

    /** The Guard Orders screen of the named guard (opened like a sneak + right-click); the cards are clicked in order before the shot. */
    private static void allOrders(Minecraft mc, String shot, String guard, String... cardKeys) {
        add("open orders " + guard, 10, () -> onServer(mc, server -> {
            var sp = viewer(server, mc);
            io.github.linusx1402.garrison.network.GuardScreens.open(sp, guardNamed(sp, board, guard));
        }));
        until("orders screen " + shot, () -> screenIs(mc, "GuardScreen"), () -> {});
        for (String key : cardKeys) {
            until("card " + key, () -> present(mc, key), () -> {});
            add("click " + key, 10, () -> click(mc, key));
        }
        shoot(mc, "ownall_" + shot, () -> mouseAway(mc), 10);
        add("close orders", 10, () -> mc.gui.setScreen(null));
    }

    /** The Personal Guards screen (key G): optionally a row selected and buttons clicked ({@code settle} ticks after the clicks), then the shot. */
    private static void personalScene(Minecraft mc, String shot, String select, String[] clicks, int settle, Runnable prep) {
        add("press G " + shot, 10, () -> KeyMapping.click(io.github.linusx1402.garrison.client.screen.PersonalClient.OPEN_KEY.getKey()));
        until("personal screen " + shot, () -> screenIs(mc, "PersonalGuardsScreen"), () -> {});
        add("personal settle " + shot, 10, () -> {});
        if (select != null) {
            until("personal rows " + shot, () -> hasRow(mc), () -> {});
            add("select " + select, 10, () -> clickRowScrolling(mc, select));
        }
        for (String key : clicks) {
            until("personal widget " + key, () -> present(mc, key), () -> {});
            add("click " + key, 10, () -> click(mc, key));
        }
        if (settle > 0) add("settle " + shot, settle, () -> {});
        shoot(mc, "ownall_" + shot, () -> {
            mouseAway(mc);
            if (prep != null) prep.run();
        }, 10);
        add("close personal", 10, () -> mc.gui.setScreen(null));
    }

    private static void personalScene(Minecraft mc, String shot, String select, String... clicks) {
        personalScene(mc, shot, select, clicks, 0, null);
    }

    /** One territory on the Territories page: selected, optionally one of its places expanded, optionally more widgets clicked. */
    private static void territoryScene(Minecraft mc, String shot, String territory, String place, boolean map, String... clicks) {
        openBoard(mc);
        add("go territories", 10, () -> click(mc, LANG + "board.menu.territories"));
        until("rows of " + shot, () -> hasRow(mc), () -> {});
        add("select " + territory, 10, () -> clickRowScrolling(mc, territory));
        if (place != null) add("open place " + place, 10, () -> clickRowScrolling(mc, place));
        for (String key : clicks) {
            until("widget " + key, () -> present(mc, key), () -> {});
            add("click " + key, 10, () -> click(mc, key));
        }
        shoot(mc, "ownall_" + shot, () -> {
            if (map) scrollToMapIfFits(mc);
            if (place != null) scrollToTopAt(mc, w -> w.getClass().getSimpleName().equals("RowButton") && w.getMessage().getString().contains(place));
            mouseAway(mc);
        }, 10);
        add("close", 10, () -> mc.gui.setScreen(null));
    }

    /** A config section: the top of its page, then (when it can be longer than the window) the end of it. */
    private static void configSection(Minecraft mc, String shot, String section) {
        add("open config screen", 10, () -> {
            var container = net.neoforged.fml.ModList.get().getModContainerById(GarrisonMod.MOD_ID).orElseThrow();
            mc.gui.setScreen(garrisonConfigScreen(container));
        });
        until("config screen", () -> mc.gui.screen() != null && mc.gui.screen().getClass().getName().contains("Config"), () -> {});
        add("config settle", 10, () -> {});
        add("config open gameplay", 10, () -> clickDeepIfListed(mc, GAMEPLAY));
        String key = CFG + section;
        for (int n = 0; n < 14; n++) add("config scroll to " + key, 3, () -> scrollConfigSection(mc, key, false));
        add("config open " + key, 10, () -> scrollConfigSection(mc, key, true));
        shoot(mc, shot, () -> mouseAway(mc), 10);
        shoot(mc, shot + "_end", () -> {
            mouseAway(mc);
            scrollBy(mc, 60, -1);
            mouseAway(mc);
        }, 10);
        add("close config screen", 10, () -> mc.gui.setScreen(null));
    }

    private static void ownAllA(Minecraft mc) {
        add("scene", 0, () -> {
            command(mc, "setblock " + xyz(board) + " guardvillagersgarrison:garrison_board");
            command(mc, "kill @e[type=" + GUARD + "]");
            command(mc, "kill @e[type=minecraft:villager]");
            command(mc, "gamemode survival");
        });
        add("wait kill", 30, () -> {});
        // The standing page in its states, without the rank (the rank is permanent, so everything without it comes first).
        page(mc, "ownall_hub_norank_empty", "home", null, () -> mouseAway(mc), 10);
        standing(mc, 0, 0, false);
        page(mc, "ownall_standing_nothing", "standing", null, () -> mouseAway(mc), 10);
        standing(mc, 120, 0, false);
        page(mc, "ownall_standing_reputation_only", "standing", null, () -> mouseAway(mc), 10);
        standing(mc, 60, 25, false);
        page(mc, "ownall_standing_service_only", "standing", null, () -> mouseAway(mc), 10);
        standing(mc, 120, 25, false);
        page(mc, "ownall_standing_ready", "standing", null, () -> mouseAway(mc), 10);
        allGuards(mc, "guards_empty", null);
        page(mc, "ownall_territories_empty_norank", "territories", null, () -> mouseAway(mc), 10);
        page(mc, "ownall_trust_empty_norank", "trust", null, () -> mouseAway(mc), 10);
        page(mc, "ownall_settlement_norank", "settlement", null, () -> mouseAway(mc), 10);
        personalScene(mc, "personal_empty", null);

        // The cast: one settlement (the board's), a far village T, Alexandra, a territory with named areas, and eleven guards.
        add("settlements", 0, () -> onServer(mc, server -> {
            var sp = viewer(server, mc);
            GarrisonData data = GarrisonData.get(server);
            data.recordName(ALEXANDRA, "Alexandra");
            data.updateStanding(ALEXANDRA, s -> s.withTrusted(sp.getUUID(), true));
            var home = data.settlementAt(sp.level().dimension(), board).orElseThrow();
            var far = data.registerSettlement(io.github.linusx1402.garrison.model.SettlementKind.VILLAGE, sp.level().dimension(),
                    new BlockPos(base.getX() + 600, base.getY(), base.getZ() + 600));
            data.setCustomName(far.id(), "Eichenhain");
            Post good = new Post(UUID.randomUUID(), base.offset(0, 0, 6), "North Gate");
            Post floating = new Post(UUID.randomUUID(), base.offset(7, 9, 6), "Watch Tower");
            var watch = io.github.linusx1402.garrison.model.Territory.create(UUID.randomUUID(), "Northern Watch", home.id(), sp.getUUID())
                    .withAreas(List.of(
                            new AreaEntry(UUID.randomUUID(), RectArea.of(base.getX() - 8, base.getY() - 2, base.getZ() - 8, base.getX() + 8, base.getY() + 8, base.getZ() + 8), "Gate Yard"),
                            new AreaEntry(UUID.randomUUID(), RectArea.of(base.getX() + 12, base.getY() - 2, base.getZ() + 4, base.getX() + 20, base.getY() + 8, base.getZ() + 14), "Back Field")))
                    .withPosts(List.of(good, floating))
                    .withRoutes(TestRoutes.of(List.of(base.offset(-6, 0, -6), base.offset(6, 0, -6), base.offset(6, 0, 6))));
            data.putTerritory(watch);
            data.markBlocked(watch.id(), new io.github.linusx1402.garrison.model.BlockedSpot(floating.id(), io.github.linusx1402.garrison.model.BlockedSpot.POST, floating.pos(), "no_floor"));
            var mill = io.github.linusx1402.garrison.model.Territory.create(UUID.randomUUID(), "Mill Quarter", home.id(), sp.getUUID())
                    .withAreas(List.of(new AreaEntry(UUID.randomUUID(), RectArea.of(base.getX() - 20, base.getY() - 2, base.getZ() + 20, base.getX() - 10, base.getY() + 8, base.getZ() + 30))))
                    .withPosts(List.of(new Post(UUID.randomUUID(), base.offset(-15, 0, 24), "Mill Door")));
            data.putTerritory(mill);
            data.putTerritory(io.github.linusx1402.garrison.model.Territory.create(UUID.randomUUID(), "Empty Camp", home.id(), sp.getUUID()));
            LOG.info(P + "settlement {} ({}), far {} ({})", home.id(), data.name(home.id()), far.id(), data.name(far.id()));
        }));
        add("settle settlements", 20, () -> {});
        add("summon guards", 0, () -> {
            for (int i = 0; i < ALL_GUARDS.length; i++) command(mc, "summon guardvillagers:guard " + (board.getX() - 6 + i) + " " + base.getY() + " " + (base.getZ() + 3) + " {NoAI:1b,Silent:1b,Invulnerable:1b,PersistenceRequired:1b}");
        });
        add("settle guards", 40, () -> {});
        add("set guards", 0, () -> onServer(mc, server -> {
            var sp = viewer(server, mc);
            GarrisonData data = GarrisonData.get(server);
            var home = data.settlementAt(sp.level().dimension(), board).orElseThrow();
            var far = data.settlementAt(sp.level().dimension(), new BlockPos(base.getX() + 600, base.getY(), base.getZ() + 600)).orElseThrow();
            var watch = data.territoriesOf(home.id()).stream().filter(t -> t.name().equals("Northern Watch")).findFirst().orElseThrow();
            long now = io.github.linusx1402.garrison.ai.Rosters.now(server);
            List<Guard> found = new ArrayList<>(sp.level().getEntitiesOfClass(Guard.class, new AABB(board).inflate(14)));
            found.sort(java.util.Comparator.comparingDouble(Guard::getX));
            if (found.size() != ALL_GUARDS.length) throw new IllegalStateException("expected " + ALL_GUARDS.length + " guards, found " + found.size());
            for (int i = 0; i < ALL_GUARDS.length; i++) found.get(i).setCustomName(Component.literal(ALL_GUARDS[i]));
            var none = io.github.linusx1402.garrison.model.Membership.NONE;
            var member = none.joined(home.id(), now);
            var dim = sp.level().dimension();
            for (int i = 0; i < 2; i++) { // village guards
                Guard g = found.get(i);
                io.github.linusx1402.garrison.ai.GuardDuties.set(g, g.getData(ModAttachments.GUARD_DUTY).withCommander(java.util.Optional.empty()).withMembership(member));
            }
            Guard ida = found.get(2); // a village guard on the post, stuck
            io.github.linusx1402.garrison.ai.GuardDuties.set(ida, ida.getData(ModAttachments.GUARD_DUTY).withCommander(java.util.Optional.empty()).withMembership(member)
                    .withRole(io.github.linusx1402.garrison.model.GuardRole.POST).withTerritoryId(java.util.Optional.of(watch.id()))
                    .withPostId(java.util.Optional.of(watch.posts().get(0).id())));
            Guard owned = found.get(3); // Bruno: owned member of S, recruited from T
            io.github.linusx1402.garrison.ai.GuardDuties.set(owned, owned.getData(ModAttachments.GUARD_DUTY)
                    .withCommander(java.util.Optional.of(sp.getUUID())).withMembership(member.withOrigin(java.util.Optional.of(far.id())))
                    .withRole(io.github.linusx1402.garrison.model.GuardRole.AREA).withTerritoryId(java.util.Optional.of(watch.id())));
            for (int i : new int[] {4, 7, 8, 9, 10}) { // Karl, Greta, Otto, Fritz, Linde: the viewer's personal guards
                Guard g = found.get(i);
                var duty = g.getData(ModAttachments.GUARD_DUTY).withCommander(java.util.Optional.of(sp.getUUID())).withMembership(none);
                if (i == 8) duty = duty.withRole(io.github.linusx1402.garrison.model.GuardRole.STAY).withHome(java.util.Optional.of(net.minecraft.core.GlobalPos.of(dim, g.blockPosition())));
                io.github.linusx1402.garrison.ai.GuardDuties.set(g, duty);
            }
            Guard hers = found.get(5); // Mira: Alexandra's personal guard
            io.github.linusx1402.garrison.ai.GuardDuties.set(hers, hers.getData(ModAttachments.GUARD_DUTY).withCommander(java.util.Optional.of(ALEXANDRA)).withMembership(none));
            Guard stray = found.get(6);
            io.github.linusx1402.garrison.ai.GuardDuties.set(stray, stray.getData(ModAttachments.GUARD_DUTY).withCommander(java.util.Optional.empty()).withMembership(none));
            // roster-only guards: an owned member that is not loaded, a personal guard far away, one in the Nether that was following
            data.putRoster(new io.github.linusx1402.garrison.model.RosterEntry(UUID.nameUUIDFromBytes("uishots-unloaded-own".getBytes(StandardCharsets.UTF_8)),
                    UNLOADED_OWN, java.util.Optional.of(sp.getUUID()), java.util.Optional.of(home.id()),
                    io.github.linusx1402.garrison.model.GuardRole.AREA, java.util.Optional.of(watch.id()),
                    net.minecraft.core.GlobalPos.of(dim, board.offset(120, 0, 40)), now, now, false, false, java.util.Optional.of(far.id())));
            data.putRoster(new io.github.linusx1402.garrison.model.RosterEntry(UUID.nameUUIDFromBytes("uishots-gisela".getBytes(StandardCharsets.UTF_8)),
                    GISELA, java.util.Optional.of(sp.getUUID()), java.util.Optional.empty(), io.github.linusx1402.garrison.model.GuardRole.UNASSIGNED,
                    java.util.Optional.empty(), net.minecraft.core.GlobalPos.of(dim, board.offset(-150, 0, 90)), now, 0, false, false, java.util.Optional.empty()));
            data.putRoster(new io.github.linusx1402.garrison.model.RosterEntry(UUID.nameUUIDFromBytes("uishots-nethermann".getBytes(StandardCharsets.UTF_8)),
                    NETHERMANN, java.util.Optional.of(sp.getUUID()), java.util.Optional.empty(), io.github.linusx1402.garrison.model.GuardRole.UNASSIGNED,
                    java.util.Optional.empty(), net.minecraft.core.GlobalPos.of(net.minecraft.world.level.Level.NETHER, new BlockPos(-64, 70, 32)), now, 0, false, true, java.util.Optional.empty()));
            // Greta follows the viewer
            var res = io.github.linusx1402.garrison.command.GuardOrders.follow(sp, found.get(7));
            LOG.info(P + "members {}, personal guards {}, follow -> {}", data.members(home.id()).size(), data.personalGuards(sp.getUUID()).size(), res);
        }));
        add("settle membership", 40, () -> {});
        // Stuck is forced only now, after the duties were validated: the first validation of a duty that was just set may repair it,
        // and a changed target clears the flag (that is why the stuck scenes used to show nothing).
        add("force stuck", 0, () -> onServer(mc, server -> {
            var sp = viewer(server, mc);
            Guard ida = guardNamed(sp, board, "Ida");
            var home = GarrisonData.get(server).settlementAt(sp.level().dimension(), board).orElseThrow();
            var watch = GarrisonData.get(server).territoriesOf(home.id()).stream().filter(t -> t.name().equals("Northern Watch")).findFirst().orElseThrow();
            forceStuck(ida, watch.posts().get(0).id());
            LOG.info(P + "Ida stuck {}", io.github.linusx1402.garrison.ai.DutyState.of(ida).isStuck());
        }));
        add("settle stuck", 20, () -> onServer(mc, server -> LOG.info(P + "Ida still stuck {}", io.github.linusx1402.garrison.ai.DutyState.of(guardNamed(viewer(server, mc), board, "Ida")).isStuck())));

        // ---- no rank ----
        own3bState(mc, "reputation 200, 20 emeralds", 200, 20);
        page(mc, "ownall_hub_norank", "home", null, () -> mouseAway(mc), 10);
        allOrders(mc, "guard_orders_village_norank", "Hanne");
        allOrders(mc, "guard_orders_stray", "Wanderer");
        own3bState(mc, "reputation 100", 100, 20);
        allGuards(mc, "guards_village_recruit_norep", "Hanne");
        own3bState(mc, "reputation 200", 200, 20);
        allGuards(mc, "guards_list_norank", null);
        allGuards(mc, "guards_village_detail_norank", "Hanne");
        allGuards(mc, "guards_stuck_detail", "Ida");
        allGuards(mc, "guards_stray_recruit_norank", "Wanderer");
        allGuards(mc, "guards_personal_norank", "Karl");
        allGuards(mc, "guards_unloaded_detail", "Ostmark");
        page(mc, "ownall_territories_list_norank", "territories", null, () -> mouseAway(mc), 10);
        territoryScene(mc, "territories_detail_norank", "Northern Watch", null, true);
        page(mc, "ownall_settlement_garrison_norank", "settlement", null, () -> mouseAway(mc), 10);
        // The follow toggle through the real card: Follow me, then Unfollow (Greta already follows).
        allOrders(mc, "guard_orders_follow_card", "Karl");
        allOrders(mc, "guard_orders_unfollow_card", "Karl", LANG + "guard.card.follow");
        allOrders(mc, "guard_orders_unfollow_card_greta", "Greta");
        allOrders(mc, "guard_orders_follow_restored", "Karl", LANG + "guard.card.unfollow");
        // The Personal Guards screen without the rank: rows in their states, Rename and Dismiss greyed out.
        personalScene(mc, "personal_list_norank", null);
        personalScene(mc, "personal_sel_idle_norank", "Karl");
        personalScene(mc, "personal_sel_unloaded", GISELA);
        personalScene(mc, "personal_sel_settlement_guard", "Bruno");
    }

    private static void ownAllB1(Minecraft mc) {
        add("grant the rank", 10, () -> onServer(mc, server -> io.github.linusx1402.garrison.reputation.ReputationService.grantCommander(viewer(server, mc))));
        own3bState(mc, "reputation 200, 20 emeralds", 200, 20);
        page(mc, "ownall_hub_commander", "home", null, () -> mouseAway(mc), 10);
        page(mc, "ownall_standing_commander", "standing", null, () -> mouseAway(mc), 10);
        // Territories as reworked by dev #17: named areas, folding groups, places with Rename and Remove.
        add("create Empty Camp", 0, () -> ClientPacketDistributor.sendToServer(new BoardActionPayload(board, new BoardAction.CreateTerritory("Empty Camp"))));
        add("settle Empty Camp", 30, () -> {});
        page(mc, "ownall_territories_list", "territories", null, () -> mouseAway(mc), 10);
        territoryScene(mc, "territories_detail_map", "Northern Watch", null, true);
        territoryScene(mc, "territories_detail_bottom", "Northern Watch", null, false);
        territoryScene(mc, "territories_delete_confirm", "Mill Quarter", null, false, LANG + "board.delete");
        territoryScene(mc, "territories_empty_camp", "Empty Camp", null, false);
        // Trust, with a trusted player.
        add("trust", 10, () -> ClientPacketDistributor.sendToServer(new BoardActionPayload(board, new BoardAction.AddTrust("Alexandra"))));
        add("settle trust", 20, () -> {});
        page(mc, "ownall_trust_filled", "trust", null, () -> mouseAway(mc), 10);
        // Guards: every card and reason.
        allGuards(mc, "guards_list", null);
        allGuards(mc, "guards_village_commander", "Hanne");
        allGuards(mc, "guards_village_longname", "Gr\u00fc\u00dfgott");
        allOrders(mc, "guard_orders_village_recruit", "Hanne");
        allOrders(mc, "guard_orders_village_assign", "Hanne", LANG + "guard.card.assign");
        own3bState(mc, "3 emeralds", 200, 3);
        allGuards(mc, "guards_village_recruit_noemeralds", "Hanne");
        allOrders(mc, "guard_orders_village_recruit_disabled", "Hanne");
        own3bState(mc, "20 emeralds", 200, 20);
        own3bCaps(mc, "personal cap = count", CAP_DEFAULT, CAP_COUNT);
        allGuards(mc, "guards_village_recruit_noslot", "Hanne");
        own3bCaps(mc, "caps default", CAP_DEFAULT, CAP_DEFAULT);
        allGuards(mc, "guards_stray_recruit", "Wanderer");
        own3bCaps(mc, "settlement cap 2", 2, CAP_DEFAULT);
        allGuards(mc, "guards_overcap", null);
        page(mc, "ownall_settlement_garrison_overcap", "settlement", null, () -> { scrollBy(mc, 80, -1); mouseAway(mc); }, 10);
        own3bCaps(mc, "settlement cap = members", CAP_COUNT, CAP_DEFAULT);
        allGuards(mc, "guards_personal_movein_full", "Karl");
        page(mc, "ownall_settlement_garrison_full", "settlement", null, () -> { scrollBy(mc, 80, -1); mouseAway(mc); }, 10);
        own3bCaps(mc, "caps default", CAP_DEFAULT, CAP_DEFAULT);
        allGuards(mc, "guards_personal_movein", "Karl");
        allGuards(mc, "guards_owned_moveout", "Bruno");
        own3bCaps(mc, "personal cap = count", CAP_DEFAULT, CAP_COUNT);
        allGuards(mc, "guards_owned_moveout_noslot", "Bruno");
        own3bCaps(mc, "caps default", CAP_DEFAULT, CAP_DEFAULT);
        allGuards(mc, "guards_trusted_personal", "Mira");
        allGuards(mc, "guards_stray", "Wanderer");
        allGuards(mc, "guards_stuck_detail_commander", "Ida");
        allGuards(mc, "guards_unloaded_detail_commander", "Ostmark");
        allGuards(mc, "guards_release_page", "Bruno", LANG + "guard.card.release");
        allGuards(mc, "guards_rename_page", "Hanne", LANG + "guard.card.rename");
        // A personal guard gets no Assign card (it has no settlement to serve): the detail must show the other cards only.
        allGuards(mc, "guards_personal_no_assign", "Karl");
        allOrders(mc, "guard_orders_personal_no_assign", "Karl");
        allOrders(mc, "guard_orders_owned", "Bruno");
        allOrders(mc, "guard_orders_release_page", "Bruno", LANG + "guard.card.release");
        // Settlement page: the Garrison card, rename, dissolve (Phase 3 text), a long name for real.
        String settlementField = Component.translatable(LANG + "board.settlement.rename_field").getString();
        page(mc, "ownall_settlement_garrison", "settlement", null, () -> mouseAway(mc), 10);
        page(mc, "ownall_settlement_garrison_end", "settlement", null, () -> { scrollBy(mc, 80, -1); mouseAway(mc); }, 10);
        page(mc, "ownall_settlement_rename", "settlement", null, () -> typeFocused(mc, settlementField, "Ostwacht"), 10);
        page(mc, "ownall_dissolve_confirm", "settlement", null, () -> scroll(mc, 30), 10, LANG + "board.settlement.dissolve");
        openBoard(mc);
        add("go settlement", 10, () -> click(mc, LANG + "board.menu.settlement"));
        add("type long name", 10, () -> typeFocused(mc, settlementField, LONG_SETTLEMENT));
        add("press rename", 20, () -> click(mc, LANG + "board.rename"));
        add("settle rename", 30, () -> {});
        add("close", 10, () -> mc.gui.setScreen(null));
        page(mc, "ownall_hub_long_name", "home", null, () -> mouseAway(mc), 10);
        page(mc, "ownall_settlement_page_long_name", "settlement", null, () -> mouseAway(mc), 10);

    }

    private static void ownAllB2(Minecraft mc) {
        String lang = io.github.linusx1402.garrison.client.screen.help.HelpKeys.LANG_PREFIX;
        List<String> order = io.github.linusx1402.garrison.client.screen.help.HelpKeys.ORDER;
        String[] heads = new String[order.size()];
        for (int i = 0; i < heads.length; i++) heads[heads.length - 1 - i] = lang + "h." + order.get(i); // bottom-up
        page(mc, "ownall_board_help_folded", "help", null, () -> mouseAway(mc), 10);
        page(mc, "ownall_board_help_open_top", "help", null, () -> mouseAway(mc), 10, heads);
        page(mc, "ownall_board_help_open_bottom", "help", null, () -> { scroll(mc, 600); mouseAway(mc); }, 10, heads);
        helpScreen(mc, "ownall_help_screen_folded", null, new String[0]);
        helpScreen(mc, "ownall_help_screen_open_top", null, heads);
        helpScreen(mc, "ownall_help_screen_open_bottom", () -> scroll(mc, 600), heads);
        for (String key : order) {
            String head = lang + "h." + key;
            helpScreen(mc, "ownall_help_" + key, () -> scrollHeadingToTop(mc, head), new String[] {head});
            helpScreen(mc, "ownall_help_" + key + "_end", () -> scrollBy(mc, 80, -1), new String[] {head});
        }
        page(mc, "ownall_board_help_personal", "help", null, () -> scrollHeadingToTop(mc, lang + "h.personal"), 10, lang + "h.personal");
        page(mc, "ownall_board_help_guards", "help", null, () -> scrollHeadingToTop(mc, lang + "h.guards"), 10, lang + "h.guards");

    }

    private static void ownAllB3(Minecraft mc, boolean sections) {
        configScreen(mc, "ownall_config_world_top", new String[0]);
        configScreen(mc, "ownall_config_world_gameplay", new String[] {GAMEPLAY});
        if (sections) for (String section : CONFIG_SECTIONS) configSection(mc, "ownall_config_" + section, section);
        configScreen(mc, "ownall_config_base_entry", new String[] {GAMEPLAY}, () -> scrollBy(mc, 80, -1));
        add("open config screen", 10, () -> {
            var container = net.neoforged.fml.ModList.get().getModContainerById(GarrisonMod.MOD_ID).orElseThrow();
            mc.gui.setScreen(garrisonConfigScreen(container));
        });
        until("config screen", () -> mc.gui.screen() != null && mc.gui.screen().getClass().getName().contains("Config"), () -> {});
        add("config open gameplay", 10, () -> clickDeepIfListed(mc, GAMEPLAY));
        add("config to the bottom", 10, () -> scrollBy(mc, 80, -1));
        add("press the base mod button", 10, () -> clickDeep(mc, CFG + "base.button"));
        add("base screen settle", 30, () -> {
            Screen s = mc.gui.screen();
            StringBuilder sb = new StringBuilder();
            collect(s, sb);
            LOG.info(P + "base mod screen {} widgets {}", s.getClass().getName(), sb);
        });
        shoot(mc, "ownall_config_base_mod_screen", () -> mouseAway(mc), 10);
        add("close base screen", 10, () -> mc.gui.setScreen(null));

    }

    /** The board prompt: a board 1.5 x the settlement radius south of the first centre (outside every settlement, unless a village is there). */
    private static void ownAllG(Minecraft mc) {
        BlockPos[] first = new BlockPos[1];
        add("remember first centre", 0, () -> first[0] = board);
        java.util.function.IntSupplier ringX = () -> first[0].getX();
        java.util.function.IntSupplier ringZ = () -> first[0].getZ() + io.github.linusx1402.garrison.GarrisonConfig.SETTLEMENT_RADIUS.get() * 3 / 2;
        goTo(mc, "ring", ringX, ringZ);
        goTo(mc, "ring again", ringX, ringZ); // the first platform can fail while the chunks load
        add("board in the ring", 20, () -> {
            board = new BlockPos(ringX.getAsInt() + 2, base.getY(), ringZ.getAsInt());
            command(mc, "setblock " + xyz(board) + " guardvillagersgarrison:garrison_board");
        });
        add("use ring board", 0, () -> {
            Vec3 at = Vec3.atCenterOf(board);
            mc.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, at);
            LOG.info(P + "useItemOn -> {}", mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(at, Direction.UP, board, false)));
        });
        untilScreenRetrying(mc, "prompt screen", "BoardPromptScreen");
        shoot(mc, "ownall_prompt", () -> mouseAway(mc), 10);
        add("close prompt", 10, () -> mc.gui.setScreen(null));
        add("back", 0, () -> {
            board = first[0];
            command(mc, "tp @s " + first[0].getX() + " " + base.getY() + " " + (first[0].getZ() - 2));
        });
        add("settle back", 100, () -> {});
    }

    private static void ownAllB4(Minecraft mc) {
        BlockPos[] first = new BlockPos[1];
        add("remember first centre", 0, () -> first[0] = board);
        int[] far = new int[2];
        add("far centre", 0, () -> {
            far[0] = first[0].getX() + 500;
            far[1] = first[0].getZ() + 500;
        });
        goTo(mc, "far village", () -> far[0], () -> far[1]);
        goTo(mc, "far village again", () -> far[0], () -> far[1]);
        add("register village", 0, () -> onServer(mc, server ->
                GarrisonData.get(server).registerSettlement(io.github.linusx1402.garrison.model.SettlementKind.VILLAGE, mc.level.dimension(),
                        new BlockPos(far[0], base.getY(), far[1]))));
        add("far board", 20, () -> {
            board = new BlockPos(far[0] + 2, base.getY(), far[1]);
            command(mc, "setblock " + xyz(board) + " guardvillagersgarrison:garrison_board");
        });
        add("create far territory", 20, () -> ClientPacketDistributor.sendToServer(new BoardActionPayload(board, new BoardAction.CreateTerritory("Far Watch"))));
        add("settle far territory", 30, () -> {});
        add("fill far territory", 0, () -> onServer(mc, server -> {
            GarrisonData data = GarrisonData.get(server);
            var settlement = data.settlementAt(mc.level.dimension(), board).orElseThrow();
            int y = base.getY();
            for (var t : data.territoriesOf(settlement.id())) {
                if (!t.name().equals("Far Watch")) continue;
                data.putTerritory(t.withAreas(List.of(new AreaEntry(UUID.randomUUID(),
                                RectArea.of(far[0] + 50, y - 2, far[1] + 50, far[0] + 110, y + 8, far[1] + 110), "Far Pasture")))
                        .withPosts(List.of(new Post(UUID.randomUUID(), new BlockPos(far[0] + 150, y, far[1]), "Far Tower"))));
            }
        }));
        add("settle far fill", 20, () -> {});
        page(mc, "ownall_territories_far_warning", "territories", () -> clickRow(mc, "Far Watch"), () -> scrollToWarning(mc), 10);
        // Back to the first board.
        add("back", 0, () -> {
            board = first[0];
            command(mc, "tp @s " + first[0].getX() + " " + base.getY() + " " + (first[0].getZ() - 2));
        });
        add("settle back", 100, () -> {});
    }

    /** The orders scroll in the world: the personal camp (selected, ring, a post, a second dimension) and the Personal Guards screen around it. */
    private static void ownAllC(Minecraft mc) {
        add("hide chat", 0, () -> mc.options.chatVisibility().set(net.minecraft.world.entity.player.ChatVisiblity.HIDDEN));
        add("to the base", 40, () -> command(mc, "tp @s " + base.getX() + " " + base.getY() + " " + (base.getZ() - 2)));
        add("settle base", 30, () -> {});
        for (int s = 0; s < 5; s++) { // a flat plateau north of the board (z - 90 .. z - 1), clear of the board and the guards
            int slice = s;
            add("terrain " + s, 25, () -> terrain(mc, slice));
        }
        add("to the camp spot", 25, () -> command(mc, String.format(java.util.Locale.ROOT, "tp @s %.2f %d %.2f", sc().getX() + 0.5, sc().getY(), sc().getZ() + 0.5)));
        add("settle camp spot", 40, () -> {});
        personalScene(mc, "personal_nocamp_map", "Karl");
        personalScene(mc, "personal_camp_set_up", null, new String[] {PK + "camp_set_up"}, 40, null);
        add("settle camp", 20, () -> {});
        add("no screen", 5, () -> mc.gui.setScreen(null)); // a late personal view may have reopened the screen
        add("the scroll", 15, () -> command(mc, "item replace entity @s weapon.mainhand with guardvillagersgarrison:orders_scroll"));
        // 1. A scroll that draws nothing yet: the hint names the gesture.
        cam(mc, 0, 1, 0, 26, 38);
        shot(mc, "ownall_orders_camp_unselected", OWN1);
        // 2. Sneak + right-click at the air selects the camp.
        add("look up", 5, () -> mc.player.setXRot(-90f));
        add("sneak on", 6, () -> mc.options.keyShift.setDown(true));
        add("use at the air", 10, () -> KeyMapping.click(mc.options.keyUse.getKey()));
        add("settle select", 30, () -> {});
        add("sneak off", 6, () -> mc.options.keyShift.setDown(false));
        logState(mc, "camp-selected");
        cam(mc, 0, 1, 0, 26, 38);
        shot(mc, "ownall_orders_camp_selected", OWN1);
        cam(mc, 0, 1, 0, 52, 55);
        shot(mc, "ownall_orders_camp_ring", OWN1);
        cam(mc, 0, 1, 0, 14, 30);
        shot(mc, "ownall_orders_camp_pillar", OWN1);
        // 3. Posts: a candidate, two saved (the limit), a third refused.
        mode(mc, OrdersMode.POST);
        cam(mc, 0, 1, 0, 26, 38);
        aimAt(mc, () -> gnd(-6, 5), 0.8, 10);
        shot(mc, "ownall_orders_camp_post_candidate", OWN1);
        clickAt(mc, () -> gnd(-6, 5), 0.8, false, 10);
        nameScreen(mc, "ownall_orders_camp_post_prompt", "Camp Gate", true);
        add("settle post 1", 25, () -> {});
        clickAt(mc, () -> gnd(7, -4), 0.8, false, 10);
        nameScreen(mc, null, null, true);
        add("settle post 2", 25, () -> {});
        cam(mc, 0, 1, 0, 26, 38);
        shot(mc, "ownall_orders_camp_posts_saved", OWN1);
        clickAt(mc, () -> gnd(0, 9), 0.8, false, 12);
        shot(mc, "ownall_orders_camp_post_limit", OWN1);
        mode(mc, OrdersMode.REMOVE);
        aimAt(mc, () -> gnd(-6, 5), 0.8, 10);
        shot(mc, "ownall_orders_camp_remove_hover", OWN1);
        mode(mc, OrdersMode.RECTANGLE);
        cam(mc, 0, 1, 0, 26, 38);
        shot(mc, "ownall_orders_camp_rect_mode", OWN1);
        // 4. The camp in another dimension: "My camp (Overworld)", and the Personal Guards screen there.
        add("to the nether", 160, () -> command(mc, "execute in minecraft:the_nether run tp @s 0 140 0"));
        add("settle nether", 60, () -> {});
        shot(mc, "ownall_orders_camp_other_dimension", OWN1);
        personalScene(mc, "personal_camp_other_dimension", null);
        personalScene(mc, "personal_nether_following_unloaded", NETHERMANN);
        add("back to the overworld", 160, () -> command(mc, String.format(java.util.Locale.ROOT, "execute in minecraft:overworld run tp @s %.2f %d %.2f", sc().getX() + 0.5, sc().getY(), sc().getZ() + 0.5)));
        add("settle overworld", 80, () -> {});
        // Deselect again (the same gesture): the scroll hint comes back.
        cam(mc, 0, 1, 0, 26, 38);
        add("look up", 5, () -> mc.player.setXRot(-90f));
        add("sneak on", 6, () -> mc.options.keyShift.setDown(true));
        add("deselect at the air", 10, () -> KeyMapping.click(mc.options.keyUse.getKey()));
        add("settle deselect", 30, () -> {});
        add("sneak off", 6, () -> mc.options.keyShift.setDown(false));
        cam(mc, 0, 1, 0, 26, 38);
        shot(mc, "ownall_orders_camp_deselected", OWN1);
        add("select again", 0, () -> onServer(mc, server -> {
            var r = io.github.linusx1402.garrison.command.CampService.select(viewer(server, mc), true);
            LOG.info(P + "select again -> {}", r);
        }));
        add("settle select again", 20, () -> {});
        add("show chat", 0, () -> mc.options.chatVisibility().set(net.minecraft.world.entity.player.ChatVisiblity.FULL));
        add("to the camp spot", 25, () -> command(mc, String.format(java.util.Locale.ROOT, "tp @s %.2f %d %.2f", sc().getX() + 0.5, sc().getY(), sc().getZ() + 0.5)));
        add("settle camp spot", 60, () -> {});
    }

    /** The base mod's own settings screens, reached through the entry at the bottom of our gameplay page: one shot per page it lists. */
    private static void ownAllF(Minecraft mc) {
        String[] pages = {"Local settings", "Client Settings", "Startup settings"};
        String[] slugs = {"local", "client", "startup"};
        for (int i = 0; i < pages.length; i++) {
            String page = pages[i];
            String slug = slugs[i];
            add("open config screen", 10, () -> {
                var container = net.neoforged.fml.ModList.get().getModContainerById(GarrisonMod.MOD_ID).orElseThrow();
                mc.gui.setScreen(garrisonConfigScreen(container));
            });
            until("config screen", () -> mc.gui.screen() != null && mc.gui.screen().getClass().getName().contains("Config"), () -> {});
            add("config open gameplay", 10, () -> clickDeepIfListed(mc, GAMEPLAY));
            add("config to the bottom", 10, () -> scrollBy(mc, 80, -1));
            add("press the base mod button", 10, () -> clickDeep(mc, CFG + "base.button"));
            add("base screen settle", 20, () -> {});
            add("open " + slug, 10, () -> clickDeep(mc, page));
            add("page settle", 20, () -> {
                Screen s = mc.gui.screen();
                StringBuilder sb = new StringBuilder();
                collect(s, sb);
                LOG.info(P + "base mod page {} {} widgets {}", slug, s.getClass().getName(), sb);
            });
            shoot(mc, "ownall_config_base_" + slug, () -> mouseAway(mc), 10);
            shoot(mc, "ownall_config_base_" + slug + "_end", () -> {
                mouseAway(mc);
                scrollBy(mc, 60, -1);
                mouseAway(mc);
            }, 10);
            add("close base page", 10, () -> mc.gui.setScreen(null));
        }
    }

    /** Reshoots of single scenes after a fix (run on a world where the other parts already ran). */
    private static void ownAllE(Minecraft mc) {
        add("to the board", 40, () -> command(mc, "tp @s " + (board.getX() - 2) + " " + base.getY() + " " + (board.getZ() - 2)));
        add("settle at the board", 60, () -> {});
        territoryScene(mc, "territories_place_expanded", "Northern Watch", "Gate Yard", false);
        territoryScene(mc, "territories_place_remove_confirm", "Northern Watch", "Gate Yard", false, LANG + "board.remove");
    }

    /** The Personal Guards screen with a camp: every row state, the control grid, the pages, Help, Follow all, Break camp. */
    private static void ownAllD(Minecraft mc) {
        add("states", 0, () -> onServer(mc, server -> {
            var sp = viewer(server, mc);
            Guard fritz = guardNamed(sp, board, "Fritz");
            forceStuck(fritz, UUID.randomUUID());
            Guard linde = guardNamed(sp, board, "Linde");
            var res = io.github.linusx1402.garrison.command.CampService.assign(sp, linde, java.util.Optional.empty());
            LOG.info(P + "camp assign Linde -> {}", res);
        }));
        add("settle states", 40, () -> {});
        personalScene(mc, "personal_list", null);
        personalScene(mc, "personal_list_end", null, new String[0], 0, () -> scrollBy(mc, 60, -1));
        personalScene(mc, "personal_sel_idle", "Karl");
        personalScene(mc, "personal_sel_following", "Greta");
        personalScene(mc, "personal_sel_waiting", "Otto");
        personalScene(mc, "personal_sel_stuck", "Fritz");
        personalScene(mc, "personal_sel_camp", "Linde");
        personalScene(mc, "personal_sel_not_loaded", GISELA);
        personalScene(mc, "personal_sel_following_unloaded", NETHERMANN);
        personalScene(mc, "personal_sel_settlement_guard", "Bruno");
        personalScene(mc, "personal_sel_settlement_unloaded", "Ostmark");
        personalScene(mc, "personal_rename_page", "Karl", PK + "cmd.rename");
        personalScene(mc, "personal_dismiss_page", "Karl", PK + "cmd.dismiss");
        personalScene(mc, "personal_camp_pick_page", "Karl", PK + "cmd.camp");
        personalScene(mc, "personal_map_with_camp", null);
        // Help: the button opens the guide on the Personal section.
        add("press G help", 10, () -> KeyMapping.click(io.github.linusx1402.garrison.client.screen.PersonalClient.OPEN_KEY.getKey()));
        until("personal screen help", () -> screenIs(mc, "PersonalGuardsScreen"), () -> {});
        add("personal settle help", 10, () -> {});
        add("click help", 10, () -> click(mc, PK + "help"));
        until("help screen", () -> screenIs(mc, "HelpScreen"), () -> {});
        shoot(mc, "ownall_personal_help_result", () -> mouseAway(mc), 10);
        add("back from help", 10, () -> mc.gui.screen().onClose());
        until("personal screen again", () -> screenIs(mc, "PersonalGuardsScreen"), () -> {});
        shoot(mc, "ownall_personal_after_help", () -> mouseAway(mc), 10);
        add("close personal", 10, () -> mc.gui.setScreen(null));
        personalScene(mc, "personal_follow_all", null, new String[] {PK + "follow_all"}, 15, null);
        personalScene(mc, "personal_break_confirm", null, new String[] {PK + "camp_break"}, 5, null);
        personalScene(mc, "personal_after_break", null, new String[] {PK + "camp_break", PK + "yes"}, 40, null);
        personalScene(mc, "personal_nocamp_after_break_sel", "Linde");
        // The Controls screen with the G binding in its category (scrolled to the end of the list).
        add("open controls", 10, () -> mc.gui.setScreen(new net.minecraft.client.gui.screens.options.controls.KeyBindsScreen(null, mc.options)));
        until("controls screen", () -> screenIs(mc, "KeyBindsScreen"), () -> {});
        add("controls settle", 10, () -> {});
        shoot(mc, "ownall_controls_garrison_category", () -> {
            scrollBy(mc, 400, -1);
            mouseAway(mc);
        }, 10);
        add("close controls", 10, () -> mc.gui.setScreen(null));
    }

    /** The config screen the Mods list opens: the screen of the mod's registered factory (with the base mod entry), else the plain one. */
    private static Screen garrisonConfigScreen(net.neoforged.fml.ModContainer container) {
        var factory = container.getCustomExtension(net.neoforged.neoforge.client.gui.IConfigScreenFactory.class);
        return factory.isPresent() ? factory.get().createScreen(container, null) : new net.neoforged.neoforge.client.gui.ConfigurationScreen(container, null);
    }

    private static void helpScreen(Minecraft mc, String shot, Runnable prep, String[] headings) {
        add("open help screen", 10, () -> mc.gui.setScreen(new io.github.linusx1402.garrison.client.screen.HelpScreen(null)));
        until("help screen", () -> screenIs(mc, "HelpScreen"), () -> {});
        for (String h : headings) add("open " + h, 5, () -> click(mc, h));
        shoot(mc, shot, prep, 10);
        add("close help screen", 10, () -> mc.gui.setScreen(null));
    }

    static void configScreen(Minecraft mc, String shot, String[] path) {
        configScreen(mc, shot, path, null);
    }

    /** {@code prep} runs at each size before the grab; the mouse is moved off every widget first (no tooltip in the shot). */
    static void configScreen(Minecraft mc, String shot, String[] path, Runnable prep) {
        add("open config screen", 10, () -> {
            var container = net.neoforged.fml.ModList.get().getModContainerById(GarrisonMod.MOD_ID).orElseThrow();
            mc.gui.setScreen(garrisonConfigScreen(container));
        });
        until("config screen", () -> mc.gui.screen() != null && mc.gui.screen().getClass().getName().contains("Config"), () -> {});
        add("config settle", 10, () -> {});
        for (int i = 0; i < path.length; i++) {
            String key = path[i];
            if (key.contains(".section.")) {
                add("config open " + key, 10, () -> clickDeepIfListed(mc, key));
            } else {
                // The sub-section row can be below the list: scroll it into view (one notch per step, positions update per frame), then press Edit.
                for (int n = 0; n < 12; n++) add("config scroll to " + key, 3, () -> scrollConfigSection(mc, key, false));
                add("config open " + key, 10, () -> scrollConfigSection(mc, key, true));
            }
        }
        shoot(mc, shot, () -> {
            mouseAway(mc);
            if (prep != null) prep.run();
            mouseAway(mc);
        }, 10);
        add("close config screen", 10, () -> mc.gui.setScreen(null));
    }

    // ---- building blocks -------------------------------------------------------------------------------------

    static void cmd(Minecraft mc, String command, int delay) {
        add("cmd " + command, delay, () -> command(mc, command));
    }

    static void command(Minecraft mc, String command) {
        LOG.info(P + "/{}", command);
        mc.player.connection.sendCommand(command);
    }

    private static String xyz(BlockPos p) {
        return p.getX() + " " + p.getY() + " " + p.getZ();
    }

    private static int useWait;

    /** Waits for the screen; when it has not opened after 3 s the board is used again (a use right after a teleport or setblock can be lost). */
    static void untilScreenRetrying(Minecraft mc, String name, String simpleName) {
        add("reset retry " + name, 0, () -> useWait = 0);
        until(name, () -> {
            if (screenIs(mc, simpleName)) return true;
            if (++useWait % 60 == 0) {
                Vec3 at = Vec3.atCenterOf(board);
                onServer(mc, server -> {
                    var p = server.getPlayerList().getPlayers().getFirst();
                    LOG.info(P + "diag: player {} alive={} mode={} dist={} board block={} loaded={}", p.blockPosition(), p.isAlive(), p.gameMode(),
                            Math.sqrt(p.distanceToSqr(Vec3.atCenterOf(board))), p.level().getBlockState(board).getBlock(), p.level().isLoaded(board));
                });
                LOG.info(P + "{} not open yet, using the board again -> {}", simpleName,
                        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(at, Direction.UP, board, false)));
            }
            return false;
        }, () -> {});
    }

    static void openBoard(Minecraft mc) {
        add("use board", 0, () -> {
            Vec3 at = Vec3.atCenterOf(board);
            mc.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, at);
            var result = mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, new BlockHitResult(at, Direction.UP, board, false));
            LOG.info(P + "useItemOn -> {}", result);
        });
        untilScreenRetrying(mc, "board screen", "BoardScreen");
    }

    static boolean screenIs(Minecraft mc, String simpleName) {
        Screen s = mc.gui.screen();
        return s != null && s.getClass().getSimpleName().equals(simpleName);
    }

    /** Sets each size, waits for the layout, grabs {@code <name>-<w>x<h>-s<scale>.png}. */
    static void shoot(Minecraft mc, String name) {
        shoot(mc, name, null);
    }

    /** As {@link #shoot(Minecraft, String)}; {@code prep} runs after the layout of each size, before the grab. */
    static void shoot(Minecraft mc, String name, Runnable prep) {
        shoot(mc, name, prep, 10);
    }

    static void shoot(Minecraft mc, String name, Runnable prep, int prepWait) {
        shoot(mc, name, prep, prepWait, defaultSizes);
    }

    /** As above, for the given sizes ({window width, window height, GUI scale}). */
    static void shoot(Minecraft mc, String name, Runnable prep, int prepWait, int[][] sizes) {
        shoot(mc, name, prep, prepWait, sizes, null);
    }

    /** As above; {@code after} runs one frame-wait after {@code prep} (for what needs the layout that prep caused to be drawn). */
    static void shoot(Minecraft mc, String name, Runnable prep, int prepWait, int[][] sizes, Runnable after) {
        shoot(mc, name, prep, prepWait, sizes, after, null);
    }

    /** As above; {@code after2} runs another wait later (a hover that needs the zoom of {@code after} drawn first). */
    static void shoot(Minecraft mc, String name, Runnable prep, int prepWait, int[][] sizes, Runnable after, Runnable after2) {
        for (int[] size : sizes) {
            int w = size[0], h = size[1], scale = size[2];
            add("size " + w + "x" + h, 0, () -> {
                sizeWait = 0;
                mc.getWindow().setWindowed(w, h);
            });
            // A window may refuse a size (a minimum): give up after 5 s and shoot what it is (the file name has the real size).
            until("size applied " + w, () -> (mc.getWindow().getWidth() == w && mc.getWindow().getHeight() == h) || ++sizeWait > 100, () -> {});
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
            if (after2 != null) add("after2 " + name, prepWait, after2);
            add("grab " + name, 10, () -> {
                String file = name + "-" + mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight() + "-s" + mc.getWindow().getGuiScale() + ".png";
                if (ownNames) {
                    // own1_<scene>_<w>x<h>_s<scale>, or s<auto><resolved scale> when the GUI scale option is Auto
                    String tag = (mc.options.guiScale().get() == 0 ? "auto" : "") + (int) mc.getWindow().getGuiScale();
                    file = name + "_" + mc.getWindow().getWidth() + "x" + mc.getWindow().getHeight() + "_s" + tag + ".png";
                }
                LOG.info(P + "grab {} (gui {}x{}) screen={}", file, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight(),
                        mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getSimpleName());
                Screenshot.grab(mc.gameDirectory, file, mc.gameRenderer.mainRenderTarget(), 1, msg -> LOG.info(P + "saved: {}", msg.getString()));
            });
            add("grabbed " + name, 10, () -> {});
        }
    }

    static List<AbstractWidget> widgets(Screen screen) {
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
    static void click(Minecraft mc, String key) {
        Screen screen = mc.gui.screen();
        String wanted = Component.translatable(key).getString();
        AbstractWidget target = find(screen, wanted);
        if (target == null) throw new IllegalStateException("no widget '" + wanted + "' on " + screen.getClass().getSimpleName());
        for (int i = 0; i < 12 && !target.isVisible(); i++) {
            screen.mouseScrolled(screen.width / 2.0, screen.height / 2.0, 0, -1);
            screen = mc.gui.screen();
            target = find(screen, wanted);
        }
        for (int i = 0; i < 80 && !target.isVisible(); i++) { // a heading above the view (opening headings bottom-up scrolled down)
            screen.mouseScrolled(screen.width / 2.0, screen.height / 2.0, 0, 1);
            screen = mc.gui.screen();
            target = find(screen, wanted);
        }
        if (!target.isVisible()) throw new IllegalStateException("widget '" + wanted + "' stays hidden");
        press(screen, target.getX() + target.getWidth() / 2.0, target.getY() + target.getHeight() / 2.0);
        LOG.info(P + "clicked '{}'", wanted);
    }

    /** As {@link #click}, but does nothing when the widget is absent (a state that survives the next size). */
    static void clickIfPresent(Minecraft mc, String key) {
        if (find(mc.gui.screen(), Component.translatable(key).getString()) != null) click(mc, key);
    }

    /** Clicks the first row button of the page's list, if the page has one. */
    static void clickList(Minecraft mc) {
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

    static boolean hasRow(Minecraft mc) {
        Screen screen = mc.gui.screen();
        if (screen == null) return false;
        for (AbstractWidget w : widgets(screen)) if (w.getClass().getSimpleName().equals("RowButton") && w.isVisible()) return true;
        return false;
    }

    static boolean present(Minecraft mc, String key) {
        Screen screen = mc.gui.screen();
        return screen != null && find(screen, Component.translatable(key).getString()) != null;
    }

    static void press(Screen screen, double x, double y) {
        MouseButtonEvent ev = new MouseButtonEvent(x, y, new MouseButtonInfo(1, 0));
        screen.mouseClicked(ev, false);
        screen.mouseReleased(ev);
    }
}
