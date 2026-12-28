package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.ai.RetreatState;
import io.github.linusx1402.garrison.ai.Seats;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.store.GuardStore;
import java.util.Optional;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Badly hurt guards on a camel with two riders (Round 2, A): the front one takes the camel away, the back one heals on the seat. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class CamelRetreatGameTests {
    private CamelRetreatGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        GameTestArena.register(event, "hurt_driver_takes_camel_away", 400, CamelRetreatGameTests::driverFlees);
        GameTestArena.register(event, "hurt_gunner_heals_on_seat_driver_unaffected", 700, CamelRetreatGameTests::gunnerHeals);
        GameTestArena.register(event, "hurt_gunner_gives_up_and_fights_back", 900, CamelRetreatGameTests::gunnerGivesUp);
        GameTestArena.register(event, "ranged_gunner_does_not_steer_away", 300, CamelRetreatGameTests::rangedGunnerStays);
    }

    private record Pair(Camel camel, Guard driver, Guard gunner) {}

    /** A camel with two guards that both have their AI; the driver's AI steers. */
    private static Pair pair(GameTestArena a, ItemStack driverWeapon, ItemStack gunnerWeapon) {
        Camel camel = a.spawn(EntityTypes.CAMEL, a.at(0, 0), c -> {
            c.setTamed(true);
            c.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        });
        Guard driver = a.guard(a.at(0, 0), GuardDuty.UNASSIGNED);
        Guard gunner = a.guard(a.at(0, 0), GuardDuty.UNASSIGNED);
        driver.setItemSlot(EquipmentSlot.MAINHAND, driverWeapon);
        gunner.setItemSlot(EquipmentSlot.MAINHAND, gunnerWeapon);
        MountLink link = MountLink.EMPTY.withHorse(Optional.of(camel.getUUID())).withWants(true);
        driver.setData(ModAttachments.MOUNT, link);
        gunner.setData(ModAttachments.MOUNT, link.withGunner(true));
        a.check(driver.startRiding(camel, true, true), "setup: the driver should board");
        a.check(gunner.startRiding(camel, true, true), "setup: the gunner should board");
        Mounts.ensureModifiers(driver);
        a.check(Seats.isGunner(gunner) && !Seats.isGunner(driver), "setup: the seats");
        return new Pair(camel, driver, gunner);
    }

    private static ItemStack loadedCrossbow() {
        ItemStack crossbow = new ItemStack(Items.CROSSBOW);
        crossbow.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.of(new ItemStackTemplate(Items.ARROW)));
        return crossbow;
    }

    /** A zombie that stands still and has {@code at} as its target, which makes it a threat. */
    private static Zombie foe(GameTestArena a, int x, int z, Guard at) {
        return a.spawn(EntityTypes.ZOMBIE, a.at(x, z), zombie -> {
            zombie.setNoAi(true);
            zombie.setTarget(at);
        });
    }

    private static void driverFlees(GameTestArena a) {
        Pair p = pair(a, new ItemStack(Items.IRON_SWORD), loadedCrossbow());
        p.driver().setHealth(p.driver().getMaxHealth() * 0.2F);
        Zombie zombie = foe(a, 0, 6, p.driver());
        Vec3 start = p.camel().position();
        a.helper.startSequence().thenExecuteAfter(2, () -> p.driver().setTarget(zombie)).thenWaitUntil(() -> {
            a.check(RetreatState.isRetreating(p.driver()), "the badly hurt driver retreats");
            a.check(p.camel().position().distanceTo(start) > 3.0, "the camel took it away, moved " + p.camel().position().distanceTo(start));
            a.check(p.driver().getVehicle() == p.camel() && p.gunner().getVehicle() == p.camel(), "both ride along");
            a.check(!RetreatState.isSeatedHealing(p.gunner()) && !RetreatState.isRetreating(p.gunner()), "the healthy gunner is no retreater");
        }).thenExecute(a::succeed);
    }

    private static void gunnerHeals(GameTestArena a) {
        Pair p = pair(a, new ItemStack(Items.IRON_SWORD), loadedCrossbow());
        p.driver().setNoAi(true); // else it would ride off to the zombie
        p.gunner().setHealth(p.gunner().getMaxHealth() * 0.2F);
        GuardStore.of(p.gunner()).insert(new ItemStack(Items.COOKED_BEEF, 4));
        Zombie zombie = foe(a, 0, 6, p.gunner());
        float before = p.gunner().getHealth();
        Vec3 start = p.camel().position();
        boolean[] began = {false};
        a.helper.startSequence().thenExecuteAfter(2, () -> p.gunner().setTarget(zombie)).thenExecuteAfter(10, () -> {
            a.check(RetreatState.isSeatedHealing(p.gunner()), "the hurt gunner sits out its wounds");
            a.check(p.gunner().getTarget() == null, "it has no target");
            a.check(!RetreatState.isRetreating(p.gunner()), "it is no runner");
            a.check(!RetreatState.isRetreating(p.driver()) && !RetreatState.isSeatedHealing(p.driver()), "the driver is unaffected");
            began[0] = true;
        }).thenWaitUntil(() -> {
            a.check(began[0] && p.gunner().getHealth() > before, "it healed on the seat (eating)");
            a.check(p.gunner().getVehicle() == p.camel() && Seats.isGunner(p.gunner()), "it stayed seated, behind");
            a.check(p.camel().getFirstPassenger() == p.driver(), "the driver still steers");
            a.check(p.camel().position().distanceTo(start) < 1.5, "the camel stayed, moved " + p.camel().position().distanceTo(start));
        }).thenWaitUntil(() -> a.check(!RetreatState.isSeatedHealing(p.gunner()), "recovered, it fights again"))
                .thenExecute(a::succeed);
    }

    /** An enemy that stays close for the whole give-up time: the hurt gunner fights again, from its seat, and does not sit out at once. */
    private static void gunnerGivesUp(GameTestArena a) {
        Pair p = pair(a, new ItemStack(Items.IRON_SWORD), loadedCrossbow());
        p.driver().setNoAi(true);
        // Stands for the hits it keeps taking: left alone, a guard regenerates to the return limit within the 30 seconds.
        float hurt = p.gunner().getMaxHealth() * 0.2F;
        p.gunner().setHealth(hurt);
        a.helper.onEachTick(() -> p.gunner().setHealth(hurt));
        Zombie zombie = foe(a, 0, 6, p.gunner());
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET)); // no burning in the sun
        a.helper.startSequence().thenExecuteAfter(2, () -> p.gunner().setTarget(zombie)).thenExecuteAfter(60, () -> {
            a.check(RetreatState.isSeatedHealing(p.gunner()), "before the limit it sits out its wounds");
            a.check(p.gunner().getTarget() == null, "without a target");
        }).thenWaitUntil(() -> {
            a.check(!RetreatState.isSeatedHealing(p.gunner()), "after the limit it gave up");
            a.check(p.gunner().getTarget() == zombie, "and fights the enemy, target " + p.gunner().getTarget());
            a.check(Seats.isGunner(p.gunner()) && p.gunner().getVehicle() == p.camel(), "from its seat");
        }).thenExecute(a::succeed);
    }

    private static void rangedGunnerStays(GameTestArena a) {
        Pair p = pair(a, new ItemStack(Items.IRON_SWORD), loadedCrossbow());
        p.driver().setNoAi(true);
        // Far too close for a ranged rider on a horse, which would ride off to keep its distance.
        Zombie zombie = a.spawn(EntityTypes.ZOMBIE, a.at(0, 3), z -> z.setNoAi(true));
        Vec3 start = p.camel().position();
        long begin = a.level.getGameTime();
        a.helper.startSequence().thenExecuteAfter(2, () -> p.gunner().setTarget(zombie)).thenWaitUntil(() -> {
            a.check(p.camel().position().distanceTo(start) < 1.0, "the camel moved " + p.camel().position().distanceTo(start));
            a.check(p.gunner().getVehicle() == p.camel() && p.camel().getFirstPassenger() == p.driver(), "seats unchanged");
            a.helper.assertTrue(a.level.getGameTime() - begin >= 200, "200 ticks");
        }).thenExecute(a::succeed);
    }
}
