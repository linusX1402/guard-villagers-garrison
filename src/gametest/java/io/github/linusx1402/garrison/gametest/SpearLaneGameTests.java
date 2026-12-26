package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.GuardSpearGoal;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Spear clear lane and no ally damage: a mounted guard's charge goal does not start with an ally in the lane, and a guard's stab spares
 * allies (no damage, knockback or unseat) while enemies and their riders are still hit. Also proves the stab mixin loads.
 */
// Dedicated-server dist only, like the other game tests.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class SpearLaneGameTests {
    private SpearLaneGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "spear_lane_blocked_by_ally", SpearLaneGameTests::laneBlocked);
        register(event, "spear_stab_spares_allies", SpearLaneGameTests::stabSparesAllies);
        register(event, "spear_lane_mounted_target", SpearLaneGameTests::laneMountedTarget);
        register(event, "spear_stab_hits_enemies", SpearLaneGameTests::stabHitsEnemies);
    }

    private static void register(RegisterGameTestsEvent event, String name, Consumer<GameTestHelper> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(event.registerEnvironment(id), Identifier.withDefaultNamespace("empty"), 100, 1, true), body));
    }

    private static Guard spearGuard(GameTestHelper helper, int x, int z) {
        Guard guard = helper.spawn(GuardEntityType.GUARD.get(), new BlockPos(x, 1, z));
        guard.setPersistenceRequired();
        guard.setNoAi(true);
        guard.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SPEAR));
        return guard;
    }

    private static <T extends Mob> T still(GameTestHelper helper, net.minecraft.world.entity.EntityType<T> type, int x, int z) {
        T mob = helper.spawn(type, new BlockPos(x, 1, z));
        mob.setPersistenceRequired();
        mob.setNoAi(true);
        return mob;
    }

    private static GuardSpearGoal goal(Guard guard) {
        return new GuardSpearGoal(guard, 1.0, 1.0, 10.0F, 2.0F);
    }

    /** A spear guard in the saddle: the lane check is for mounted guards, a guard on foot fights around the charge instead. */
    private static Guard mountedSpearGuard(GameTestHelper helper, int x, int z) {
        Guard guard = spearGuard(helper, x, z);
        Horse horse = still(helper, EntityTypes.HORSE, x, z);
        helper.assertTrue(guard.startRiding(horse, true, false), "guard should mount the horse");
        horse.positionRider(guard);
        return guard;
    }

    private static void laneBlocked(GameTestHelper helper) {
        Guard guard = mountedSpearGuard(helper, 1, 4);
        Zombie zombie = still(helper, EntityTypes.ZOMBIE, 8, 4);
        guard.setTarget(zombie);
        // A fresh goal per check: the lane result is cached for two ticks.
        helper.assertTrue(goal(guard).canUse(), "clear lane: the charge should start");

        Villager villager = still(helper, EntityTypes.VILLAGER, 4, 4);
        helper.assertTrue(!goal(guard).canUse(), "villager in the lane: the charge should not start");

        villager.discard();
        helper.assertTrue(goal(guard).canUse(), "lane clear again: the charge should start");

        // An ally beside the lane does not block.
        Villager aside = still(helper, EntityTypes.VILLAGER, 4, 7);
        helper.assertTrue(goal(guard).canUse(), "villager beside the lane should not block");
        aside.discard();
        helper.succeed();
    }

    private static void laneMountedTarget(GameTestHelper helper) {
        Guard guard = mountedSpearGuard(helper, 1, 4);
        Zombie zombie = still(helper, EntityTypes.ZOMBIE, 8, 4);
        Horse mount = still(helper, EntityTypes.HORSE, 8, 4);
        ServerPlayer owner = helper.makeMockServerPlayerInLevel();
        mount.setTamed(true);
        mount.setOwner(owner);
        helper.assertTrue(zombie.startRiding(mount, true, false), "zombie should mount the horse");
        guard.setTarget(zombie);
        helper.assertTrue(goal(guard).canUse(), "the target's own tamed horse must not block the lane");
        helper.succeed();
    }

    private static void stabSparesAllies(GameTestHelper helper) {
        Guard guard = spearGuard(helper, 1, 1);
        Zombie enemy = still(helper, EntityTypes.ZOMBIE, 8, 8);
        guard.setTarget(enemy);

        Villager villager = still(helper, EntityTypes.VILLAGER, 2, 1);
        Guard other = spearGuard(helper, 3, 1);
        var golem = still(helper, EntityTypes.IRON_GOLEM, 4, 1);
        Horse horse = still(helper, EntityTypes.HORSE, 5, 1);
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        horse.setTamed(true);
        horse.setOwner(player);
        // A mock player has no connection, so it cannot be mounted: an ally rides a second horse instead.
        Horse ridden = still(helper, EntityTypes.HORSE, 6, 1);
        Villager rider = still(helper, EntityTypes.VILLAGER, 6, 1);
        helper.assertTrue(rider.startRiding(ridden, true, false), "villager should mount the horse");

        for (LivingEntity victim : new LivingEntity[] {villager, other, golem, horse, player, ridden, rider}) {
            float health = victim.getHealth();
            net.minecraft.world.phys.Vec3 motion = victim.getDeltaMovement();
            Entity vehicle = victim.getVehicle();
            boolean stabbed = guard.stabAttack(EquipmentSlot.MAINHAND, victim, 8f, true, true, true);
            String name = victim.getType().toShortString();
            helper.assertTrue(!stabbed, "stab on ally " + name + " should return false");
            helper.assertTrue(victim.getHealth() == health, "stab damaged ally " + name);
            helper.assertTrue(victim.getDeltaMovement().equals(motion), "stab knocked back ally " + name);
            helper.assertTrue(victim.getVehicle() == vehicle, "stab unseated ally " + name);
        }
        // The rider of the second horse is still in the saddle after the stab on the horse.
        helper.assertTrue(rider.getVehicle() == ridden, "the stab on the horse unseated its rider");

        // Second line: spear damage through the event path is cancelled too.
        ItemStack spear = guard.getMainHandItem();
        float h = villager.getHealth();
        DamageSource source = spear.getDamageSource(guard);
        villager.hurtServer(helper.getLevel(), source, 8f);
        helper.assertTrue(villager.getHealth() == h, "spear damage from a guard hurt a villager");
        helper.succeed();
    }

    private static void stabHitsEnemies(GameTestHelper helper) {
        Guard guard = spearGuard(helper, 1, 1);
        Zombie zombie = still(helper, EntityTypes.ZOMBIE, 2, 1);
        Horse mount = still(helper, EntityTypes.HORSE, 2, 1);
        helper.assertTrue(zombie.startRiding(mount, true, false), "zombie should mount the horse");
        guard.setTarget(zombie);

        float health = zombie.getHealth();
        boolean stabbed = guard.stabAttack(EquipmentSlot.MAINHAND, zombie, 8f, true, true, true);
        helper.assertTrue(stabbed, "stab on an enemy should land");
        helper.assertTrue(zombie.getHealth() < health, "stab on an enemy should deal damage");
        helper.assertTrue(zombie.getVehicle() == null, "stab on an enemy rider should unseat it");
        helper.succeed();
    }
}
