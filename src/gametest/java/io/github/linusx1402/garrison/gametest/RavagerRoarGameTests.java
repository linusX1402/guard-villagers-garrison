package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.ai.RavagerEvadeGoal;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.RavagerRules;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * How many guards the roar of a stunned ravager still hits. Many cases (side, number of guards, gear, mount, walls, a pushed
 * ravager, two ravagers) run nine at a time in cells of one arena; each case forces the stun with entity event 39 while the
 * guards fight the mindless ravager, and counts every guard (or camel) that loses health until well after the roar. The full
 * run logs one line per case and per hit ("ROARM ..."), the suite test keeps a subset under a limit.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class RavagerRoarGameTests {
    private RavagerRoarGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        GameTestArena.register(event, "ravager_roar_hit_rate", 3000, a -> run(a, cases(), 0.05));
    }

    private static final float HEALTH = 400;
    private static final int SPACING = 40;
    private static final int OBSERVE = 75;

    private enum Gear { SWORD, SHIELD, SPEAR, BOW, CAMEL }

    private enum Setup { PLAIN, WALL_BEHIND, WALLED_IN, PUSHED, TWO_RAVAGERS }

    private record Spec(Gear gear, double angle, double dist) {}

    private record Case(String name, Setup setup, List<Spec> guards) {}

    private static List<Case> cases() {
        List<Case> list = new ArrayList<>();
        Gear[] gears = {Gear.SWORD, Gear.SHIELD, Gear.SPEAR, Gear.BOW};
        for (int n = 1; n <= 5; n++) {
            for (Gear g : gears) {
                List<Spec> specs = new ArrayList<>();
                for (int i = 0; i < n; i++) specs.add(new Spec(g, 30 + 360.0 * i / n + 17 * n, g == Gear.BOW ? 6 : 2 + 0.3 * (i % 3)));
                list.add(new Case(g + "x" + n, Setup.PLAIN, specs));
            }
        }
        list.add(new Case("mixed_cluster", Setup.PLAIN, List.of(new Spec(Gear.SWORD, 0, 2), new Spec(Gear.SHIELD, 20, 2.2), new Spec(Gear.SPEAR, 40, 2.5),
                new Spec(Gear.SWORD, 10, 3), new Spec(Gear.BOW, 30, 5))));
        list.add(new Case("line_behind_each_other", Setup.PLAIN, List.of(new Spec(Gear.SWORD, 90, 2), new Spec(Gear.SWORD, 90, 3.5), new Spec(Gear.SWORD, 90, 5))));
        list.add(new Case("camel_x1", Setup.PLAIN, List.of(new Spec(Gear.CAMEL, 60, 3))));
        list.add(new Case("camel_x2", Setup.PLAIN, List.of(new Spec(Gear.CAMEL, 60, 3), new Spec(Gear.CAMEL, 200, 3.5))));
        list.add(new Case("wall_behind", Setup.WALL_BEHIND, List.of(new Spec(Gear.SWORD, 0, 2), new Spec(Gear.SHIELD, 0, 2.5))));
        list.add(new Case("walled_in", Setup.WALLED_IN, List.of(new Spec(Gear.SWORD, 45, 2), new Spec(Gear.SHIELD, 225, 2))));
        list.add(new Case("pushed_x2", Setup.PUSHED, List.of(new Spec(Gear.SWORD, 0, 2), new Spec(Gear.SWORD, 180, 2))));
        list.add(new Case("pushed_shield", Setup.PUSHED, List.of(new Spec(Gear.SHIELD, 0, 3))));
        list.add(new Case("two_ravagers_x3", Setup.TWO_RAVAGERS, List.of(new Spec(Gear.SWORD, 80, 2), new Spec(Gear.SWORD, 270, 2.5), new Spec(Gear.SPEAR, 0, 3))));
        list.add(new Case("two_ravagers_shield", Setup.TWO_RAVAGERS, List.of(new Spec(Gear.SHIELD, 90, 3), new Spec(Gear.SHIELD, 0, 3))));
        return list;
    }

    /** One guard under watch: the guard and what else can be hurt with it (its mount). */
    private static final class Unit {
        final Spec spec;
        final Guard guard;
        final Camel camel;
        float lastGuard = HEALTH;
        float lastCamel;
        int hitAt = -1;
        int evadeAt = -1;
        double lastGap = -1;
        boolean lastEvading;
        final StringBuilder trace = new StringBuilder();

        Unit(Spec spec, Guard guard, Camel camel) {
            this.spec = spec;
            this.guard = guard;
            this.camel = camel;
            if (camel != null) lastCamel = camel.getMaxHealth();
        }
    }

    private static final class Run {
        final Case c;
        final BlockPos cell;
        final List<Unit> units = new ArrayList<>();
        final List<Ravager> ravagers = new ArrayList<>();
        final List<BlockPos> walls = new ArrayList<>();
        long stunTime = Long.MIN_VALUE;
        float ravagerHealth;
        /** A guard struck the ravager while it was too late to leave and no roar had come yet. */
        boolean struckLate;

        Run(Case c, BlockPos cell) {
            this.c = c;
            this.cell = cell;
        }

        boolean walled() {
            return c.setup == Setup.WALLED_IN;
        }
    }

    private static void run(GameTestArena a, List<Case> cases, double limit) {
        List<Run> all = new ArrayList<>();
        var seq = a.helper.startSequence();
        for (int start = 0; start < cases.size(); start += 9) {
            List<Run> wave = new ArrayList<>();
            for (int i = start; i < Math.min(cases.size(), start + 9); i++) {
                int cell = i - start;
                BlockPos at = a.level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, a.at((cell % 3 - 1) * SPACING, (cell / 3 - 1) * SPACING));
                wave.add(new Run(cases.get(i), at));
            }
            all.addAll(wave);
            seq = seq.thenExecute(() -> wave.forEach(r -> setup(a, r)))
                    .thenExecuteAfter(5, () -> wave.forEach(r -> stun(a, r)))
                    .thenWaitUntil(() -> {
                        wave.forEach(r -> observe(a, r));
                        a.check(wave.stream().allMatch(r -> a.level.getGameTime() - r.stunTime >= OBSERVE), "observing");
                    })
                    .thenExecute(() -> wave.forEach(r -> teardown(a, r)));
        }
        seq.thenExecute(() -> {
            int guards = 0;
            int hit = 0;
            for (Run r : all) {
                int h = 0;
                for (Unit u : r.units) if (u.hitAt >= 0) h++;
                System.out.println("ROARM case " + r.c.name + (r.walled() ? " (walled in)" : "") + " hit " + h + "/" + r.units.size());
                if (r.walled()) {
                    a.check(r.struckLate, "a walled-in guard without a shield fights on until the roar");
                    continue;
                }
                guards += r.units.size();
                hit += h;
            }
            System.out.println("ROARM TOTAL hit " + hit + "/" + guards + " = " + (100.0 * hit / Math.max(1, guards)) + "%");
            a.check(hit <= limit * guards, "guards hit by the roar: " + hit + " of " + guards + ", limit " + (limit * guards));
            a.succeed();
        });
    }

    private static void setup(GameTestArena a, Run r) {
        BlockPos c = r.cell;
        Ravager first = a.spawn(EntityTypes.RAVAGER, c, rv -> rv.setNoAi(true));
        r.ravagers.add(first);
        if (r.c.setup == Setup.TWO_RAVAGERS) r.ravagers.add(a.spawn(EntityTypes.RAVAGER, c.offset(7, 0, 0), rv -> rv.setNoAi(true)));
        if (r.c.setup == Setup.WALL_BEHIND) {
            for (int z = -4; z <= 4; z++) for (int y = 0; y < 3; y++) wall(a, r, c.offset(4, y, z));
        }
        if (r.c.setup == Setup.WALLED_IN) {
            for (int i = -3; i <= 3; i++) for (int y = 0; y < 3; y++) {
                wall(a, r, c.offset(i, y, 3));
                wall(a, r, c.offset(i, y, -3));
                wall(a, r, c.offset(3, y, i));
                wall(a, r, c.offset(-3, y, i));
            }
        }
        for (Spec s : r.c.guards) {
            double rad = Math.toRadians(s.angle);
            BlockPos pos = BlockPos.containing(c.getX() + 0.5 + Math.cos(rad) * s.dist, c.getY(), c.getZ() + 0.5 + Math.sin(rad) * s.dist);
            Guard guard = a.guard(pos, GuardDuty.UNASSIGNED);
            Camel camel = null;
            switch (s.gear) {
                case SWORD -> guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
                case SHIELD -> {
                    guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
                    guard.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
                }
                case SPEAR -> guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SPEAR));
                case BOW -> guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
                case CAMEL -> {
                    guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
                    Camel mount = a.spawn(EntityTypes.CAMEL, pos, cm -> {
                        cm.setTamed(true);
                        cm.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
                    });
                    guard.setData(ModAttachments.MOUNT, MountLink.EMPTY.withHorse(Optional.of(mount.getUUID())).withWants(true));
                    guard.startRiding(mount, true, true);
                    Mounts.ensureModifiers(guard);
                    camel = mount;
                }
            }
            guard.setTarget(nearest(r, guard));
            r.units.add(new Unit(s, guard, camel));
        }
        for (Ravager rv : r.ravagers) rv.setTarget(r.units.get(0).guard);
    }

    private static Ravager nearest(Run r, Guard g) {
        Ravager best = r.ravagers.get(0);
        for (Ravager rv : r.ravagers) if (rv.distanceToSqr(g) < best.distanceToSqr(g)) best = rv;
        return best;
    }

    private static void wall(GameTestArena a, Run r, BlockPos pos) {
        a.level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        r.walls.add(pos);
    }

    private static void stun(GameTestArena a, Run r) {
        for (Unit u : r.units) {
            u.guard.getAttribute(Attributes.MAX_HEALTH).setBaseValue(HEALTH);
            u.guard.setHealth(HEALTH);
            u.lastGuard = HEALTH;
        }
        r.stunTime = a.level.getGameTime();
        r.ravagers.get(0).handleEntityEvent((byte) 39);
    }

    private static void observe(GameTestArena a, Run r) {
        int t = (int) (a.level.getGameTime() - r.stunTime);
        if (t < 0 || t > OBSERVE + 5) return;
        if (r.c.setup == Setup.TWO_RAVAGERS && t == 15) r.ravagers.get(1).handleEntityEvent((byte) 39);
        if (r.c.setup == Setup.PUSHED && t == 12) r.ravagers.get(0).setDeltaMovement(Math.cos(0) * 0.8, 0, 0);
        Ravager rv0 = r.ravagers.get(0);
        if (t > 22 && t < 50 && rv0.getHealth() < r.ravagerHealth) r.struckLate = true;
        r.ravagerHealth = rv0.getHealth();
        for (Unit u : r.units) {
            if (u.evadeAt < 0 && RavagerEvadeGoal.isEvading(u.guard)) u.evadeAt = t;
            boolean hit = u.guard.getHealth() < u.lastGuard - 0.5 || u.camel != null && u.camel.getHealth() < u.lastCamel - 0.5;
            if (hit && u.hitAt < 0) {
                u.hitAt = t;
                double gap = RavagerRules.gap(u.guard.getX() - rv0.getX(), u.guard.getZ() - rv0.getZ(), rv0.getBbWidth() / 2, u.guard.getBbWidth() / 2);
                System.out.println("ROARM HIT case " + r.c.name + " " + u.spec.gear + " angle " + u.spec.angle + " t=" + t + " evadeAt=" + u.evadeAt
                        + " gapNow=" + String.format("%.2f", gap) + " gapBefore=" + String.format("%.2f", u.lastGap) + " evadingBefore=" + u.lastEvading + " stunned=" + rv0.getStunnedTick() + " roarTick=" + rv0.getRoarTick()
                        + " nav=" + (u.guard.getNavigation().isDone() ? "done" : "moving") + " blocking=" + u.guard.isBlocking() + " using=" + u.guard.isUsingItem()
                        + " walled=" + r.walled() + " tgt=" + (u.guard.getTarget() != null) + " trace " + u.trace);
            }
            u.lastGuard = u.guard.getHealth();
            u.lastGap = RavagerRules.gap(u.guard.getX() - rv0.getX(), u.guard.getZ() - rv0.getZ(), rv0.getBbWidth() / 2, u.guard.getBbWidth() / 2);
            u.lastEvading = RavagerEvadeGoal.isEvading(u.guard);
            if (t % 4 == 0) u.trace.append(t).append(':').append(String.format("%.1f", u.lastGap)).append(u.lastEvading ? 'E' : '-').append(u.guard.isUsingItem() ? "u" : "").append(' ');
            if (u.camel != null) u.lastCamel = u.camel.getHealth();
        }
    }

    private static void teardown(GameTestArena a, Run r) {
        r.walls.forEach(p -> a.level.setBlockAndUpdate(p, Blocks.AIR.defaultBlockState()));
        r.units.forEach(u -> {
            if (u.camel != null) u.camel.discard();
            u.guard.discard();
        });
        r.ravagers.forEach(rv -> rv.discard());
    }
}
