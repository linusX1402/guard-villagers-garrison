package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.store.GuardStore;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.entity.projectile.arrow.SpectralArrow;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

import java.util.ArrayList;
import java.util.List;

/** Bow and crossbow guards shoot tipped arrows from the pouch before the endless plain arrow. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class StoreArrowsGameTests {
    private static final int Z = -260_000;

    private StoreArrowsGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "store_arrows_bow_uses_tipped_first", 200, -260_000, Z, StoreArrowsGameTests::bowTippedFirst);
        M3aArena.register(event, "store_arrows_crossbow_loads_tipped", 300, -262_000, Z, StoreArrowsGameTests::crossbowLoads);
        M3aArena.register(event, "store_arrows_empty_store_unchanged", 200, -264_000, Z, StoreArrowsGameTests::emptyStore);
        M3aArena.register(event, "store_arrows_melee_guard_keeps_store", 200, -266_000, Z, StoreArrowsGameTests::meleeKeeps);
        M3aArena.register(event, "store_arrows_item_conservation", 200, -268_000, Z, StoreArrowsGameTests::conservation);
        M3aArena.register(event, "store_arrows_offhand_used_up", 200, -270_000, Z, StoreArrowsGameTests::offhandUsedUp);
        M3aArena.register(event, "store_arrows_multishot_uses_one", 300, -272_000, Z, StoreArrowsGameTests::multishotUsesOne);
    }

    private static Guard shooter(M3aArena a, ItemStack weapon) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, true);
        guard.setItemSlot(EquipmentSlot.MAINHAND, weapon);
        return guard;
    }

    private static Zombie target(M3aArena a, Guard guard) {
        Zombie zombie = EntityTypes.ZOMBIE.create(a.level, EntitySpawnReason.COMMAND);
        zombie.setPos(guard.getX() + 8, guard.getY(), guard.getZ());
        zombie.setNoAi(true);
        zombie.setPersistenceRequired();
        a.level.addFreshEntity(zombie);
        a.track(zombie);
        return zombie;
    }

    /** One shot; returns the arrow entity it created (the newest one near the guard). */
    private static AbstractArrow shoot(M3aArena a, Guard guard, Zombie zombie) {
        AABB box = guard.getBoundingBox().inflate(3);
        List<AbstractArrow> before = new ArrayList<>(a.level.getEntitiesOfClass(AbstractArrow.class, box));
        guard.performRangedAttack(zombie, 1.0f);
        List<AbstractArrow> after = a.level.getEntitiesOfClass(AbstractArrow.class, box);
        after.removeAll(before);
        a.check(after.size() == 1, "one shot makes exactly one arrow, got " + after.size());
        AbstractArrow arrow = after.get(0);
        a.track(arrow);
        System.out.println("[store_arrows] fired " + arrow.getClass().getSimpleName() + " pickup=" + arrow.pickup);
        return arrow;
    }

    private static boolean tipped(AbstractArrow arrow) {
        if (!(arrow instanceof Arrow)) return false;
        try {
            var method = AbstractArrow.class.getDeclaredMethod("getPickupItem");
            method.setAccessible(true);
            ItemStack stack = (ItemStack) method.invoke(arrow);
            var contents = stack.get(DataComponents.POTION_CONTENTS);
            return stack.is(Items.TIPPED_ARROW) && contents != null && contents.hasEffects();
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void bowTippedFirst(M3aArena a) {
        Guard guard = shooter(a, new ItemStack(Items.BOW));
        Zombie zombie = target(a, guard);
        GuardStore store = GuardStore.of(guard);
        store.insert(poison(2));
        store.insert(new ItemStack(Items.ARROW, 5));
        AbstractArrow one = shoot(a, guard, zombie);
        AbstractArrow two = shoot(a, guard, zombie);
        AbstractArrow three = shoot(a, guard, zombie);
        a.check(tipped(one) && tipped(two), "shots 1 and 2 are tipped");
        a.check(!tipped(three), "shot 3 is a plain arrow");
        a.check(store.find(io.github.linusx1402.garrison.store.StoreUses.TIPPED_ARROW) < 0, "no tipped arrow is left");
        int plain = 0;
        for (int i = 0; i < GuardStore.SIZE; i++) if (store.getItem(i).is(Items.ARROW)) plain += store.getItem(i).getCount();
        a.check(plain == 5, "the plain arrows in the store are untouched, have " + plain);
        a.finish();
    }

    private static void crossbowLoads(M3aArena a) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
        GuardStore store = GuardStore.of(guard);
        store.insert(poison(2));
        a.later(160, () -> {
            ItemStack crossbow = guard.getMainHandItem();
            a.check(CrossbowItem.isCharged(crossbow), "the crossbow is charged");
            var loaded = crossbow.get(DataComponents.CHARGED_PROJECTILES);
            a.check(loaded != null && loaded.contains(Items.TIPPED_ARROW), "the loaded bolt is the tipped one");
            a.check(store.getItem(0).getCount() == 1, "the store dropped by one, has " + store.getItem(0));
            a.finish();
        });
    }

    private static void emptyStore(M3aArena a) {
        Guard guard = shooter(a, new ItemStack(Items.BOW));
        Zombie zombie = target(a, guard);
        AbstractArrow arrow = shoot(a, guard, zombie);
        a.check(!tipped(arrow), "a plain arrow is shot");
        a.check(GuardStore.of(guard).isEmpty(), "the store stays empty");
        a.finish();
    }

    private static void meleeKeeps(M3aArena a) {
        Guard sword = shooter(a, new ItemStack(Items.IRON_SWORD));
        Guard shield = shooter(a, new ItemStack(Items.SHIELD));
        for (Guard g : new Guard[]{sword, shield}) {
            GuardStore.of(g).insert(poison(3));
            ItemStack got = g.getProjectile(g.getMainHandItem());
            a.check(got.isEmpty(), "no projectile for " + g.getMainHandItem());
            a.check(GuardStore.of(g).getItem(0).getCount() == 3, "the store keeps its arrows");
        }
        a.finish();
    }

    private static void offhandUsedUp(M3aArena a) {
        Guard guard = shooter(a, new ItemStack(Items.BOW));
        guard.setItemSlot(EquipmentSlot.OFFHAND, poison(2));
        Zombie zombie = target(a, guard);
        AbstractArrow one = shoot(a, guard, zombie);
        a.check(tipped(one), "shot 1 uses the off-hand arrow");
        a.check(guard.getOffhandItem().getCount() == 1, "one arrow left in the off hand, has " + guard.getOffhandItem());
        AbstractArrow two = shoot(a, guard, zombie);
        a.check(tipped(two), "shot 2 uses the last off-hand arrow");
        a.check(guard.getOffhandItem().isEmpty(), "the off hand is empty, has " + guard.getOffhandItem());
        AbstractArrow three = shoot(a, guard, zombie);
        a.check(!tipped(three), "shot 3 is a plain arrow");
        a.finish();
    }

    private static void multishotUsesOne(M3aArena a) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        ItemStack crossbow = new ItemStack(Items.CROSSBOW);
        crossbow.enchant(a.level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.MULTISHOT), 1);
        guard.setItemSlot(EquipmentSlot.MAINHAND, crossbow);
        GuardStore store = GuardStore.of(guard);
        store.insert(poison(5));
        a.later(200, () -> {
            ItemStack held = guard.getMainHandItem();
            a.check(CrossbowItem.isCharged(held), "the crossbow is charged");
            var loaded = held.get(DataComponents.CHARGED_PROJECTILES);
            a.check(loaded != null && loaded.itemCopies().count() == 3, "multishot loads three bolts");
            a.check(store.getItem(0).getCount() == 4, "one pouch arrow was used, has " + store.getItem(0));
            a.finish();
        });
    }

    private static void conservation(M3aArena a) {
        Guard guard = shooter(a, new ItemStack(Items.BOW));
        Zombie zombie = target(a, guard);
        GuardStore store = GuardStore.of(guard);
        store.insert(poison(3));
        store.insert(new ItemStack(Items.SPECTRAL_ARROW, 1));
        int before = 4;
        int shot = 0;
        for (int i = 0; i < 6; i++) {
            AbstractArrow arrow = shoot(a, guard, zombie);
            if (tipped(arrow) || arrow instanceof SpectralArrow) shot++;
        }
        int left = 0;
        for (int i = 0; i < GuardStore.SIZE; i++) {
            ItemStack s = store.getItem(i);
            if (s.is(Items.TIPPED_ARROW) || s.is(Items.SPECTRAL_ARROW)) left += s.getCount();
        }
        a.check(before == shot + left, "before " + before + " = shot " + shot + " + left " + left);
        a.check(shot == 4 && left == 0, "all four special arrows were shot, shot=" + shot);
        a.finish();
    }

    private static ItemStack poison(int count) {
        ItemStack stack = new ItemStack(Items.TIPPED_ARROW, count);
        stack.set(DataComponents.POTION_CONTENTS, new net.minecraft.world.item.alchemy.PotionContents(net.minecraft.world.item.alchemy.Potions.POISON));
        return stack;
    }
}
