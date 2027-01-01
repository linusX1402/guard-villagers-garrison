package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.MainHandMeal;
import io.github.linusx1402.garrison.menu.GuardMenu;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.network.SnapshotFactory;
import io.github.linusx1402.garrison.store.GuardStore;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** A guard eats pouch food with its main hand and gets its weapon back: whole, once, whatever interrupts the meal. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class MainHandMealGameTests {
    private static final int Z = -320_000;
    private static final int MID = 15;
    private static final int DONE = 110;

    private MainHandMealGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        String[] names = {"eats_and_weapon_returns", "shield_guard_eats_with_shield_on", "interrupted_by_hit_returns_food_and_weapon",
                "bowl_goes_to_pouch", "full_pouch_leftover_drops", "saved_mid_meal_and_reloaded", "death_mid_meal_one_weapon",
                "zombie_conversion_mid_meal_one_weapon", "lightning_mid_meal", "dimension_change_mid_meal",
                "menu_main_hand_locked_while_eating", "unarmed_guard_eats", "bow_guard_shoots_after_meal",
                "shift_click_never_adds_to_the_meal", "target_ends_meal", "recruit_price_keeps_meal", "eats_slowly",
                "one_golden_apple_then_bread", "only_golden_apples_waits", "offhand_golden_apples_one_at_a_time"};
        java.util.function.Consumer<M3aArena>[] bodies = bodies();
        for (int i = 0; i < names.length; i++) {
            M3aArena.register(event, "store_meal_" + names[i], 300, -320_000 - 2_000 * i, Z, bodies[i]);
        }
    }

    @SuppressWarnings("unchecked")
    private static java.util.function.Consumer<M3aArena>[] bodies() {
        return new java.util.function.Consumer[] {
                (java.util.function.Consumer<M3aArena>) MainHandMealGameTests::eats,
                (java.util.function.Consumer<M3aArena>) MainHandMealGameTests::shieldGuard,
                (java.util.function.Consumer<M3aArena>) MainHandMealGameTests::interrupted,
                (java.util.function.Consumer<M3aArena>) MainHandMealGameTests::bowl,
                (java.util.function.Consumer<M3aArena>) MainHandMealGameTests::fullPouch,
                (java.util.function.Consumer<M3aArena>) MainHandMealGameTests::reloaded,
                (java.util.function.Consumer<M3aArena>) MainHandMealGameTests::death,
                (java.util.function.Consumer<M3aArena>) MainHandMealGameTests::zombie,
                (java.util.function.Consumer<M3aArena>) MainHandMealGameTests::lightning,
                (java.util.function.Consumer<M3aArena>) MainHandMealGameTests::dimension,
                (java.util.function.Consumer<M3aArena>) MainHandMealGameTests::menuLock,
                (java.util.function.Consumer<M3aArena>) MainHandMealGameTests::unarmed,
                (java.util.function.Consumer<M3aArena>) MainHandMealGameTests::bow,
                (java.util.function.Consumer<M3aArena>) MainHandMealGameTests::shiftClick,
                (java.util.function.Consumer<M3aArena>) MainHandMealGameTests::target,
                (java.util.function.Consumer<M3aArena>) MainHandMealGameTests::recruitPrice,
                (java.util.function.Consumer<M3aArena>) MainHandMealGameTests::slow,
                (java.util.function.Consumer<M3aArena>) MainHandMealGameTests::appleThenBread,
                (java.util.function.Consumer<M3aArena>) MainHandMealGameTests::onlyApples,
                (java.util.function.Consumer<M3aArena>) MainHandMealGameTests::offhandApples};
    }

    /** So badly hurt that no meal in the test heals it: only the food rule stops it from eating. */
    private static Guard starving(M3aArena a, ItemStack off, ItemStack pouch) {
        Guard guard = hurt(a, new ItemStack(Items.IRON_SWORD), off, pouch);
        guard.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(400);
        guard.setHealth(40);
        return guard;
    }

    /** Runs {@code then} once the guard has its first regeneration, i.e. right after the first apple. */
    private static void afterFirstApple(M3aArena a, Guard guard, Runnable then) {
        boolean[] done = {false};
        for (int t = 1; t <= 120; t++) {
            boolean last = t == 120;
            a.later(t, () -> {
                if (done[0]) return;
                if (guard.hasEffect(net.minecraft.world.effect.MobEffects.REGENERATION)) {
                    done[0] = true;
                    then.run();
                } else if (last) a.check(false, "it eats a golden apple");
            });
        }
    }

    private static void appleThenBread(M3aArena a) {
        Guard guard = starving(a, ItemStack.EMPTY, new ItemStack(Items.GOLDEN_APPLE, 8));
        GuardStore store = GuardStore.of(guard);
        store.setItem(0, new ItemStack(Items.BREAD, 16)); // first in the pouch, still eaten second
        afterFirstApple(a, guard, () -> {
            a.check(store.getItem(0).getCount() == 16, "the apple came first");
            a.later(85, () -> {
                a.check(store.getItem(1).getCount() == 7, "one apple while it works, left " + store.getItem(1).getCount());
                a.check(store.getItem(0).getCount() < 16, "bread in the meantime");
            });
            a.later(175, () -> {
                a.check(store.getItem(1).getCount() < 7, "the next apple when the regeneration ran out");
                a.finish();
            });
        });
    }

    private static void onlyApples(M3aArena a) {
        Guard guard = starving(a, ItemStack.EMPTY, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE, 8));
        GuardStore store = GuardStore.of(guard);
        afterFirstApple(a, guard, () -> {
            a.later(85, () -> {
                a.check(store.getItem(1).getCount() == 7, "it waits, left " + store.getItem(1).getCount());
                guard.setAbsorptionAmount(0);
            });
            a.later(165, () -> {
                a.check(store.getItem(1).getCount() == 6, "the next one when the absorption is used up, left " + store.getItem(1).getCount());
                a.finish();
            });
        });
    }

    /** The base mod's own goal eats from the off hand; it follows the same rule and bread from the pouch fills the gap. */
    private static void offhandApples(M3aArena a) {
        Guard guard = starving(a, new ItemStack(Items.GOLDEN_APPLE, 8), new ItemStack(Items.BREAD, 16));
        afterFirstApple(a, guard, () -> a.later(85, () -> {
            a.check(guard.getOffhandItem().getCount() == 7, "one apple while it works, left " + guard.getOffhandItem().getCount());
            a.check(GuardStore.of(guard).getItem(1).getCount() < 16, "bread in the meantime");
            a.finish();
        }));
    }

    private static ItemStack fancySword(M3aArena a) {
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        sword.enchant(a.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS), 3);
        sword.setDamageValue(7);
        sword.set(DataComponents.CUSTOM_NAME, Component.literal("Old Faithful"));
        return sword;
    }

    /** A hurt guard with a weapon, an empty or given off hand and bread in pouch slot 1. */
    private static Guard hurt(M3aArena a, ItemStack main, ItemStack off, ItemStack pouch) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        guard.setItemSlot(EquipmentSlot.MAINHAND, main);
        guard.setItemSlot(EquipmentSlot.OFFHAND, off);
        guard.setHealth(guard.getMaxHealth() - 3.0F);
        GuardStore.of(guard).setItem(1, pouch);
        return guard;
    }

    private static boolean midMeal(Guard guard, Item food) {
        return MainHandMeal.isEating(guard) && guard.isUsingItem() && guard.getMainHandItem().is(food);
    }

    /** All copies of {@code item} the guard (or its replacement) holds or dropped near it, hands and pouch included. */
    private static int count(M3aArena a, Vec3 around, Guard guard, Item item) {
        int n = 0;
        if (guard != null && guard.isAlive()) {
            if (guard.getMainHandItem().is(item)) n += guard.getMainHandItem().getCount();
            if (guard.getOffhandItem().is(item)) n += guard.getOffhandItem().getCount();
            for (int i = 0; i < GuardStore.SIZE; i++) if (GuardStore.of(guard).getItem(i).is(item)) n += GuardStore.of(guard).getItem(i).getCount();
        }
        AABB box = new AABB(around, around).inflate(10);
        for (ItemEntity e : a.level.getEntitiesOfClass(ItemEntity.class, box)) if (e.getItem().is(item)) n += e.getItem().getCount();
        for (LivingEntity e : a.level.getEntitiesOfClass(LivingEntity.class, box)) {
            if (e == guard || e instanceof Guard) continue;
            if (e.getMainHandItem().is(item)) n += e.getMainHandItem().getCount();
        }
        return n;
    }

    private static void cleanItems(M3aArena a, Vec3 around) {
        a.onRelease(() -> a.level.getEntitiesOfClass(Entity.class, new AABB(around, around).inflate(10),
                e -> e instanceof ItemEntity || e instanceof net.minecraft.world.entity.monster.zombie.ZombieVillager
                        || e instanceof net.minecraft.world.entity.monster.Witch).forEach(Entity::discard));
    }

    private static void eats(M3aArena a) {
        ItemStack sword = fancySword(a);
        Guard guard = hurt(a, sword.copy(), ItemStack.EMPTY, new ItemStack(Items.BREAD, 3));
        float before = guard.getHealth();
        a.later(MID, () -> {
            a.check(midMeal(guard, Items.BREAD), "mid meal: bread in the main hand and in use, has " + guard.getMainHandItem());
            a.check(GuardStore.of(guard).getItem(1).getCount() == 2, "one bread left the pouch");
            a.later(DONE - MID, () -> {
                a.check(ItemStack.matches(guard.getMainHandItem(), sword), "the weapon is back unchanged, has " + guard.getMainHandItem());
                a.check(!MainHandMeal.isEating(guard) && !guard.isUsingItem(), "the meal is over");
                a.check(GuardStore.of(guard).getItem(1).getCount() == 2, "exactly one bread was used");
                a.check(guard.getHealth() > before, "health went up");
                a.finish();
            });
        });
    }

    private static void shieldGuard(M3aArena a) {
        Guard guard = hurt(a, new ItemStack(Items.IRON_SWORD), new ItemStack(Items.SHIELD), new ItemStack(Items.BREAD, 3));
        a.later(MID, () -> {
            a.check(midMeal(guard, Items.BREAD), "a shield guard eats from the pouch");
            a.check(guard.getOffhandItem().is(Items.SHIELD), "the shield stays on the arm");
            a.later(DONE - MID, () -> {
                a.check(guard.getMainHandItem().is(Items.IRON_SWORD) && guard.getOffhandItem().is(Items.SHIELD), "sword and shield after the meal");
                a.check(GuardStore.of(guard).getItem(1).getCount() == 2, "one bread used");
                a.finish();
            });
        });
    }

    private static void interrupted(M3aArena a) {
        ItemStack sword = fancySword(a);
        Guard guard = hurt(a, sword.copy(), ItemStack.EMPTY, new ItemStack(Items.BREAD, 3));
        a.later(MID, () -> {
            a.check(midMeal(guard, Items.BREAD), "eating before the hit");
            guard.hurtServer(a.level, a.level.damageSources().generic(), 1.0F);
            a.later(3, () -> {
                a.check(!MainHandMeal.isEating(guard) && !guard.isUsingItem(), "the hit ended the meal");
                a.check(ItemStack.matches(guard.getMainHandItem(), sword), "weapon back at once, has " + guard.getMainHandItem());
                a.check(GuardStore.of(guard).getItem(1).getCount() == 3, "the uneaten bread is back in the pouch");
                a.finish();
            });
        });
    }

    private static void bowl(M3aArena a) {
        Guard guard = hurt(a, new ItemStack(Items.IRON_SWORD), ItemStack.EMPTY, new ItemStack(Items.MUSHROOM_STEW));
        a.later(DONE, () -> {
            a.check(guard.getMainHandItem().is(Items.IRON_SWORD), "sword back, has " + guard.getMainHandItem());
            int bowls = 0;
            for (int i = 0; i < GuardStore.SIZE; i++) if (GuardStore.of(guard).getItem(i).is(Items.BOWL)) bowls += GuardStore.of(guard).getItem(i).getCount();
            a.check(bowls == 1 && count(a, guard.position(), guard, Items.BOWL) == 1, "exactly one bowl, in the pouch, has " + bowls);
            a.finish();
        });
        cleanItems(a, guard.position());
    }

    private static void fullPouch(M3aArena a) {
        Guard guard = hurt(a, new ItemStack(Items.IRON_SWORD), ItemStack.EMPTY, new ItemStack(Items.MUSHROOM_STEW, 2));
        GuardStore.of(guard).setItem(0, new ItemStack(Items.COBBLESTONE, 64));
        GuardStore.of(guard).setItem(2, new ItemStack(Items.COBBLESTONE, 64));
        GuardStore.of(guard).setItem(3, new ItemStack(Items.COBBLESTONE, 64));
        a.later(DONE, () -> {
            int bowlsInPouch = 0;
            for (int i = 0; i < GuardStore.SIZE; i++) if (GuardStore.of(guard).getItem(i).is(Items.BOWL)) bowlsInPouch++;
            a.check(bowlsInPouch == 0, "no room: no bowl in the pouch");
            a.check(count(a, guard.position(), guard, Items.BOWL) >= 1, "the bowl dropped at the guard's feet");
            a.check(guard.getMainHandItem().is(Items.IRON_SWORD), "sword back, has " + guard.getMainHandItem());
            a.finish();
        });
        cleanItems(a, guard.position());
    }

    private static void reloaded(M3aArena a) {
        ItemStack sword = fancySword(a);
        Guard guard = hurt(a, sword.copy(), ItemStack.EMPTY, new ItemStack(Items.BREAD, 3));
        a.later(MID, () -> {
            a.check(midMeal(guard, Items.BREAD), "eating before the save");
            var out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, a.level.registryAccess());
            guard.saveWithoutId(out);
            guard.discard();
            Guard loaded = GuardEntityType.GUARD.get().create(a.level, EntitySpawnReason.LOAD);
            loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, a.level.registryAccess(), out.buildResult()));
            loaded.setUUID(java.util.UUID.randomUUID());
            loaded.setHealth(loaded.getMaxHealth());
            a.level.addFreshEntity(loaded);
            a.track(loaded);
            a.later(10, () -> {
                a.check(!MainHandMeal.isEating(loaded), "the reloaded guard ended the meal");
                a.check(ItemStack.matches(loaded.getMainHandItem(), sword), "exactly the one weapon, has " + loaded.getMainHandItem());
                a.check(count(a, loaded.position(), loaded, Items.BREAD) == 3, "no bread lost or doubled, has " + count(a, loaded.position(), loaded, Items.BREAD));
                a.check(count(a, loaded.position(), loaded, Items.IRON_SWORD) == 1, "one sword in total");
                a.finish();
            });
        });
    }

    private static void death(M3aArena a) {
        Guard guard = hurt(a, fancySword(a), ItemStack.EMPTY, new ItemStack(Items.BREAD, 3));
        Vec3 at = guard.position();
        cleanItems(a, at);
        a.later(MID, () -> {
            a.check(midMeal(guard, Items.BREAD), "eating before the death");
            guard.die(a.level.damageSources().generic());
            // Only what lies on the ground counts: die() is called directly, so the guard is not removed and keeps its hand copy.
            a.check(count(a, at, null, Items.IRON_SWORD) == 1, "one sword dropped, has " + count(a, at, null, Items.IRON_SWORD));
            a.check(count(a, at, null, Items.BREAD) == 3, "three bread dropped, has " + count(a, at, null, Items.BREAD));
            a.finish();
        });
    }

    private static void convert(M3aArena a, boolean lightning) {
        Guard guard = hurt(a, fancySword(a), ItemStack.EMPTY, new ItemStack(Items.BREAD, 3));
        Vec3 at = guard.position();
        cleanItems(a, at);
        var server = a.level.getServer();
        Difficulty old = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.HARD, true);
        a.onRelease(() -> server.setDifficulty(old, true));
        a.later(MID, () -> {
            a.check(midMeal(guard, Items.BREAD), "eating before the conversion");
            if (lightning) {
                guard.thunderHit(a.level, EntityTypes.LIGHTNING_BOLT.create(a.level, EntitySpawnReason.COMMAND));
            } else {
                Zombie z = EntityTypes.ZOMBIE.create(a.level, EntitySpawnReason.COMMAND);
                a.level.addFreshEntity(z);
                a.track(z);
                guard.die(a.level.damageSources().mobAttack(z));
            }
            int swords = count(a, at, null, Items.IRON_SWORD);
            if (lightning) a.check(swords <= 1, "at most one sword (the base mod's witch conversion keeps none), has " + swords);
            else a.check(swords == 1, "one sword in total (zombie villager or drop), has " + swords);
            a.check(count(a, at, null, Items.BREAD) == 3, "three bread, has " + count(a, at, null, Items.BREAD));
            a.check(guard.isRemoved() || !lightning, "the guard was converted and discarded");
            a.finish();
        });
    }

    private static void zombie(M3aArena a) {
        convert(a, false);
    }

    private static void lightning(M3aArena a) {
        convert(a, true);
    }

    private static void dimension(M3aArena a) {
        ItemStack sword = fancySword(a);
        Guard guard = hurt(a, sword.copy(), ItemStack.EMPTY, new ItemStack(Items.BREAD, 3));
        guard.setNoGravity(true);
        ServerLevel end = a.level.getServer().getLevel(Level.END);
        a.check(end != null, "the End exists");
        end.setChunkForced(0, 0, true);
        // Forced from the start: the End chunk must tick before the check, or the watchdog never runs there.
        a.onRelease(() -> end.setChunkForced(0, 0, false));
        a.later(MID, () -> {
            a.check(midMeal(guard, Items.BREAD), "eating before the portal");
            Entity moved = guard.teleport(new net.minecraft.world.level.portal.TeleportTransition(end, new Vec3(8, 200, 8), Vec3.ZERO, 0, 0,
                    net.minecraft.world.level.portal.TeleportTransition.DO_NOTHING));
            a.check(moved instanceof Guard, "the guard arrived in the End");
            Guard there = (Guard) moved;
            a.track(there);
            a.check(MainHandMeal.isEating(there) && !there.isUsingItem(), "the meal flag crossed the portal, the item use did not");
            there.setHealth(there.getMaxHealth()); // or it starts a new meal there, which is fine but not what this checks
            // Entities in the End usually do not tick in this harness (no player). If this one did, its first-tick watchdog has ended the
            // meal already; if not, do here what the watchdog does. Either way nothing may be lost.
            a.later(5, () -> {
                a.check(!there.isUsingItem(), "no item in use after the portal");
                MainHandMeal.end(there);
                a.check(ItemStack.matches(there.getMainHandItem(), sword), "the weapon is back, has " + there.getMainHandItem());
                int bread = 0;
                for (int i = 0; i < GuardStore.SIZE; i++) if (GuardStore.of(there).getItem(i).is(Items.BREAD)) bread += GuardStore.of(there).getItem(i).getCount();
                a.check(bread == 3, "three bread, has " + bread);
                a.finish();
            });
        });
    }

    private static void menuLock(M3aArena a) {
        Guard guard = hurt(a, new ItemStack(Items.IRON_SWORD), ItemStack.EMPTY, new ItemStack(Items.BREAD, 3));
        guard.setHealth(guard.getMaxHealth());
        ServerPlayer player = a.player(a.ground(0, 0), true);
        guard.setData(io.github.linusx1402.garrison.registry.ModAttachments.GUARD_DUTY, GuardDuty.UNASSIGNED.withCommander(java.util.Optional.of(player.getUUID())));
        GuardMenu idle = new GuardMenu(1, player.getInventory(), guard, true, SnapshotFactory.orders(player, guard));
        int main = 4;
        a.check(idle.getSlot(main).mayPickup(player), "idle: the main hand can be taken (test setup)");
        guard.setHealth(guard.getMaxHealth() - 3.0F);
        a.later(MID, () -> {
            a.check(midMeal(guard, Items.BREAD), "eating");
            GuardMenu menu = new GuardMenu(2, player.getInventory(), guard, true, SnapshotFactory.orders(player, guard));
            net.minecraft.world.inventory.Slot slot = menu.getSlot(main);
            a.check(!slot.mayPickup(player), "cannot take the main hand while eating");
            a.check(!slot.mayPlace(new ItemStack(Items.DIAMOND_SWORD)), "cannot place into the main hand while eating");
            a.check(!slot.allowModification(player), "no modification while eating");
            a.check(menu.quickMoveStack(player, main).isEmpty(), "no shift-click out of the main hand");
            a.check(menu.getSlot(GuardMenu.GEAR_SLOTS).mayPlace(new ItemStack(Items.BREAD)), "the pouch stays usable");
            a.later(DONE - MID, () -> {
                a.check(slot.mayPickup(player), "the lock ends with the meal");
                a.finish();
            });
        });
    }

    /** With the pouch full, a stack equal to the food in hand must not be merged into the locked main hand. */
    private static void shiftClick(M3aArena a) {
        Guard guard = hurt(a, new ItemStack(Items.IRON_SWORD), new ItemStack(Items.SHIELD), new ItemStack(Items.BREAD, 64)); // a free off hand would take the bread
        for (int i : new int[] {0, 2, 3}) GuardStore.of(guard).setItem(i, new ItemStack(Items.COBBLESTONE, 64));
        ServerPlayer player = a.player(a.ground(0, 0), true);
        guard.setData(io.github.linusx1402.garrison.registry.ModAttachments.GUARD_DUTY, GuardDuty.UNASSIGNED.withCommander(java.util.Optional.of(player.getUUID())));
        a.later(MID, () -> {
            a.check(midMeal(guard, Items.BREAD), "eating");
            player.getInventory().setItem(9, new ItemStack(Items.BREAD, 10));
            GuardMenu menu = new GuardMenu(2, player.getInventory(), guard, true, SnapshotFactory.orders(player, guard));
            int from = -1;
            for (int i = GuardMenu.GEAR_SLOTS + GuardStore.SIZE; i < menu.slots.size(); i++) if (menu.getSlot(i).getItem().is(Items.BREAD)) from = i;
            a.check(from >= 0, "the player's bread is in the menu (test setup)");
            menu.quickMoveStack(player, from);
            menu.quickMoveStack(player, from);
            a.check(GuardStore.of(guard).getItem(1).getCount() == 64, "one bread filled the pouch");
            a.check(guard.getMainHandItem().getCount() == 1, "still one bread in the hand, has " + guard.getMainHandItem());
            a.check(player.getInventory().countItem(Items.BREAD) == 9, "the player keeps nine");
            a.finish();
        });
    }

    private static void target(M3aArena a) {
        ItemStack sword = fancySword(a);
        Guard guard = hurt(a, sword.copy(), ItemStack.EMPTY, new ItemStack(Items.BREAD, 3));
        a.later(MID, () -> {
            a.check(midMeal(guard, Items.BREAD), "eating before the target");
            Zombie zombie = EntityTypes.ZOMBIE.create(a.level, EntitySpawnReason.COMMAND);
            zombie.setPos(guard.getX() + 8, guard.getY(), guard.getZ());
            zombie.setNoAi(true);
            zombie.setPersistenceRequired(); // else it despawns when another test left a player far away
            zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            a.level.addFreshEntity(zombie);
            a.track(zombie);
            guard.setTarget(zombie);
            a.later(3, () -> {
                a.check(!MainHandMeal.isEating(guard), "a target ends the meal; target " + guard.getTarget() + ", zombie alive " + zombie.isAlive() + ", using " + guard.isUsingItem() + ", pouch " + GuardStore.of(guard).getItem(1));
                a.check(ItemStack.isSameItem(guard.getMainHandItem(), sword), "sword in hand for the fight, has " + guard.getMainHandItem());
                a.check(GuardStore.of(guard).getItem(1).getCount() == 3, "the uneaten bread is back in the pouch");
                a.finish();
            });
        });
    }

    private static void recruitPrice(M3aArena a) {
        Guard guard = hurt(a, new ItemStack(Items.IRON_SWORD), ItemStack.EMPTY, new ItemStack(Items.BREAD, 3));
        int before = io.github.linusx1402.garrison.command.RecruitGear.pieces(guard).size();
        a.later(MID, () -> {
            a.check(midMeal(guard, Items.BREAD), "eating");
            a.check(io.github.linusx1402.garrison.command.RecruitGear.pieces(guard).size() == before, "the stowed sword counts in the price");
            a.check(midMeal(guard, Items.BREAD), "still eating after the price was read");
            a.finish();
        });
    }

    private static void slow(M3aArena a) {
        Guard guard = hurt(a, new ItemStack(Items.IRON_SWORD), ItemStack.EMPTY, new ItemStack(Items.BREAD, 1));
        var speed = net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED;
        double normal = guard.getAttributeValue(speed);
        a.later(MID, () -> {
            a.check(midMeal(guard, Items.BREAD), "eating");
            a.check(Math.abs(guard.getAttributeValue(speed) - normal / 2) < 1.0E-4, "half speed while eating, is " + guard.getAttributeValue(speed));
            a.later(DONE - MID, () -> {
                a.check(!MainHandMeal.isEating(guard) && Math.abs(guard.getAttributeValue(speed) - normal) < 1.0E-4, "full speed afterwards");
                a.finish();
            });
        });
    }

    private static void unarmed(M3aArena a) {
        Guard guard = hurt(a, ItemStack.EMPTY, ItemStack.EMPTY, new ItemStack(Items.BREAD, 3));
        float before = guard.getHealth();
        a.later(MID, () -> {
            a.check(midMeal(guard, Items.BREAD), "an unarmed guard eats");
            a.later(DONE - MID, () -> {
                a.check(!MainHandMeal.isEating(guard) && guard.getMainHandItem().isEmpty(), "unarmed again, has " + guard.getMainHandItem());
                a.check(GuardStore.of(guard).getItem(1).getCount() == 2 && guard.getHealth() > before, "one bread used, health up");
                a.finish();
            });
        });
    }

    private static void bow(M3aArena a) {
        Guard guard = hurt(a, new ItemStack(Items.BOW), ItemStack.EMPTY, new ItemStack(Items.BREAD, 3));
        GuardStore.of(guard).setItem(2, new ItemStack(Items.ARROW, 16));
        guard.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        a.later(MID, () -> {
            a.check(midMeal(guard, Items.BREAD), "the bow guard eats");
            a.later(DONE - MID, () -> {
                a.check(guard.getMainHandItem().is(Items.BOW), "the bow is back");
                Zombie target = EntityTypes.ZOMBIE.create(a.level, EntitySpawnReason.COMMAND);
                target.setPos(guard.getX() + 8, guard.getY(), guard.getZ());
                target.setNoAi(true);
                target.setPersistenceRequired();
                target.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
                a.level.addFreshEntity(target);
                a.track(target);
                guard.setTarget(target);
                a.later(80, () -> {
                    boolean shot = target.getHealth() < target.getMaxHealth()
                            || !a.level.getEntitiesOfClass(AbstractArrow.class, guard.getBoundingBox().inflate(16)).isEmpty();
                    a.check(shot, "the guard shot after the meal");
                    a.finish();
                });
            });
        });
    }
}
