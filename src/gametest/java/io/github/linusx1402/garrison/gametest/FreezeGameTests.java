package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.GuardDuty;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** A guard among several enemies never pushes on towards a target it cannot reach while another enemy hits it from close by. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class FreezeGameTests {
    private static final int Z = -540_000;
    /** The guard looks every 4 ticks; a little room for the hit itself. */
    private static final int MAX_IGNORED = 8;

    private FreezeGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "freeze_hitter_in_the_way_is_fought", 200, 0, Z, FreezeGameTests::hitterInTheWay);
        M3aArena.register(event, "freeze_sword_guard_among_zombies", 700, -2_000, Z, a -> crowd(a, Items.IRON_SWORD, Items.AIR));
        M3aArena.register(event, "freeze_shield_guard_among_zombies", 700, -4_000, Z, a -> crowd(a, Items.IRON_SWORD, Items.SHIELD));
        M3aArena.register(event, "freeze_axe_guard_among_zombies", 700, -6_000, Z, a -> crowd(a, Items.IRON_AXE, Items.AIR));
    }

    private static Guard guard(M3aArena a, Item main, Item off) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(main));
        guard.setItemSlot(EquipmentSlot.OFFHAND, off == Items.AIR ? ItemStack.EMPTY : new ItemStack(off));
        return guard;
    }

    private static Zombie zombie(M3aArena a, int x, int z, boolean noAi) {
        Zombie zombie = EntityTypes.ZOMBIE.create(a.level, EntitySpawnReason.COMMAND);
        BlockPos g = a.ground(x, z);
        zombie.setPos(g.getX() + 0.5, g.getY(), g.getZ() + 0.5);
        zombie.setPersistenceRequired();
        zombie.setNoAi(noAi);
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.LEATHER_HELMET));
        zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        zombie.setHealth(1000);
        a.level.addFreshEntity(zombie);
        a.track(zombie);
        return zombie;
    }

    /** The target stands 4 blocks away, another zombie right in front of the guard hits it: that one is fought at once. */
    private static void hitterInTheWay(M3aArena a) {
        Guard guard = guard(a, Items.IRON_SWORD, Items.AIR);
        Zombie target = zombie(a, 4, 0, true);
        Zombie near = zombie(a, 1, 0, true);
        a.later(2, () -> guard.setTarget(target));
        a.later(4, () -> {
            guard.setTarget(target);
            a.check(guard.getTarget() == target, "the guard goes for the far zombie first");
            guard.hurtServer(a.level, a.level.damageSources().mobAttack(near), 1);
        });
        a.later(4 + MAX_IGNORED, () -> {
            a.check(guard.getTarget() == near, "the guard fights the one that hit it, not " + guard.getTarget());
            a.finish();
        });
    }

    /** Four zombies fight the guard for 30 seconds. */
    private static void crowd(M3aArena a, Item main, Item off) {
        // The fight wanders: outside the loaded chunks nobody would move.
        for (int x = -48; x <= 48; x += 16) for (int z = -48; z <= 48; z += 16) if (x != 0 || z != 0) a.force(a.ground(x, z));
        a.forceThen(a.ground(0, 0), () -> fight(a, main, off));
    }

    private static void fight(M3aArena a, Item main, Item off) {
        Guard guard = guard(a, main, off);
        List<Zombie> zombies = new ArrayList<>();
        for (int[] p : new int[][] {{6, 0}, {-6, 1}, {1, 7}, {0, -6}}) {
            Zombie z = zombie(a, p[0], p[1], false);
            z.setTarget(guard);
            zombies.add(z);
        }
        int[] lastTick = {-1};
        int[] ignored = {0, 0};
        for (int t = 10; t <= 600; t++) {
            a.later(t, () -> {
                guard.setHealth(guard.getMaxHealth());
                LivingEntity target = guard.getTarget();
                LivingEntity hitter = guard.getLastHurtByMob();
                boolean hitterReached = hitter != null && guard.tickCount - guard.getLastHurtByMobTimestamp() <= 40
                        && guard.isWithinMeleeAttackRange(hitter) && guard.hasLineOfSight(hitter);
                boolean ignores = hitterReached && (target == null || !guard.isWithinMeleeAttackRange(target));
                a.check(guard.tickCount != lastTick[0], "the guard is in a loaded chunk");
                lastTick[0] = guard.tickCount;
                ignored[0] = ignores ? ignored[0] + 1 : 0;
                ignored[1] = Math.max(ignored[1], ignored[0]);
            });
        }
        a.later(605, () -> {
            a.check(ignored[1] <= MAX_IGNORED, "the guard ignored the zombie that hit it for " + ignored[1] + " ticks");
            a.finish();
        });
    }
}
