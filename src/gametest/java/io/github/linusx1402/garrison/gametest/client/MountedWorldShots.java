package io.github.linusx1402.garrison.gametest.client;

import static io.github.linusx1402.garrison.gametest.client.UiShotDriver.*;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.command.CampService;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.gametest.dev.DevCommands;
import io.github.linusx1402.garrison.gametest.dev.StreetDevCommands;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Dev only: scenario sets {@code mnt2} (normal world with villages: items 8, 9, 19) and {@code mnt2f} (superflat: items 3, 4,
 * 10, 18) of the mounted guards client checks. Screenshots are named {@code mnt2_<item>_*}.
 */
final class MountedWorldShots {
    private static BoundingBox box;
    private static Vec3 target = Vec3.ZERO;
    private static final int[][] WIDE = {{1280, 720, 2}};

    private MountedWorldShots() {}

    private static void dev(Minecraft mc, String command, BooleanSupplier doneWhen, int[] before, Supplier<Integer> counter) {
        add("cmd " + command, 0, () -> {
            before[0] = counter.get();
            command(mc, command);
        });
        until("finished " + command, () -> counter.get() > before[0], () -> {});
        add("after " + command, 20, () -> {});
    }

    private static void devStreets(Minecraft mc, String command) {
        dev(mc, command, () -> true, new int[1], () -> StreetDevCommands.finished);
    }

    private static void devGrid(Minecraft mc, String command) {
        dev(mc, command, () -> true, new int[1], () -> DevCommands.finished);
    }

    private static Map<String, Integer> census(ServerLevel l, AABB area) {
        Map<String, Integer> out = new TreeMap<>();
        for (Entity e : l.getEntities((Entity) null, area, x -> !(x instanceof net.minecraft.world.entity.player.Player))) {
            String key = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath();
            if (e instanceof Guard g && g.getVehicle() != null) key = "MOUNTED_guard";
            if (e instanceof AbstractHorse h && !h.isTamed()) key += "_untamed";
            out.merge(key, 1, Integer::sum);
        }
        return out;
    }

    private static String blocks(ServerLevel l, BoundingBox b) {
        int chest = 0, barrel = 0, lime = 0, filled = 0, bed = 0;
        for (BlockPos p : BlockPos.betweenClosed(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ())) {
            var s = l.getBlockState(p);
            if (s.is(Blocks.CHEST)) chest++;
            if (s.is(Blocks.BARREL)) barrel++;
            if (BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath().equals("lime_wool")) lime++;
            if (s.is(net.minecraft.tags.BlockTags.BEDS)) bed++;
            if ((s.is(Blocks.CHEST) || s.is(Blocks.BARREL)) && l.getBlockEntity(p) instanceof net.minecraft.world.Container c && !c.isEmpty()) filled++;
        }
        return "chests=" + chest + " barrels=" + barrel + " filledContainers=" + filled + " limeWool=" + lime + " beds=" + bed;
    }

    private static int surface(ServerLevel l, int x, int z) {
        return l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    }

    /** Teleports the (spectator) player to {@code from} and turns it to {@code to}. */
    private static void tpFace(Minecraft mc, Supplier<Vec3> from, Supplier<Vec3> to, int wait) {
        add("tp face", wait, () -> {
            Vec3 f = from.get(), t = to.get();
            command(mc, String.format(Locale.ROOT, "tp @s %.2f %.2f %.2f facing %.2f %.2f %.2f", f.x, f.y, f.z, t.x, t.y, t.z));
        });
    }

    // ---- set mnt2: villages (items 8, 9, 19) ------------------------------------------------------------------

    static void planVillage(Minecraft mc) {
        UiShotDriver.keepGoing = true;
        cmd(mc, "gamerule spawn_mobs false", 5);
        cmd(mc, "gamerule advance_time false", 5);
        cmd(mc, "gamerule advance_weather false", 5);
        cmd(mc, "time set day", 5);
        cmd(mc, "weather clear", 5);
        devStreets(mc, "garrisondev streets 40 startsOnly");
        cmd(mc, "gamemode spectator", 10);

        // item 8: a plains village without a stable
        add("find village", 5, () -> onServer(mc, server -> {
            var l = server.overworld();
            var b = StreetDevCommands.plainsSpot(l, false);
            LOG.info(P + "item 8 village {}", b.map(BoundingBox::toString).orElse("NONE"));
            b.ifPresent(x -> box = x);
        }));
        add("tp to the village", 5, () -> sv(mc, l -> {
            int x = box.getCenter().getX(), z = box.getCenter().getZ();
            command(mc, String.format(Locale.ROOT, "tp @s %d %d %d", x, surface(l, x, z) + 6, z));
        }));
        add("settle village", 160, () -> {});
        add("census 8", 5, () -> sv(mc, l -> {
            AABB area = AABB.of(box).inflate(90);
            LOG.info(P + "item 8 census {}", census(l, area));
            Guard best = null;
            int mounted = 0;
            for (Guard g : l.getEntitiesOfClass(Guard.class, area)) {
                if (g.getVehicle() == null) continue;
                mounted++;
                var h = g.getVehicle();
                LOG.info(P + "item 8 mounted guard at {} guardYaw={} horseYaw={} horse={} saddle={} horseArmour={} mainhand={} offhand={} head={}",
                        g.blockPosition().toShortString(), g.getYRot(), h.getYRot(), h.getType().toShortString(),
                        h instanceof AbstractHorse ah && !ah.getItemBySlot(EquipmentSlot.SADDLE).isEmpty(),
                        h instanceof Mob m ? m.getItemBySlot(EquipmentSlot.BODY) : "?", g.getMainHandItem(), g.getOffhandItem(), g.getItemBySlot(EquipmentSlot.HEAD));
                if (best == null || g.distanceToSqr(box.getCenter().getX(), g.getY(), box.getCenter().getZ()) < best.distanceToSqr(box.getCenter().getX(), g.getY(), box.getCenter().getZ())) best = g;
            }
            LOG.info(P + "item 8 mounted guards within 90 of the centre: {}", mounted);
            if (best != null) target = best.position().add(0, 1.2, 0);
            if (best != null) {
                BlockPos p = best.blockPosition();
                LOG.info(P + "item 8 nearest: {} block below: {} {}", p.toShortString(), l.getBlockState(p.below()), l.getBlockState(p.below(2)));
            }
        }));
        tpFace(mc, () -> target.add(5, 1.5, 5), () -> target, 20);
        MountedShots.snap(mc, "mnt2_08_guard");
        tpFace(mc, () -> target.add(0, 22, 14), () -> target, 20);
        MountedShots.snap(mc, "mnt2_08_overview");

        // item 9: a plains village with a stable
        add("find stable", 5, () -> onServer(mc, server -> {
            var b = StreetDevCommands.plainsSpot(server.overworld(), true);
            LOG.info(P + "item 9 stable {}", b.map(BoundingBox::toString).orElse("NONE"));
            b.ifPresent(x -> box = x);
        }));
        add("tp to the stable", 5, () -> sv(mc, l -> {
            int x = box.getCenter().getX(), z = box.getCenter().getZ();
            target = new Vec3(x + 0.5, box.minY() + 3, z + 0.5);
            command(mc, String.format(Locale.ROOT, "tp @s %d %d %d", x, surface(l, x, z) + 12, z));
        }));
        add("settle stable", 160, () -> {});
        add("census 9", 5, () -> sv(mc, l -> {
            LOG.info(P + "item 9 stable box {} size {}x{}x{}", box, box.getXSpan(), box.getYSpan(), box.getZSpan());
            LOG.info(P + "item 9 census near the stable {}", census(l, AABB.of(box).inflate(8)));
            LOG.info(P + "item 9 blocks {}", blocks(l, box));
            for (Guard g : l.getEntitiesOfClass(Guard.class, AABB.of(box).inflate(8)))
                LOG.info(P + "item 9 guard at {} vehicle={} mainhand={}", g.blockPosition().toShortString(), g.getVehicle(), g.getMainHandItem());
        }));
        for (int[] d : new int[][] {{0, 9, 16}, {0, 20, 1}, {16, 9, 0}, {-16, 9, 0}}) {
            tpFace(mc, () -> target.add(d[0], d[1], d[2]), () -> target, 20);
            MountedShots.snap(mc, "mnt2_09_" + d[0] + "_" + d[1] + "_" + d[2]);
        }

        // item 19: the distribution
        devStreets(mc, "garrisondev streets 6");
        cmd(mc, "gamemode creative", 10);
        MountedShots.snap(mc, "mnt2_19_chat");
    }

    /** Set mnt2v: walks plains villages (no stable) until one has a mounted guard (item 8). */
    static void planVillage8(Minecraft mc) {
        UiShotDriver.keepGoing = true;
        cmd(mc, "gamerule spawn_mobs false", 5);
        cmd(mc, "gamerule advance_time false", 5);
        cmd(mc, "time set day", 5);
        devStreets(mc, "garrisondev streets 40 startsOnly");
        cmd(mc, "gamemode spectator", 10);
        for (int k = 0; k < 14; k++) {
            int n = k;
            add("try village " + n, 5, () -> {
                if (target != Vec3.ZERO) return;
                onServer(mc, server -> StreetDevCommands.plainsSpot(server.overworld(), false, n).ifPresent(x -> box = x));
            });
            add("tp " + n, 5, () -> {
                if (target != Vec3.ZERO) return;
                sv(mc, l -> command(mc, String.format(Locale.ROOT, "tp @s %d %d %d", box.getCenter().getX(), surface(l, box.getCenter().getX(), box.getCenter().getZ()) + 6, box.getCenter().getZ())));
            });
            add("settle " + n, 80, () -> {});
            add("census " + n, 5, () -> sv(mc, l -> {
                if (target != Vec3.ZERO) return;
                AABB area = AABB.of(box).inflate(90);
                int mounted = 0;
                for (Guard g : l.getEntitiesOfClass(Guard.class, area)) {
                    if (g.getVehicle() == null) continue;
                    mounted++;
                    var h = g.getVehicle();
                    LOG.info(P + "item 8 mounted guard at {} guardYaw={} horseYaw={} saddle={} horseBody={} main={} off={}", g.blockPosition().toShortString(), g.getYRot(), h.getYRot(),
                            h instanceof AbstractHorse ah && !ah.getItemBySlot(EquipmentSlot.SADDLE).isEmpty(), h instanceof Mob m ? m.getItemBySlot(EquipmentSlot.BODY) : "?", g.getMainHandItem(), g.getOffhandItem());
                    target = g.position().add(0, 1.2, 0);
                    LOG.info(P + "item 8 below {} {}; census {}", l.getBlockState(g.blockPosition().below()), l.getBlockState(g.blockPosition().below(2)), census(l, area));
                }
                LOG.info(P + "item 8 village {} mounted guards {}", n, mounted);
            }));
        }
        tpFace(mc, () -> target.add(5, 1.5, 5), () -> target, 60);
        MountedShots.snap(mc, "mnt2_08b_guard");
        tpFace(mc, () -> target.add(0, 22, 14), () -> target, 20);
        MountedShots.snap(mc, "mnt2_08b_overview");
    }

    // ---- set mnt2f: flat world (items 3, 4, 10, 18) ----------------------------------------------------------------

    static void planFlat(Minecraft mc) {
        UiShotDriver.keepGoing = true;
        cmd(mc, "gamerule spawn_mobs false", 5);
        cmd(mc, "gamerule advance_time false", 5);
        cmd(mc, "time set day", 5);
        add("kill", 5, () -> command(mc, "kill @e[type=!minecraft:player]"));
        item3(mc);
        item4(mc);
        item10(mc);
        item18(mc);
    }

    private static void item3(Minecraft mc) {
        add("tp base", 20, () -> command(mc, String.format(Locale.ROOT, "tp @s %d %d %d 0 0", base.getX(), base.getY(), base.getZ())));
        MountedShots.scroll(mc, true);
        add("camp up + select", 20, () -> onServer(mc, server -> {
            var sp = server.getPlayerList().getPlayer(mc.player.getUUID());
            LOG.info(P + "item 3 setUp -> {} select -> {} maxRadius {}", CampService.setUp(sp), CampService.select(sp, true), GarrisonConfig.CAMP_MAX_RADIUS.get());
        }));
        add("step beside", 20, () -> command(mc, String.format(Locale.ROOT, "tp @s %d %d %d", base.getX() + 2, base.getY(), base.getZ())));
        add("look out east", 40, () -> aim(mc, new Vec3(base.getX() + 0.5 + GarrisonConfig.CAMP_MAX_RADIUS.get(), base.getY() - 0.5, base.getZ() + 0.5)));
        MountedShots.snap(mc, "mnt2_03_beside");
        add("tp up", 20, () -> command(mc, String.format(Locale.ROOT, "tp @s %d %d %d", base.getX() - 3, base.getY() + 18, base.getZ())));
        add("look down at the ring", 40, () -> aim(mc, new Vec3(base.getX() + 0.5 + GarrisonConfig.CAMP_MAX_RADIUS.get() * 0.6, base.getY() - 0.5, base.getZ() + 0.5)));
        MountedShots.snap(mc, "mnt2_03_above");
        add("clear camp", 5, () -> onServer(mc, server -> LOG.info(P + "item 3 break -> {}", CampService.breakCamp(server.getPlayerList().getPlayer(mc.player.getUUID())))));
        MountedShots.scroll(mc, false);
    }

    // follower: log distance and speed every 10 ticks
    private static final java.util.concurrent.atomic.AtomicReference<Vec3> last = new java.util.concurrent.atomic.AtomicReference<>();

    private static void track(Minecraft mc, String phase, int times) {
        for (int i = 0; i < times; i++) {
            add("track " + phase, 10, () -> {
                Entity g = MountedShots.client(mc, "r");
                if (g == null) return;
                Vec3 prev = last.getAndSet(g.position());
                double speed = prev == null ? 0 : g.position().distanceTo(prev) * 2;
                LOG.info(P + "item 4 {} dist={} guardSpeed={}b/s playerSprint={} guardVehicle={}", phase, String.format(Locale.ROOT, "%.1f", mc.player.distanceTo(g)),
                        String.format(Locale.ROOT, "%.1f", speed), mc.player.isSprinting(), g.getVehicle() != null || g instanceof Guard gg && gg.getVehicle() != null);
            });
        }
    }

    private static void item4(Minecraft mc) {
        cmd(mc, "gamemode creative", 10);
        add("tp start", 20, () -> command(mc, String.format(Locale.ROOT, "tp @s %d %d %d -90 0", base.getX() - 8, base.getY(), base.getZ() + 40)));
        MountedShots.rider(mc, "r", "own", () -> new BlockPos(base.getX() - 14, base.getY(), base.getZ() + 40), -90, false);
        add("follow", 40, () -> onServer(mc, server -> {
            var sp = server.getPlayerList().getPlayer(mc.player.getUUID());
            Guard g = (Guard) server.overworld().getEntity(MountedShots.ids.get("r"));
            LOG.info(P + "item 4 follow -> {} vehicle {}", GuardOrders.follow(sp, g), g.getVehicle());
        }));
        add("walk", 20, () -> {
            last.set(null);
            mc.options.keyUp.setDown(true);
        });
        track(mc, "walk", 12);
        add("sprint", 0, () -> mc.options.keySprint.setDown(true));
        track(mc, "sprint", 12);
        add("turn round, move backwards", 0, () -> {
            mc.options.keySprint.setDown(false);
            mc.options.keyUp.setDown(false);
            mc.options.keyDown.setDown(true);
            mc.player.setYRot(90);
        });
        track(mc, "backwards", 2);
        MountedShots.snap(mc, "mnt2_04_follower");
        add("stop", 5, () -> mc.options.keyDown.setDown(false));
        track(mc, "stopped", 3);
        MountedShots.reset(mc);
    }

    private static void item10(Minecraft mc) {
        cmd(mc, "difficulty normal", 10);
        cmd(mc, "gamemode spectator", 10);
        add("tp field", 20, () -> command(mc, String.format(Locale.ROOT, "tp @s %d %d %d", base.getX() + 400, base.getY() + 4, base.getZ() + 400)));
        add("settle field", 60, () -> {});
        add("remember origin", 0, () -> origin = new BlockPos(base.getX() + 400, base.getY(), base.getZ() + 400));
        // lane A: mounted spear guard, ally, zombie. Lane B: foot spear guard, ally, zombie. Lane C: shielded mounted guard and a skeleton.
        add("stage", 10, () -> sv(mc, l -> {
            MountedShots.reset(mc);
        }));
        MountedShots.rider(mc, "a", "own", () -> origin.offset(-12, 0, 0), -90, true);
        MountedShots.foot(mc, "aAlly", "own", () -> origin.offset(0, 0, 0), true);
        MountedShots.foot(mc, "b", "own", () -> origin.offset(-8, 0, 12), true);
        MountedShots.foot(mc, "bAlly", "own", () -> origin.offset(-1, 0, 12), true);
        MountedShots.rider(mc, "c", "own", () -> origin.offset(-14, 0, 24), -90, true);
        add("gear + enemies", 20, () -> sv(mc, l -> {
            gear(l, "a", new ItemStack(Items.IRON_SPEAR), ItemStack.EMPTY);
            gear(l, "b", new ItemStack(Items.IRON_SPEAR), ItemStack.EMPTY);
            gear(l, "c", new ItemStack(Items.IRON_SWORD), new ItemStack(Items.SHIELD));
            enemy(l, EntityTypes.ZOMBIE.create(l, EntitySpawnReason.COMMAND), origin.offset(10, 0, 0));
            enemy(l, EntityTypes.ZOMBIE.create(l, EntitySpawnReason.COMMAND), origin.offset(8, 0, 12));
            var sk = EntityTypes.SKELETON.create(l, EntitySpawnReason.COMMAND);
            sk.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
            enemy(l, sk, origin.offset(12, 0, 24));
        }));
        tpFace(mc, () -> Vec3.atBottomCenterOf(origin).add(-2, 14, 12), () -> Vec3.atBottomCenterOf(origin).add(2, 0, 12), 20);
        MountedShots.snap(mc, "mnt2_10_staged");
        add("go", 0, () -> sv(mc, l -> {
            for (Entity e : l.getEntities((Entity) null, new AABB(origin).inflate(60, 10, 60), e -> e instanceof Guard || e instanceof AbstractHorse)) {
                if (e instanceof Guard g && g.getUUID().equals(MountedShots.ids.get("aAlly")) || e instanceof Guard g2 && g2.getUUID().equals(MountedShots.ids.get("bAlly"))) continue;
                ((Mob) e).setNoAi(false);
            }
            for (Entity e : l.getEntities((Entity) null, new AABB(origin).inflate(60, 10, 60), e -> e.getType() == EntityTypes.ZOMBIE || e.getType() == EntityTypes.SKELETON))
                ((Mob) e).setNoAi(false);
        }));
        for (int i = 0; i < 6; i++) add("watch " + i, 10, () -> sv(mc, l -> fightState(l)));
        MountedShots.snap(mc, "mnt2_10_fight1");
        add("watch more", 10, () -> sv(mc, l -> fightState(l)));
        MountedShots.snap(mc, "mnt2_10_fight2");
        for (int i = 0; i < 8; i++) add("watch late " + i, 20, () -> sv(mc, l -> fightState(l)));
        MountedShots.snap(mc, "mnt2_10_fight3");
        MountedShots.check(mc, "10", () -> allyFine("aAlly") && allyFine("bAlly"), () -> "aAlly=" + allyHealth("aAlly") + " bAlly=" + allyHealth("bAlly"));
        add("rest", 0, () -> {});
    }

    private static BlockPos origin = BlockPos.ZERO;
    private static final java.util.concurrent.ConcurrentHashMap<String, Float> allyMin = new java.util.concurrent.ConcurrentHashMap<>();

    private static boolean allyFine(String key) {
        Float min = allyMin.get(key);
        return min != null && min >= 20f - 0.01f;
    }

    private static String allyHealth(String key) {
        return "min " + allyMin.get(key);
    }

    private static void gear(ServerLevel l, String key, ItemStack main, ItemStack off) {
        Guard g = (Guard) l.getEntity(MountedShots.ids.get(key));
        g.setItemSlot(EquipmentSlot.MAINHAND, main);
        g.setItemSlot(EquipmentSlot.OFFHAND, off);
    }

    private static void enemy(ServerLevel l, Mob m, BlockPos p) {
        m.snapTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 90, 0);
        m.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        m.setPersistenceRequired();
        m.setNoAi(true);
        l.addFreshEntity(m);
    }

    private static void fightState(ServerLevel l) {
        StringBuilder sb = new StringBuilder();
        for (Entity e : l.getEntities((Entity) null, new AABB(origin).inflate(60, 10, 60), e -> e instanceof Mob)) {
            Mob m = (Mob) e;
            String who = "?";
            for (var en : MountedShots.ids.entrySet()) if (en.getValue().equals(m.getUUID())) who = en.getKey();
            if (m instanceof Guard g && (who.endsWith("Ally"))) allyMin.merge(who, g.getHealth(), Math::min);
            sb.append(who).append(' ').append(BuiltInRegistries.ENTITY_TYPE.getKey(m.getType()).getPath()).append(" x=").append(String.format(Locale.ROOT, "%.1f", m.getX() - origin.getX()))
                    .append(" hp=").append(String.format(Locale.ROOT, "%.1f", m.getHealth())).append(" tgt=").append(m.getTarget() == null ? "-" : BuiltInRegistries.ENTITY_TYPE.getKey(m.getTarget().getType()).getPath()).append("; ");
        }
        LOG.info(P + "item 10 state {}", sb);
    }

    private static void item18(Minecraft mc) {
        cmd(mc, "difficulty peaceful", 10);
        add("tp grid", 20, () -> command(mc, "tp @s 60 -40 -14"));
        add("settle grid", 120, () -> {});
        devGrid(mc, "garrisondev grid");
        add("census run 1", 10, () -> sv(mc, l -> LOG.info(P + "item 18 run 1 census {}", census(l, new AABB(-8, -62, -8, 150, -20, 130)))));
        tpFace(mc, () -> new Vec3(53 + 8, -40, -20), () -> new Vec3(53 + 8, -58, 8), 30);
        MountedShots.snap(mc, "mnt2_18_stable_run1");
        devGrid(mc, "garrisondev grid");
        add("census run 2", 10, () -> sv(mc, l -> LOG.info(P + "item 18 run 2 census {}", census(l, new AABB(-8, -62, -8, 150, -20, 130)))));
        tpFace(mc, () -> new Vec3(53 + 8, -40, -20), () -> new Vec3(53 + 8, -58, 8), 30);
        MountedShots.snap(mc, "mnt2_18_stable_run2");
        tpFace(mc, () -> new Vec3(53 + 80 + 8, -40, -20), () -> new Vec3(133 + 8, -58, 8), 30);
        MountedShots.snap(mc, "mnt2_18_edit");
        tpFace(mc, () -> new Vec3(40, 30, -40), () -> new Vec3(40, -60, 10), 30);
        MountedShots.snap(mc, "mnt2_18_overview");
    }
}
