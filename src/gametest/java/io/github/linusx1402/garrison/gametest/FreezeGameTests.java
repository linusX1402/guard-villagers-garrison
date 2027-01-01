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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** A guard hit by an enemy other than its target keeps acting: never a long stretch with an enemy in reach and nothing done. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class FreezeGameTests {
    private static final int Z = -540_000;
    /** The longest allowed stretch of ticks with an enemy in reach and no attack, block, draw or move. */
    private static final int MAX_IDLE = 10;
    /** The longest allowed stretch without any target while enemies stand around the guard (a hit must not take the target away). */
    private static final int MAX_NO_TARGET = 5;
    private static int slot;

    private FreezeGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        reg(event, "freeze_sword_guard_among_zombies", () -> new ItemStack(Items.IRON_SWORD), () -> null);
        reg(event, "freeze_shield_guard_among_zombies", () -> new ItemStack(Items.IRON_SWORD), () -> new ItemStack(Items.SHIELD));
        reg(event, "freeze_spear_guard_among_zombies", () -> new ItemStack(Items.IRON_SPEAR), () -> null);
        reg(event, "freeze_bow_guard_among_zombies", () -> new ItemStack(Items.BOW), () -> new ItemStack(Items.ARROW, 64));
        reg(event, "freeze_crossbow_guard_among_zombies", () -> new ItemStack(Items.CROSSBOW), () -> new ItemStack(Items.ARROW, 64));
    }

    private static void reg(RegisterGameTestsEvent event, String name, java.util.function.Supplier<ItemStack> main, java.util.function.Supplier<ItemStack> off) {
        M3aArena.register(event, name, 260, -2_000 * slot++, Z, a -> run(a, main.get(), off.get()));
    }

    private static void run(M3aArena a, ItemStack main, ItemStack off) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        guard.setItemSlot(EquipmentSlot.MAINHAND, main);
        if (off != null) guard.setItemSlot(EquipmentSlot.OFFHAND, off);
        guard.getAttribute(Attributes.MAX_HEALTH).setBaseValue(2000);
        guard.setHealth(2000);
        List<Zombie> zombies = new ArrayList<>();
        int[][] at = {{2, 0}, {-2, 0}, {0, 2}, {0, -2}};
        for (int[] p : at) {
            Zombie z = EntityTypes.ZOMBIE.create(a.level, EntitySpawnReason.COMMAND);
            BlockPos g = a.ground(p[0], p[1]);
            z.setPos(g.getX() + 0.5, g.getY(), g.getZ() + 0.5);
            z.setPersistenceRequired();
            z.setNoAi(true);
            z.getAttribute(Attributes.MAX_HEALTH).setBaseValue(2000);
            z.setHealth(2000);
            a.level.addFreshEntity(z);
            a.track(z);
            zombies.add(z);
        }
        a.later(2, () -> guard.setTarget(zombies.get(0)));
        for (int t = 30; t <= 220; t += 12) {
            int who = (t / 12) % zombies.size();
            a.later(t, () -> guard.hurtServer(a.level, a.level.damageSources().mobAttack(zombies.get(who)), 1f));
        }
        int[] idle = {0, 0};
        int[] blind = {0, 0};
        int[] nullTarget = {0, 0};
        float[] lastHp = {8000F};
        double[] last = {guard.getX(), guard.getZ()};
        StringBuilder log = new StringBuilder();
        for (int t = 20; t <= 230; t++) {
            int tick = t;
            a.later(t, () -> {
                double moved = Math.hypot(guard.getX() - last[0], guard.getZ() - last[1]);
                last[0] = guard.getX();
                last[1] = guard.getZ();
                boolean reach = zombies.stream().anyMatch(z -> z.isAlive() && guard.distanceTo(z) <= 2.8);
                guard.setHealth(guard.getMaxHealth());
                float hp = (float) zombies.stream().mapToDouble(LivingEntity::getHealth).sum();
                boolean hurt = hp < lastHp[0] - 0.01F;
                lastHp[0] = hp;
                boolean acts = hurt || guard.isBlocking() || guard.isUsingItem() || moved > 0.02;
                LivingEntity target = guard.getTarget();
                if (reach && !acts) {
                    idle[0]++;
                    idle[1] = Math.max(idle[1], idle[0]);
                } else {
                    idle[0] = 0;
                }
                if (reach && !acts && target == null) {
                    blind[0]++;
                    blind[1] = Math.max(blind[1], blind[0]);
                } else {
                    blind[0] = 0;
                }
                if (target == null) {
                    nullTarget[0]++;
                    nullTarget[1] = Math.max(nullTarget[1], nullTarget[0]);
                } else {
                    nullTarget[0] = 0;
                }
                if (idle[0] > 0 || target == null) {
                    log.append("t").append(tick).append(" target=").append(target == null ? "null" : target.getId())
                            .append(" hurtTs=").append(guard.tickCount - guard.getLastHurtByMobTimestamp()).append(" reach=").append(reach).append(" acts=").append(acts).append(" goals=").append(guard.goalSelector.getAvailableGoals().stream().filter(w -> w.isRunning())
                                    .map(w -> w.getGoal().getClass().getSimpleName()).toList()).append('\n');
                }
            });
        }
        a.later(235, () -> {
            a.check(idle[1] <= MAX_IDLE && blind[1] <= 3 && nullTarget[1] <= MAX_NO_TARGET, "the guard stood idle " + idle[1] + " (without a target " + blind[1] + ")" + " ticks with an enemy in reach (null target up to " + nullTarget[1] + ")\n" + log.substring(0, Math.min(400, log.length())));
            a.finish();
        });
    }
}
