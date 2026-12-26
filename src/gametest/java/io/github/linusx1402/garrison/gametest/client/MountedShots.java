package io.github.linusx1402.garrison.gametest.client;

import static io.github.linusx1402.garrison.gametest.client.UiShotDriver.*;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.client.RideBlockersState;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.gametest.TestRoutes;
import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.RectArea;
import io.github.linusx1402.garrison.network.BoardAction;
import io.github.linusx1402.garrison.network.BoardActionPayload;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.worldgen.GuardSpawns;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import tallestegg.guardvillagers.common.entities.Guard;

/** Dev only: scenario set {@code mnt1}, the client checks of the mounted guards. Screenshots are named {@code mnt_<item>_*}. */
final class MountedShots {
    private static final Map<String, UUID> ids = new HashMap<>();
    private static final Map<String, String> names = new java.util.concurrent.ConcurrentHashMap<>();
    private static final int[][] P640 = {{640, 480, 2}};
    private static final int[][] WIDE = {{1280, 720, 2}};
    private static final String S = "screen.guardvillagersgarrison.";
    private static final String CFG = "guardvillagersgarrison.configuration.";

    private MountedShots() {}

    static void plan(Minecraft mc) {
        UiShotDriver.world = "Stable Check";
        UiShotDriver.keepGoing = true;
        cmd(mc, "gamerule spawn_mobs false", 5);
        cmd(mc, "gamerule advance_time false", 5);
        cmd(mc, "time set day", 5);
        scene(mc);
        config(mc);
        cards(mc);
        refusal(mc);
        horses(mc);
        rightClickHorse(mc);
        board(mc);
        recruit(mc);
        help(mc);
    }

    // ---- scene ------------------------------------------------------------------------------------------------

    private static BlockPos at(int dx, int dy, int dz) {
        return base.offset(dx, dy, dz);
    }

    private static void scene(Minecraft mc) {
        add("platform", 40, () -> sv(mc, l -> {
            for (int x = -24; x <= 24; x++) {
                for (int z = -24; z <= 30; z++) {
                    l.setBlock(at(x, -2, z), Blocks.DIRT.defaultBlockState(), 2);
                    l.setBlock(at(x, -1, z), Blocks.GRASS_BLOCK.defaultBlockState(), 2);
                    for (int y = 0; y <= 10; y++) l.setBlock(at(x, y, z), Blocks.AIR.defaultBlockState(), 2);
                }
            }
            // Tower with a ladder on its north face: the only way up, no horse can take it.
            for (int x = 9; x <= 12; x++) for (int z = 8; z <= 11; z++) for (int y = 0; y <= 2; y++) l.setBlock(at(x, y, z), Blocks.STONE_BRICKS.defaultBlockState(), 3);
            for (int y = 0; y <= 2; y++) l.setBlock(at(10, y, 7), Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.NORTH), 3);
        }));
        add("clear", 20, () -> {
            command(mc, "setblock " + board.getX() + " " + board.getY() + " " + board.getZ() + " guardvillagersgarrison:garrison_board");
            command(mc, "kill @e[type=!minecraft:player,distance=..80]");
            command(mc, "garrison commander grant @s");
            command(mc, "garrison reputation set @s 100");
        });
        add("territory", 40, () -> ClientPacketDistributor.sendToServer(new BoardActionPayload(board, new BoardAction.CreateTerritory("Northern Watch"))));
        add("fill territory", 20, () -> onServer(mc, server -> {
            GarrisonData data = GarrisonData.get(server);
            var settlement = data.settlementAt(server.overworld().dimension(), board).orElseThrow();
            for (var t : data.territoriesOf(settlement.id())) {
                data.putTerritory(t.withAreas(List.of(new AreaEntry(UUID.randomUUID(), RectArea.of(base.getX() - 20, base.getY() - 2, base.getZ() - 20,
                                base.getX() + 20, base.getY() + 8, base.getZ() + 24))))
                        .withPosts(List.of(new Post(UUID.randomUUID(), at(0, 0, 6))))
                        .withRoutes(TestRoutes.of(List.of(at(5, 0, 5), at(10, 3, 9)))));
                territoryIds.put(t.name(), t.id());
                LOG.info(P + "territory {} {}", t.name(), t.id());
            }
        }));
        add("settle territory", 20, () -> {});
    }

    private static void reset(Minecraft mc) {
        add("reset entities", 25, () -> {
            mc.gui.setScreen(null);
            sv(mc, l -> {
                for (Entity e : l.getEntities((Entity) null, new AABB(base).inflate(100), e -> e instanceof Guard || e instanceof AbstractHorse)) e.discard();
            });
        });
    }

    /** kind: "own" (the player's), "village". */
    private static void rider(Minecraft mc, String key, String kind, Supplier<BlockPos> pos, float yaw, boolean noAi) {
        add("spawn rider " + key, 25, () -> sv(mc, l -> {
            BlockPos p = pos.get();
            Guard g = GuardSpawns.spawnMountedGuard(l, Vec3.atBottomCenterOf(p), yaw, GuardSpawns.MountType.HORSE, l.getRandom()).orElseThrow();
            setup(mc, l, g, key, kind, noAi);
            if (noAi && g.getVehicle() instanceof Horse h) h.setNoAi(true);
        }));
    }

    private static void foot(Minecraft mc, String key, String kind, Supplier<BlockPos> pos, boolean noAi) {
        add("spawn guard " + key, 25, () -> sv(mc, l -> {
            Guard g = (Guard) net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE
                    .getValue(net.minecraft.resources.Identifier.parse("guardvillagers:guard")).create(l, EntitySpawnReason.COMMAND);
            Vec3 v = Vec3.atBottomCenterOf(pos.get());
            g.snapTo(v.x, v.y, v.z, 180, 0);
            g.finalizeSpawn(l, l.getCurrentDifficultyAt(pos.get()), EntitySpawnReason.COMMAND, null);
            l.addFreshEntity(g);
            setup(mc, l, g, key, kind, noAi);
        }));
    }

    private static void setup(Minecraft mc, ServerLevel l, Guard g, String key, String kind, boolean noAi) {
        var duty = g.getData(ModAttachments.GUARD_DUTY);
        duty = kind.equals("own") ? duty.withCommander(Optional.of(mc.player.getUUID())).withMembership(Membership.NONE)
                : duty.withCommander(Optional.empty()).withMembership(Membership.PENDING_VILLAGE);
        g.setData(ModAttachments.GUARD_DUTY, duty);
        g.setPersistenceRequired();
        g.setNoAi(noAi);
        ids.put(key, g.getUUID());
        names.put(key, g.getName().getString());
        Rosters.update(g);
        LOG.info(P + "guard {} {} at {} vehicle={}", key, g.getName().getString(), g.blockPosition().toShortString(), g.getVehicle());
    }

    private static void horse(Minecraft mc, String key, Supplier<BlockPos> pos, boolean tame, boolean saddle) {
        add("spawn horse " + key, 25, () -> sv(mc, l -> {
            Horse h = EntityTypes.HORSE.create(l, EntitySpawnReason.COMMAND);
            Vec3 v = Vec3.atBottomCenterOf(pos.get());
            h.snapTo(v.x, v.y, v.z, 90, 0);
            h.finalizeSpawn(l, l.getCurrentDifficultyAt(pos.get()), EntitySpawnReason.COMMAND, null);
            h.setTamed(tame);
            h.setAge(0);
            h.setNoAi(true);
            h.setYBodyRot(90);
            h.setYHeadRot(90);
            if (saddle) h.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
            l.addFreshEntity(h);
            ids.put(key, h.getUUID());
        }));
    }

    private static Entity client(Minecraft mc, String key) {
        for (Entity e : mc.level.entitiesForRendering()) if (e.getUUID().equals(ids.get(key))) return e;
        return null;
    }

    private static void stand(Minecraft mc, int dx, int dz) {
        add("stand " + dx + "," + dz, 20, () -> command(mc, String.format(java.util.Locale.ROOT, "tp @s %.2f %d %.2f",
                base.getX() + dx + 0.5, base.getY(), base.getZ() + dz + 0.5)));
    }

    private static void look(Minecraft mc, String key, double up) {
        add("look " + key, 8, () -> aim(mc, client(mc, key).position().add(0, up, 0)));
    }

    private static void lookAt(Minecraft mc, Supplier<Vec3> v) {
        add("look at", 8, () -> aim(mc, v.get()));
    }

    private static void use(Minecraft mc, int after) {
        add("use key", after, () -> {
            LOG.info(P + "hit before use: {}", mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult e ? e.getEntity() : mc.hitResult == null ? null : mc.hitResult.getType());
            KeyMapping.click(mc.options.keyUse.getKey());
        });
    }

    private static String screen(Minecraft mc) {
        return mc.gui.screen() == null ? "none" : mc.gui.screen().getClass().getSimpleName();
    }

    private static String bar(Minecraft mc) {
        try {
            var f = mc.gui.hud.getClass().getDeclaredField("overlayMessageString");
            f.setAccessible(true);
            Component c = (Component) f.get(mc.gui.hud);
            return c == null ? "" : c.getString();
        } catch (ReflectiveOperationException e) {
            return "?" + e;
        }
    }

    private static void check(Minecraft mc, String item, Supplier<Boolean> ok, Supplier<String> facts) {
        add("check " + item, 2, () -> LOG.info(P + "CHECK {} {} {}", item, ok.get() ? "PASS" : "FAIL", facts.get()));
    }

    private static void snap(Minecraft mc, String name) {
        add("log " + name, 0, () -> LOG.info(P + "state {}: screen={} bar='{}' passenger={}", name, screen(mc), bar(mc), mc.player.isPassenger()));
        shoot(mc, name, null, 4, WIDE);
    }

    private static void screenShots(Minecraft mc, String name) {
        shoot(mc, name, () -> mouseAway(mc), 10);
    }

    private static void close(Minecraft mc) {
        add("close", 10, () -> mc.gui.setScreen(null));
    }

    private static void scroll(Minecraft mc, boolean give) {
        cmd(mc, "item replace entity @s weapon.mainhand with " + (give ? "guardvillagersgarrison:orders_scroll" : "minecraft:air"), 20);
    }

    // ---- items 1 and 20: config --------------------------------------------------------------------------------

    private static void openSection(Minecraft mc, String sub) {
        add("open config screen", 10, () -> {
            var container = net.neoforged.fml.ModList.get().getModContainerById("guardvillagersgarrison").orElseThrow();
            var factory = container.getCustomExtension(net.neoforged.neoforge.client.gui.IConfigScreenFactory.class);
            mc.gui.setScreen(factory.isPresent() ? factory.get().createScreen(container, null)
                    : new net.neoforged.neoforge.client.gui.ConfigurationScreen(container, null));
        });
        add("config settle", 10, () -> {});
        String section = CFG + "section.guardvillagersgarrison.synced.toml";
        add("open synced", 10, () -> UiShotDriver.clickDeepIfListed(mc, section));
        for (int n = 0; n < 14; n++) add("config scroll to " + sub, 3, () -> scrollConfigSection(mc, CFG + sub, false));
        add("config open " + sub, 10, () -> scrollConfigSection(mc, CFG + sub, true));
    }

    private static AbstractWidget row(Minecraft mc, String key, Class<?> type) {
        String label = Component.translatable(CFG + key).getString();
        List<AbstractWidget> flat = new ArrayList<>();
        flatten(mc.gui.screen(), flat);
        for (int i = 0; i < flat.size(); i++) {
            if (!flat.get(i).getMessage().getString().equals(label)) continue;
            for (int j = i; j < flat.size() && j < i + 3; j++) if (type.isInstance(flat.get(j))) return flat.get(j);
        }
        return null;
    }

    /** Scrolls the list until the row of {@code key} is inside it. */
    private static void reveal(Minecraft mc, String key, Class<?> type) {
        for (int n = 0; n < 30; n++) {
            add("reveal " + key, 2, () -> {
                AbstractWidget w = row(mc, key, type);
                var screen = mc.gui.screen();
                if (w == null || w.getY() + w.getHeight() > screen.height - 40) screen.mouseScrolled(screen.width / 2.0, screen.height / 2.0, 0, -0.5);
                else if (w.getY() < 36) screen.mouseScrolled(screen.width / 2.0, screen.height / 2.0, 0, 0.5);
            });
        }
    }

    private static void tooltipShot(Minecraft mc, String name, String key, Class<?> type) {
        shoot(mc, name, () -> {
            var w = row(mc, key, type);
            if (w == null) {
                LOG.info(P + "no row {}", key);
                return;
            }
            var screen = mc.gui.screen();
            if (w.getY() + w.getHeight() > screen.height - 36) screen.mouseScrolled(screen.width / 2.0, screen.height / 2.0, 0, -3);
            w = row(mc, key, type);
            mouse(mc, w.getX() + 6, w.getY() + w.getHeight() / 2.0);
        }, 15);
    }

    private static void mouse(Minecraft mc, double guiX, double guiY) {
        double scale = mc.getWindow().getGuiScale();
        try {
            for (String n : new String[] {"xpos", "ypos"}) {
                var f = mc.mouseHandler.getClass().getDeclaredField(n);
                f.setAccessible(true);
                f.setDouble(mc.mouseHandler, (n.equals("xpos") ? guiX : guiY) * scale);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void leaveConfig(Minecraft mc) {
        for (int i = 0; i < 4; i++) add("config done", 8, () -> {
            if (mc.gui.screen() != null) {
                String done = Component.translatable("gui.done").getString();
                var w = findDeep(mc.gui.screen(), done);
                if (w != null) press(mc.gui.screen(), w.getX() + w.getWidth() / 2.0, w.getY() + w.getHeight() / 2.0);
                else mc.gui.screen().onClose();
            }
        });
        close(mc);
    }

    private static void setStable(Minecraft mc, String weight, boolean toggle) {
        openSection(mc, "villageBuildings");
        reveal(mc, "villageBuildings.stable", net.minecraft.client.gui.components.AbstractSliderButton.class);
        add("slide weight " + weight, 10, () -> {
            var w = row(mc, "villageBuildings.stable", net.minecraft.client.gui.components.AbstractSliderButton.class);
            int v = Integer.parseInt(weight);
            double x = v == 0 ? w.getX() + 1 : w.getX() + 4 + (v + 0.3) / 51.0 * (w.getWidth() - 8);
            try {
                var m = net.minecraft.client.gui.components.AbstractSliderButton.class.getDeclaredMethod("setValue", double.class);
                m.setAccessible(true);
                m.invoke(w, v == 0 ? 0.0 : (v + 0.3) / 51.0);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
            w.onRelease(new net.minecraft.client.input.MouseButtonEvent(x, w.getY() + 2, new net.minecraft.client.input.MouseButtonInfo(1, 0)));
            LOG.info(P + "slider now '{}'", w.getMessage().getString());
        });
        shoot(mc, "mnt_20_weight" + weight, null, 5, WIDE);
        leaveConfig(mc);
        if (!toggle) return;
        openSection(mc, "mounted");
        reveal(mc, "mounted.stableGuardMounted", CycleButton.class);
        add("toggle stable mounted", 10, () -> {
            var w = row(mc, "mounted.stableGuardMounted", CycleButton.class);
            press(mc.gui.screen(), w.getX() + w.getWidth() / 2.0, w.getY() + w.getHeight() / 2.0);
        });
        shoot(mc, "mnt_20_toggle", null, 5, WIDE);
        leaveConfig(mc);
    }

    private static void config(Minecraft mc) {
        openSection(mc, "mounted");
        screenShots(mc, "mnt_01_mounted_top");
        reveal(mc, "mounted.stableGuardMounted", CycleButton.class);
        tooltipShot(mc, "mnt_01_mounted_stable_tip", "mounted.stableGuardMounted", CycleButton.class);
        leaveConfig(mc);
        openSection(mc, "villageBuildings");
        reveal(mc, "villageBuildings.stable", net.minecraft.client.gui.components.AbstractSliderButton.class);
        screenShots(mc, "mnt_01_buildings");
        tooltipShot(mc, "mnt_01_buildings_tip", "villageBuildings.stable", net.minecraft.client.gui.components.AbstractSliderButton.class);
        leaveConfig(mc);
        setStable(mc, "0", true);
        check(mc, "20a", () -> GarrisonConfig.WEIGHT_STABLE.get() == 0 && !GarrisonConfig.STABLE_GUARD_MOUNTED.get(),
                () -> "weight=" + GarrisonConfig.WEIGHT_STABLE.get() + "/raw " + GarrisonConfig.WEIGHT_STABLE.getRaw() + " mounted=" + GarrisonConfig.STABLE_GUARD_MOUNTED.get() + "/raw " + GarrisonConfig.STABLE_GUARD_MOUNTED.getRaw());
        openSection(mc, "villageBuildings");
        reveal(mc, "villageBuildings.stable", net.minecraft.client.gui.components.AbstractSliderButton.class);
        shoot(mc, "mnt_20_reloaded", () -> mouseAway(mc), 10, WIDE);
        leaveConfig(mc);
        rejoin(mc);
        check(mc, "20a-reload", () -> GarrisonConfig.WEIGHT_STABLE.get() == 0 && !GarrisonConfig.STABLE_GUARD_MOUNTED.get(),
                () -> "after rejoin weight=" + GarrisonConfig.WEIGHT_STABLE.get() + " mounted=" + GarrisonConfig.STABLE_GUARD_MOUNTED.get());
        helpPage(mc, "mnt_20_help_w0", "mounted", 12, 4);
        setStable(mc, "3", true);
        check(mc, "20b", () -> GarrisonConfig.WEIGHT_STABLE.get() == 3 && GarrisonConfig.STABLE_GUARD_MOUNTED.get(),
                () -> "weight=" + GarrisonConfig.WEIGHT_STABLE.get() + "/raw " + GarrisonConfig.WEIGHT_STABLE.getRaw() + " mounted=" + GarrisonConfig.STABLE_GUARD_MOUNTED.get() + "/raw " + GarrisonConfig.STABLE_GUARD_MOUNTED.getRaw());
    }

    private static void rejoin(Minecraft mc) {
        add("leave world", 40, () -> mc.disconnectFromWorld(Component.literal("mnt1 reload")));
        add("open again", 20, () -> mc.createWorldOpenFlows().openWorld(UiShotDriver.world, () -> {}));
        until("back in world", () -> mc.player != null && mc.level != null && mc.gui.screen() == null, () -> {});
        add("settle world", 100, () -> {});
    }

    // ---- help --------------------------------------------------------------------------------------------------

    private static void helpPage(Minecraft mc, String name, String section, int notches, int pages) {
        openBoard(mc);
        add("go help", 10, () -> click(mc, S + "board.menu.help"));
        add("open section", 10, () -> click(mc, S + "board.help.h." + section));
        for (int i = 0; i < pages; i++) {
            shoot(mc, name + "_p" + i, () -> mouseAway(mc), 8, WIDE);
            add("scroll help", 8, () -> UiShotDriver.scroll(mc, notches));
        }
        close(mc);
    }

    // ---- item 2 ------------------------------------------------------------------------------------------------

    private static void cards(Minecraft mc) {
        reset(mc);
        stand(mc, 0, 1);
        rider(mc, "r", "own", () -> at(0, 0, 4), 180, true);
        scroll(mc, false);
        look(mc, "r", 1.0);
        use(mc, 25);
        check(mc, "2", () -> screen(mc).equals("GuardScreen"), () -> "screen=" + screen(mc));
        screenShots(mc, "mnt_02_dismount");
        close(mc);
    }

    // ---- items 5, 6, 7 -----------------------------------------------------------------------------------------

    private static void refusal(Minecraft mc) {
        reset(mc);
        stand(mc, 4, 2);
        rider(mc, "v", "village", () -> at(4, 0, 5), 180, true);
        add("settle membership", 40, () -> {});
        scroll(mc, true);
        select(mc, "Northern Watch");
        stand(mc, 4, 1);
        look(mc, "v", 1.0);
        use(mc, 25);
        lookAt(mc, () -> Vec3.atBottomCenterOf(at(5, 0, 5)));
        snap(mc, "mnt_06_before_order");
        use(mc, 12);
        snap(mc, "mnt_05_refusal_message");
        add("log refusal", 0, () -> LOG.info(P + "refusal bar='{}' blockers={}", bar(mc), RideBlockersState.drawn()));
        lookAt(mc, () -> Vec3.atCenterOf(at(10, 1, 7)));
        snap(mc, "mnt_06_aim_blocker");
        lookAt(mc, () -> Vec3.atBottomCenterOf(at(6, 0, 7)));
        snap(mc, "mnt_06_aim_ground");
        add("wait highlight gone", 260, () -> {});
        lookAt(mc, () -> Vec3.atCenterOf(at(10, 1, 7)));
        snap(mc, "mnt_05_after_time");
        scroll(mc, false);
        add("clear highlight", 5, () -> RideBlockersState.clearAll());
        // item 7: the desk page, one check per territory kind.
        for (String place : List.of("Post", "Route", "Area")) {
            stand(mc, 0, 1);
            openBoard(mc);
            add("go territories", 10, () -> click(mc, S + "board.menu.territories"));
            add("pick territory", 20, () -> clickList(mc));
            add("open place " + place, 15, () -> {
                openPlace(mc, place);
                LOG.info(P + "rows after {}", place);
                dump(mc);
            });
            add("check for riders " + place, 40, () -> click(mc, S + "button.check_for_riders"));
            screenShots(mc, "mnt_07_" + place.toLowerCase(java.util.Locale.ROOT));
            if (place.equals("Route")) {
                add("hide boxes", 10, () -> {
                    LOG.info(P + "ride button {}", RideBlockersState.buttonNow());
                    dump(mc);
                });
                close(mc);
                stand(mc, 7, 1);
                lookAt(mc, () -> Vec3.atCenterOf(at(10, 1, 7)));
                snap(mc, "mnt_05_boxes");
                add("wait highlight gone", 260, () -> {});
                snap(mc, "mnt_05_boxes_gone");
                stand(mc, 0, 1);
                openBoard(mc);
                add("go territories", 10, () -> click(mc, S + "board.menu.territories"));
                add("settle page", 10, () -> {});
                screenShots(mc, "mnt_05_button_again");
                add("press show", 10, () -> {
                    if (UiShotDriver.present(mc, S + "button.show_ride_blockers")) click(mc, S + "button.show_ride_blockers");
                    else LOG.info(P + "CHECK 5 FAIL no show button after the highlight ended");
                });
                close(mc);
                stand(mc, 7, 1);
                lookAt(mc, () -> Vec3.atCenterOf(at(10, 1, 7)));
                snap(mc, "mnt_05_shown_by_button");
                add("clear highlight", 5, () -> RideBlockersState.clearAll());
            } else {
                close(mc);
            }
        }
    }

    /** Scrolls the detail panel until the row of the place shows, then clicks it (it expands and offers the check). */
    static void openPlace(Minecraft mc, String place) {
        String name = place.startsWith("Area guards") ? place : place + " 1";
        for (int i = 0; i < 30; i++) {
            AbstractWidget target = null;
            for (AbstractWidget w : widgets(mc.gui.screen())) {
                if (w.getClass().getSimpleName().equals("RowButton") && (w.getMessage().getString().startsWith(name) || (name.equals("Area guards") && w.getMessage().getString().contains(name)))) target = w;
            }
            if (target == null) break;
            if (target.isVisible()) {
                press(mc.gui.screen(), target.getX() + target.getWidth() / 2.0, target.getY() + target.getHeight() / 2.0);
                LOG.info(P + "opened place '{}'", target.getMessage().getString());
                return;
            }
            mc.gui.screen().mouseScrolled(target.getX() + target.getWidth() / 2.0, mc.gui.screen().height / 2.0, 0, -1);
        }
        LOG.info(P + "place row '{}' not found", name);
    }

    // ---- items 11, 12, 13 --------------------------------------------------------------------------------------

    private static void selectGuard(Minecraft mc) {
        scroll(mc, true);
        look(mc, "f", 1.0);
        use(mc, 30);
        add("log selected", 0, () -> LOG.info(P + "after select: bar='{}' screen={}", bar(mc), screen(mc)));
    }

    private static void horses(Minecraft mc) {
        cmd(mc, "gamemode survival", 10);
        reset(mc);
        stand(mc, -6, 0);
        foot(mc, "f", "own", () -> at(-9, 0, 4), false);
        horse(mc, "h", () -> at(-6, 0, 4), true, true);
        horse(mc, "far", () -> at(-6, 0, 8), true, true);
        horse(mc, "wild", () -> at(-3, 0, 4), false, false);
        horse(mc, "bare", () -> at(-1, 0, 2), true, false);
        add("hold guard", 5, () -> sv(mc, l -> ((net.minecraft.world.entity.Mob) l.getEntity(ids.get("f"))).setNoAi(true)));
        scroll(mc, true);
        look(mc, "h", 1.0);
        snap(mc, "mnt_11_no_selection");
        selectGuard(mc);
        look(mc, "h", 1.0);
        snap(mc, "mnt_11_near");
        add("log glow near", 0, () -> LOG.info(P + "glow h={} bar='{}'", client(mc, "h").isCurrentlyGlowing(), bar(mc)));
        look(mc, "far", 1.0);
        snap(mc, "mnt_11_far");
        add("log glow far", 0, () -> LOG.info(P + "glow far={} dist={} bar='{}'", client(mc, "far").isCurrentlyGlowing(), mc.player.distanceTo(client(mc, "far")), bar(mc)));
        // item 13 first, the guard is still on foot and stays selected
        look(mc, "wild", 1.0);
        use(mc, 15);
        snap(mc, "mnt_13_untamed");
        stand(mc, -1, 0);
        look(mc, "bare", 1.0);
        use(mc, 15);
        snap(mc, "mnt_13_unsaddled");
        look(mc, "f", 1.0);
        add("aim back", 5, () -> {});
        look(mc, "bare", 1.0);
        add("sneak on", 10, () -> mc.options.keyShift.setDown(true));
        use(mc, 25);
        add("sneak off", 5, () -> mc.options.keyShift.setDown(false));
        check(mc, "13", () -> screen(mc).contains("Horse"), () -> "sneak click screen=" + screen(mc) + " bar=" + bar(mc));
        snap(mc, "mnt_13_sneak");
        close(mc);
        // item 12
        add("guard ai on", 5, () -> sv(mc, l -> ((net.minecraft.world.entity.Mob) l.getEntity(ids.get("f"))).setNoAi(false)));
        stand(mc, -6, 0);
        look(mc, "h", 1.0);
        add("log focus", 0, () -> LOG.info(P + "before mount click bar='{}'", bar(mc)));
        add("hold use", 8, () -> {
            KeyMapping.click(mc.options.keyUse.getKey());
            mc.options.keyUse.setDown(true);
        });
        snap(mc, "mnt_12_message");
        add("held", 80, () -> {});
        add("release", 5, () -> mc.options.keyUse.setDown(false));
        add("walk and mount", 160, () -> {});
        check(mc, "12", () -> client(mc, "f").getVehicle() != null && client(mc, "f").getVehicle().getUUID().equals(ids.get("h"))
                        && !mc.player.isPassenger() && mc.gui.screen() == null,
                () -> "vehicle=" + client(mc, "f").getVehicle() + " passenger=" + mc.player.isPassenger() + " screen=" + screen(mc));
        stand(mc, -6, -1);
        look(mc, "f", 0.5);
        snap(mc, "mnt_12_mounted");
    }

    // ---- item 15 -----------------------------------------------------------------------------------------------

    private static void rightClickHorse(Minecraft mc) {
        for (String mode : List.of("survival", "creative")) {
            cmd(mc, "gamemode " + mode, 10);
            reset(mc);
            stand(mc, 0, 1);
            rider(mc, "r", "own", () -> at(0, 0, 4), 90, true);
            scroll(mc, false);
            lookAt(mc, () -> client(mc, "r").getVehicle().position().add(-0.4, 0.8, 0));
            use(mc, 25);
            check(mc, "15-" + mode, () -> screen(mc).equals("GuardScreen") && !mc.player.isPassenger(),
                    () -> "screen=" + screen(mc) + " passenger=" + mc.player.isPassenger());
            shoot(mc, "mnt_15_" + mode, () -> mouseAway(mc), 10, WIDE);
            close(mc);
        }
    }

    // ---- item 14 -----------------------------------------------------------------------------------------------

    private static void board(Minecraft mc) {
        reset(mc);
        add("away", 80, () -> command(mc, "tp @s " + (base.getX() + 600) + " 150 " + base.getZ()));
        add("flying", 5, () -> mc.player.getAbilities().flying = true);
        rider(mc, "gone", "own", () -> at(600, 140, 0), 180, true);
        add("back", 10, () -> {});
        stand(mc, 0, 1);
        add("unload", 200, () -> {});
        rider(mc, "near", "own", () -> at(0, 0, 4), 180, true);
        add("settle roster", 40, () -> sv(mc, l -> LOG.info(P + "far guard loaded={}", Rosters.loaded(l.getServer(), ids.get("gone")))));
        openBoard(mc);
        add("go guards", 20, () -> click(mc, S + "board.menu.guards"));
        add("settle page", 30, () -> dump(mc));
        screenShots(mc, "mnt_14_board");
        for (int i = 0; i < 2; i++) {
            final int n = i;
            shoot(mc, "mnt_14_board_hover" + i, () -> hoverRow(mc, n), 15, WIDE);
        }
        close(mc);
        add("press J", 10, () -> KeyMapping.click(io.github.linusx1402.garrison.client.screen.PersonalClient.OPEN_KEY.getKey()));
        until("personal screen", () -> screenIs(mc, "PersonalGuardsScreen"), () -> {});
        add("settle personal", 30, () -> dump(mc));
        screenShots(mc, "mnt_14_personal");
        for (int i = 0; i < 2; i++) {
            final int n = i;
            shoot(mc, "mnt_14_personal_hover" + i, () -> hoverRow(mc, n), 15, WIDE);
        }
        // item 17, second half: the help from the personal screen
        add("click help", 10, () -> click(mc, S + "personal.help"));
        until("help screen", () -> screenIs(mc, "HelpScreen"), () -> {});
        shoot(mc, "mnt_17_personal_help", () -> mouseAway(mc), 10, WIDE);
        close(mc);
    }

    /** The mouse near the right end of the n-th list row, where the icons are. */
    private static void hoverRow(Minecraft mc, int n) {
        int i = 0;
        for (AbstractWidget w : widgets(mc.gui.screen())) {
            if (w.getClass().getSimpleName().equals("RowButton") && w.isVisible() && i++ == n) {
                mouse(mc, w.getX() + w.getWidth() - 8, w.getY() + w.getHeight() / 2.0);
                LOG.info(P + "row {} '{}' x={} y={} w={}", n, w.getMessage().getString(), w.getX(), w.getY(), w.getWidth());
                return;
            }
        }
    }

    // ---- item 16 -----------------------------------------------------------------------------------------------

    private static void recruit(Minecraft mc) {
        cmd(mc, "gamemode survival", 10);
        reset(mc);
        stand(mc, 0, 1);
        rider(mc, "r", "village", () -> at(-2, 0, 4), 180, true);
        foot(mc, "f", "village", () -> at(2, 0, 4), true);
        add("settle membership", 40, () -> {});
        scroll(mc, false);
        for (String key : List.of("r", "f")) {
            look(mc, key, 1.0);
            use(mc, 25);
            add("log card " + key, 0, () -> {
                LOG.info(P + "recruit {} screen={}", key, screen(mc));
                if (mc.gui.screen() != null) dump(mc);
            });
            shoot(mc, "mnt_16_" + (key.equals("r") ? "mounted" : "foot"), () -> mouseAway(mc), 10, WIDE);
            close(mc);
        }
        cmd(mc, "gamemode creative", 10);
        helpPage(mc, "mnt_16_help", "getting", 5, 3);
    }

    // ---- item 17 -----------------------------------------------------------------------------------------------

    private static void help(Minecraft mc) {
        openBoard(mc);
        add("go help", 10, () -> click(mc, S + "board.menu.help"));
        add("open mounted", 10, () -> click(mc, S + "board.help.h.mounted"));
        screenShots(mc, "mnt_17_top");
        close(mc);
        helpPage(mc, "mnt_17_help", "mounted", 6, 5);
    }

    // ---- set mnt3: CC-C recheck --------------------------------------------------------------------------------

    static void plan3(Minecraft mc) {
        UiShotDriver.world = "Stable Check";
        UiShotDriver.keepGoing = true;
        cmd(mc, "gamerule spawn_mobs false", 5);
        cmd(mc, "gamerule advance_time false", 5);
        cmd(mc, "time set day", 5);
        scene(mc);
        // item 2: guard screen at both sizes, then the desk's Guards page with the mounted guard selected
        reset(mc);
        stand(mc, 0, 1);
        rider(mc, "r", "own", () -> at(0, 0, 4), 180, true);
        scroll(mc, false);
        look(mc, "r", 1.0);
        use(mc, 25);
        check(mc, "2-screen", () -> screen(mc).equals("GuardScreen"), () -> "screen=" + screen(mc));
        screenShots(mc, "mnt3_02_guardscreen");
        close(mc);
        openBoard(mc);
        add("go guards", 20, () -> click(mc, S + "board.menu.guards"));
        add("select mounted guard", 20, () -> {
            dump(mc);
            UiShotDriver.clickRowScrolling(mc, names.get("r"));
        });
        screenShots(mc, "mnt3_02_desk");
        close(mc);
        // item 7 Area: the row "Area guards"
        stand(mc, 0, 1);
        openBoard(mc);
        add("go territories", 10, () -> click(mc, S + "board.menu.territories"));
        add("pick territory", 20, () -> clickList(mc));
        add("open Area guards", 15, () -> {
            openPlace(mc, "Area guards");
            dump(mc);
        });
        add("check for riders area", 40, () -> click(mc, S + "button.check_for_riders"));
        shoot(mc, "mnt3_07_area", () -> mouseAway(mc), 10, P640);
        close(mc);
        // item 5: Hide, then Show. The highlight is lengthened so the screenshots fit in it.
        add("highlight 25 s", 2, () -> io.github.linusx1402.garrison.client.GarrisonClientConfig.HIGHLIGHT_SECONDS.set(25));
        stand(mc, 0, 1);
        openBoard(mc);
        add("go territories", 10, () -> click(mc, S + "board.menu.territories"));
        add("pick territory", 20, () -> clickList(mc));
        add("open Route 1", 15, () -> openPlace(mc, "Route"));
        add("check for riders route", 30, () -> click(mc, S + "button.check_for_riders"));
        add("log button 1", 0, () -> LOG.info(P + "ride button now {}", RideBlockersState.buttonNow()));
        shoot(mc, "mnt3_05_a_hide", () -> mouseAway(mc), 10, P640);
        add("press hide", 15, () -> click(mc, S + "button.hide_ride_blockers"));
        add("log button 2", 0, () -> LOG.info(P + "ride button now {}", RideBlockersState.buttonNow()));
        shoot(mc, "mnt3_05_b_show", () -> mouseAway(mc), 10, P640);
        add("press show", 15, () -> {
            if (UiShotDriver.present(mc, S + "button.show_ride_blockers")) click(mc, S + "button.show_ride_blockers");
            else LOG.info(P + "CHECK 5 FAIL no show button after hiding");
        });
        add("log button 3", 0, () -> LOG.info(P + "ride button now {}", RideBlockersState.buttonNow()));
        close(mc);
        stand(mc, 7, 1);
        lookAt(mc, () -> Vec3.atCenterOf(at(10, 1, 7)));
        shoot(mc, "mnt3_05_c_boxes", null, 10, P640);
        add("clear highlight", 5, () -> RideBlockersState.clearAll());
        // item 16: close to the village guards (reach 3), reputation and emeralds
        cmd(mc, "gamemode survival", 10);
        cmd(mc, "give @s minecraft:emerald 64", 10);
        reset(mc);
        stand(mc, 0, 2);
        rider(mc, "r", "village", () -> at(-1, 0, 4), 180, true);
        foot(mc, "f", "village", () -> at(1, 0, 4), true);
        add("settle membership", 40, () -> {});
        scroll(mc, false);
        for (String key : List.of("r", "f")) {
            look(mc, key, 1.0);
            add("sneak on", 10, () -> mc.options.keyShift.setDown(true));
            use(mc, 25);
            add("sneak off", 5, () -> mc.options.keyShift.setDown(false));
            add("log card " + key, 0, () -> {
                LOG.info(P + "recruit {} screen={} dist={}", key, screen(mc), mc.player.distanceTo(client(mc, key)));
                if (mc.gui.screen() != null) dump(mc);
            });
            shoot(mc, "mnt3_16_" + (key.equals("r") ? "mounted" : "foot"), () -> mouseAway(mc), 10, WIDE);
            close(mc);
        }
        // item 14: personal guards screen, loaded and unloaded row hover on the icon
        cmd(mc, "gamemode creative", 10);
        reset(mc);
        add("away", 80, () -> command(mc, "tp @s " + (base.getX() + 600) + " 150 " + base.getZ()));
        add("flying", 5, () -> mc.player.getAbilities().flying = true);
        rider(mc, "gone", "own", () -> at(600, 140, 0), 180, true);
        add("back", 10, () -> {});
        stand(mc, 0, 1);
        add("unload", 200, () -> {});
        rider(mc, "near", "own", () -> at(0, 0, 4), 180, true);
        add("settle roster", 40, () -> sv(mc, l -> LOG.info(P + "far guard loaded={}", Rosters.loaded(l.getServer(), ids.get("gone")))));
        add("press J", 10, () -> KeyMapping.click(io.github.linusx1402.garrison.client.screen.PersonalClient.OPEN_KEY.getKey()));
        until("personal screen", () -> screenIs(mc, "PersonalGuardsScreen"), () -> {});
        add("settle personal", 30, () -> dump(mc));
        shoot(mc, "mnt3_14_loaded", () -> hoverNamed(mc, "near"), 40, WIDE);
        shoot(mc, "mnt3_14_unloaded", () -> hoverNamed(mc, "gone"), 40, WIDE);
        // item 17, personal help
        add("click help", 10, () -> click(mc, S + "personal.help"));
        until("help screen", () -> screenIs(mc, "HelpScreen"), () -> {});
        add("open mounted", 10, () -> {
            dump(mc);
            click(mc, S + "board.help.h.mounted");
        });
        headingToTop(mc);
        for (int i = 0; i < 6; i++) {
            shoot(mc, "mnt3_17_personal_p" + i, () -> mouseAway(mc), 8, P640);
            add("scroll help", 8, () -> UiShotDriver.scroll(mc, 5));
        }
        close(mc);
        // item 17, desk help
        stand(mc, 0, 1);
        openBoard(mc);
        add("go help", 10, () -> click(mc, S + "board.menu.help"));
        add("open mounted", 10, () -> click(mc, S + "board.help.h.mounted"));
        headingToTop(mc);
        for (int i = 0; i < 6; i++) {
            shoot(mc, "mnt3_17_desk_p" + i, () -> mouseAway(mc), 8, P640);
            add("scroll help", 8, () -> UiShotDriver.scroll(mc, 5));
        }
        close(mc);
        // item 1: the tooltip of the label "Stable weight"
        openSection(mc, "villageBuildings");
        reveal(mc, "villageBuildings.stable", net.minecraft.client.gui.components.AbstractSliderButton.class);
        shoot(mc, "mnt3_01_label_tip", () -> {
            String label = Component.translatable(CFG + "villageBuildings.stable").getString();
            var w = findDeep(mc.gui.screen(), label);
            if (w == null) {
                LOG.info(P + "no label widget");
                return;
            }
            LOG.info(P + "label widget {} x={} y={} w={} h={}", w.getClass().getSimpleName(), w.getX(), w.getY(), w.getWidth(), w.getHeight());
            mouse(mc, w.getX() + Math.min(w.getWidth(), 60) / 2.0, w.getY() + w.getHeight() / 2.0);
        }, 40, WIDE);
        leaveConfig(mc);
    }

    /** The mouse on the saddle icon of the row of the named guard (right end of the first line, see RowButton). */
    private static void hoverNamed(Minecraft mc, String key) {
        String name = names.get(key);
        for (AbstractWidget w : widgets(mc.gui.screen())) {
            if (w.getClass().getSimpleName().equals("RowButton") && w.isVisible() && w.getMessage().getString().contains(name)) {
                double my = w.getHeight() >= 22 ? w.getY() + 6 : w.getY() + w.getHeight() / 2.0;
                mouse(mc, w.getX() + w.getWidth() - 8, my);
                LOG.info(P + "hover {} '{}' x={} y={} w={} h={}", key, w.getMessage().getString(), w.getX(), w.getY(), w.getWidth(), w.getHeight());
                return;
            }
        }
        LOG.info(P + "no row for {} '{}'", key, name);
    }

    /** Scrolls a help screen in small steps until the opened heading is near the top of the view. */
    private static void headingToTop(Minecraft mc) {
        for (int n = 0; n < 40; n++) {
            add("heading to top", 2, () -> {
                var screen = mc.gui.screen();
                var w = findDeep(screen, Component.translatable(S + "board.help.h.mounted").getString());
                if (w == null) return;
                if (w.getY() > 50) screen.mouseScrolled(screen.width / 2.0, screen.height / 2.0, 0, -0.5);
                else if (w.getY() < 28) screen.mouseScrolled(screen.width / 2.0, screen.height / 2.0, 0, 0.5);
            });
        }
        add("log heading", 5, () -> {
            var w = findDeep(mc.gui.screen(), Component.translatable(S + "board.help.h.mounted").getString());
            LOG.info(P + "heading y={}", w == null ? "none" : w.getY());
        });
    }

    // ---- set mnt4: the leftovers of mnt3 -----------------------------------------------------------------------

    static void plan4(Minecraft mc) {
        UiShotDriver.world = "Stable Check";
        UiShotDriver.keepGoing = true;
        cmd(mc, "gamerule spawn_mobs false", 5);
        cmd(mc, "gamerule advance_time false", 5);
        cmd(mc, "time set day", 5);
        scene(mc);
        // item 2, desk Guards page with the mounted guard selected
        reset(mc);
        stand(mc, 0, 1);
        rider(mc, "r", "own", () -> at(0, 0, 4), 180, true);
        add("settle", 30, () -> {});
        openBoard(mc);
        add("go guards", 20, () -> click(mc, S + "board.menu.guards"));
        add("select mounted guard", 20, () -> {
            dump(mc);
            UiShotDriver.clickRowScrolling(mc, client(mc, "r").getName().getString());
        });
        screenShots(mc, "mnt4_02_desk");
        close(mc);
        // item 16 with enough reputation, close to the guards
        cmd(mc, "garrison reputation set @s 500", 10);
        cmd(mc, "gamemode survival", 10);
        cmd(mc, "give @s minecraft:emerald 64", 10);
        reset(mc);
        stand(mc, 0, 2);
        rider(mc, "r", "village", () -> at(-1, 0, 4), 180, true);
        foot(mc, "f", "village", () -> at(1, 0, 4), true);
        add("settle membership", 40, () -> {});
        scroll(mc, false);
        for (String key : List.of("r", "f")) {
            look(mc, key, 1.0);
            add("sneak on", 10, () -> mc.options.keyShift.setDown(true));
            use(mc, 25);
            add("sneak off", 5, () -> mc.options.keyShift.setDown(false));
            add("log card " + key, 0, () -> LOG.info(P + "recruit {} screen={}", key, screen(mc)));
            shoot(mc, "mnt4_16_" + (key.equals("r") ? "mounted" : "foot"), () -> mouseAway(mc), 10, WIDE);
            close(mc);
        }
        // item 14: the loaded row
        cmd(mc, "gamemode creative", 10);
        reset(mc);
        stand(mc, 0, 1);
        rider(mc, "near", "own", () -> at(0, 0, 4), 180, true);
        add("settle roster", 40, () -> {});
        add("press J", 10, () -> KeyMapping.click(io.github.linusx1402.garrison.client.screen.PersonalClient.OPEN_KEY.getKey()));
        until("personal screen", () -> screenIs(mc, "PersonalGuardsScreen"), () -> {});
        add("settle personal", 30, () -> dump(mc));
        shoot(mc, "mnt4_14_loaded", () -> {
            String name = client(mc, "near").getName().getString();
            names.put("near", name);
            hoverNamed(mc, "near");
        }, 40, WIDE);
        close(mc);
    }
}
