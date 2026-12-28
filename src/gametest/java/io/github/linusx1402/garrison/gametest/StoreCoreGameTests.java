package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.store.GuardStore;
import io.github.linusx1402.garrison.store.StoreUses;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.monster.zombie.ZombieVillager;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** The guard's four-slot store: saved, copied deeply, dropped once on death. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class StoreCoreGameTests {
    private static final int Z = -200_000;

    private StoreCoreGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "store_core_saved_and_reloaded", 100, -200_000, Z, StoreCoreGameTests::savedAndReloaded);
        M3aArena.register(event, "store_core_copy_is_deep", 100, -202_000, Z, StoreCoreGameTests::copyIsDeep);
        M3aArena.register(event, "store_core_death_drops_all", 100, -204_000, Z, StoreCoreGameTests::deathDropsAll);
        M3aArena.register(event, "store_core_vanishing_item_not_dropped", 100, -206_000, Z, StoreCoreGameTests::vanishing);
        M3aArena.register(event, "store_core_dimension_change_keeps_items", 200, -208_000, Z, StoreCoreGameTests::dimensionChange);
        M3aArena.register(event, "store_core_uses_with_real_components", 100, -210_000, Z, StoreCoreGameTests::realUses);
        M3aArena.register(event, "store_core_zombie_conversion_drops_pouch_once", 100, -212_000, Z, StoreCoreGameTests::zombieConversion);
        M3aArena.register(event, "store_core_lightning_drops_pouch_once", 100, -214_000, Z, StoreCoreGameTests::lightning);
        M3aArena.register(event, "store_core_cancelled_drops_event_keeps_items", 100, -216_000, Z, StoreCoreGameTests::cancelledDrops);
        M3aArena.register(event, "store_core_harmful_food_is_not_food", 100, -218_000, Z, StoreCoreGameTests::harmfulFood);
    }

    private static void fill(Guard guard) {
        GuardStore store = GuardStore.of(guard);
        store.setItem(0, new ItemStack(Items.BREAD, 7));
        store.setItem(1, new ItemStack(Items.SHIELD));
        store.setItem(2, new ItemStack(Items.TIPPED_ARROW, 5));
        store.setItem(3, new ItemStack(Items.STONE, 99));
    }

    private static boolean sameStore(GuardStore a, GuardStore b) {
        for (int i = 0; i < GuardStore.SIZE; i++) if (!ItemStack.matches(a.getItem(i), b.getItem(i))) return false;
        return true;
    }

    private static void savedAndReloaded(M3aArena a) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, true);
        fill(guard);
        var access = a.level.registryAccess();
        var out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, access);
        guard.saveWithoutId(out);
        Guard loaded = GuardEntityType.GUARD.get().create(a.level, EntitySpawnReason.LOAD);
        loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, access, out.buildResult()));
        a.check(sameStore(GuardStore.of(guard), GuardStore.of(loaded)), "the reloaded guard has the same four stacks");
        a.check(GuardStore.of(loaded).getItem(3).getCount() == 99, "an oversize stack is kept");
        // A guard saved without a store (0.1.0 world) loads with an empty one.
        Guard fresh = a.guard(a.ground(2, 0), GuardDuty.UNASSIGNED, true);
        var out2 = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, access);
        fresh.saveWithoutId(out2);
        Guard loaded2 = GuardEntityType.GUARD.get().create(a.level, EntitySpawnReason.LOAD);
        loaded2.load(TagValueInput.create(ProblemReporter.DISCARDING, access, out2.buildResult()));
        a.check(GuardStore.of(loaded2).isEmpty(), "no store data loads as an empty store");
        a.finish();
    }

    private static void copyIsDeep(M3aArena a) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, true);
        fill(guard);
        // The copy NeoForge makes on a dimension change or restoreFrom.
        Guard other = GuardEntityType.GUARD.get().create(a.level, EntitySpawnReason.COMMAND);
        other.restoreFrom(guard);
        GuardStore copy = GuardStore.of(other);
        a.check(copy != GuardStore.of(guard), "the copy is another object");
        a.check(sameStore(GuardStore.of(guard), copy), "the copy has the same items");
        copy.getItem(0).shrink(3);
        copy.setItem(1, ItemStack.EMPTY);
        a.check(GuardStore.of(guard).getItem(0).getCount() == 7 && !GuardStore.of(guard).getItem(1).isEmpty(), "changing the copy leaves the original alone");
        a.finish();
    }

    private static List<ItemEntity> itemsAround(M3aArena a, Guard guard) {
        return a.level.getEntitiesOfClass(ItemEntity.class, new AABB(guard.blockPosition()).inflate(4));
    }

    private static void deathDropsAll(M3aArena a) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, true);
        fill(guard);
        BlockPos at = guard.blockPosition();
        guard.hurtServer(a.level, a.level.damageSources().genericKill(), 10_000f);
        a.later(5, () -> {
            List<ItemEntity> drops = a.level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(4));
            drops.forEach(a::track);
            int bread = 0, shield = 0, arrow = 0, stone = 0;
            for (ItemEntity e : drops) {
                ItemStack s = e.getItem();
                if (s.is(Items.BREAD)) bread += s.getCount();
                else if (s.is(Items.SHIELD)) shield += s.getCount();
                else if (s.is(Items.TIPPED_ARROW)) arrow += s.getCount();
                else if (s.is(Items.STONE)) stone += s.getCount();
            }
            a.check(bread == 7 && shield == 1 && arrow == 5 && stone == 99, "dropped exactly the stored counts: " + bread + "/" + shield + "/" + arrow + "/" + stone);
            a.check(GuardStore.of(guard).isEmpty(), "the store is empty after death");
            int before = drops.size();
            var second = new ArrayList<ItemEntity>();
            NeoForge.EVENT_BUS.post(new LivingDropsEvent(guard, a.level.damageSources().genericKill(), second, false));
            a.check(second.isEmpty(), "a second drop event adds nothing");
            a.check(itemsAround(a, guard).size() == before, "no item appeared on the ground");
            a.finish();
        });
    }

    private static void vanishing(M3aArena a) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, true);
        ItemStack cursed = new ItemStack(Items.IRON_SWORD);
        cursed.enchant(a.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.VANISHING_CURSE), 1);
        GuardStore.of(guard).setItem(0, cursed);
        GuardStore.of(guard).setItem(1, new ItemStack(Items.BREAD, 2));
        BlockPos at = guard.blockPosition();
        guard.hurtServer(a.level, a.level.damageSources().genericKill(), 10_000f);
        a.later(5, () -> {
            List<ItemEntity> drops = a.level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(4));
            drops.forEach(a::track);
            a.check(drops.stream().noneMatch(e -> e.getItem().is(Items.IRON_SWORD)), "the cursed item vanished");
            a.check(drops.stream().anyMatch(e -> e.getItem().is(Items.BREAD) && e.getItem().getCount() == 2), "the bread dropped");
            a.check(GuardStore.of(guard).isEmpty(), "the store is empty");
            a.finish();
        });
    }

    private static void dimensionChange(M3aArena a) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, true);
        fill(guard);
        var nether = a.level.getServer().getLevel(Level.NETHER);
        if (nether == null) {
            a.check(false, "the test server has no Nether; the serializer copy test store_core_copy_is_deep covers the copy");
            return;
        }
        var target = new net.minecraft.world.level.portal.TeleportTransition(nether, new net.minecraft.world.phys.Vec3(a.corner.getX() + 0.5, 100, a.corner.getZ() + 0.5),
                net.minecraft.world.phys.Vec3.ZERO, 0f, 0f, net.minecraft.world.level.portal.TeleportTransition.DO_NOTHING);
        net.minecraft.world.entity.Entity moved = guard.teleport(target);
        a.check(moved instanceof Guard, "the guard arrived in the Nether: " + moved);
        Guard in = (Guard) moved;
        a.track(in);
        a.check(in.level() == nether, "in the Nether");
        a.check(GuardStore.of(in) != GuardStore.of(guard), "not the same store object");
        a.check(GuardStore.of(in).getItem(0).is(Items.BREAD) && GuardStore.of(in).getItem(0).getCount() == 7
                && GuardStore.of(in).getItem(3).getCount() == 99 && !GuardStore.of(in).getItem(2).isEmpty(), "the items came along");
        a.finish();
    }

    private static void realUses(M3aArena a) {
        ItemStack heal = PotionContents.createItemStack(Items.POTION, Potions.HEALING);
        ItemStack regen = PotionContents.createItemStack(Items.POTION, Potions.REGENERATION);
        ItemStack splash = PotionContents.createItemStack(Items.SPLASH_POTION, Potions.HEALING);
        ItemStack water = new ItemStack(Items.POTION);
        a.check(StoreUses.HEALING_POTION.matches(heal) && StoreUses.HEALING_POTION.matches(regen), "healing and regeneration potions match");
        a.check(!StoreUses.HEALING_POTION.matches(splash) && !StoreUses.HEALING_POTION.matches(water), "splash and plain potions do not");
        a.check(StoreUses.FOOD.matches(new ItemStack(Items.BREAD)) && !StoreUses.FOOD.matches(heal) && !StoreUses.FOOD.matches(new ItemStack(Items.STONE)), "food");
        a.check(StoreUses.SPARE_SHIELD.matches(new ItemStack(Items.SHIELD)) && !StoreUses.SPARE_SHIELD.matches(new ItemStack(Items.IRON_SWORD)), "shield");
        a.check(new ItemStack(Items.BREAD).has(DataComponents.FOOD), "bread has the food component");
        a.finish();
    }

    private static void checkDroppedOnce(M3aArena a, Guard guard, BlockPos at, String what) {
        a.later(5, () -> {
            List<ItemEntity> drops = a.level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(4));
            drops.forEach(a::track);
            int bread = 0, shield = 0, arrow = 0, stone = 0;
            for (ItemEntity e : drops) {
                ItemStack st = e.getItem();
                if (st.is(Items.BREAD)) bread += st.getCount();
                else if (st.is(Items.SHIELD)) shield += st.getCount();
                else if (st.is(Items.TIPPED_ARROW)) arrow += st.getCount();
                else if (st.is(Items.STONE)) stone += st.getCount();
            }
            a.check(bread == 7 && shield == 1 && arrow == 5 && stone == 99, what + ": dropped exactly once: " + bread + "/" + shield + "/" + arrow + "/" + stone);
            a.check(GuardStore.of(guard).isEmpty(), what + ": the store is empty");
            a.finish();
        });
    }

    private static void zombieConversion(M3aArena a) {
        var server = a.level.getServer();
        Difficulty before = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.HARD, true);
        a.onRelease(() -> server.setDifficulty(before, true));
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, true);
        fill(guard);
        BlockPos at = guard.blockPosition();
        Zombie zombie = EntityTypes.ZOMBIE.create(a.level, EntitySpawnReason.COMMAND);
        a.track(zombie);
        guard.hurtServer(a.level, a.level.damageSources().mobAttack(zombie), 10_000f);
        a.check(guard.isRemoved(), "the guard was converted and discarded");
        a.level.getEntitiesOfClass(ZombieVillager.class, new AABB(at).inflate(4)).forEach(a::track);
        checkDroppedOnce(a, guard, at, "zombie conversion");
    }

    private static void lightning(M3aArena a) {
        var server = a.level.getServer();
        Difficulty before = server.getWorldData().getDifficulty();
        server.setDifficulty(Difficulty.NORMAL, true);
        a.onRelease(() -> server.setDifficulty(before, true));
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, true);
        fill(guard);
        BlockPos at = guard.blockPosition();
        LightningBolt bolt = EntityTypes.LIGHTNING_BOLT.create(a.level, EntitySpawnReason.COMMAND);
        bolt.snapTo(guard.getX(), guard.getY(), guard.getZ());
        guard.thunderHit(a.level, bolt);
        a.check(guard.isRemoved(), "the guard became a witch and was discarded");
        a.level.getEntitiesOfClass(Witch.class, new AABB(at).inflate(4)).forEach(a::track);
        checkDroppedOnce(a, guard, at, "lightning");
    }

    private static void cancelledDrops(M3aArena a) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, true);
        fill(guard);
        BlockPos at = guard.blockPosition();
        var event = new LivingDropsEvent(guard, a.level.damageSources().genericKill(), new ArrayList<>(), false);
        event.setCanceled(true);
        NeoForge.EVENT_BUS.post(event);
        checkDroppedOnce(a, guard, at, "cancelled event");
    }

    private static void harmfulFood(M3aArena a) {
        Item[] no = {Items.SPIDER_EYE, Items.PUFFERFISH, Items.ROTTEN_FLESH, Items.POISONOUS_POTATO, Items.CHORUS_FRUIT, Items.SUSPICIOUS_STEW};
        for (Item item : no) a.check(!StoreUses.FOOD.matches(new ItemStack(item)), item + " is not food");
        Item[] yes = {Items.BREAD, Items.COOKED_BEEF, Items.HONEY_BOTTLE, Items.GOLDEN_APPLE, Items.MUSHROOM_STEW, Items.COOKED_COD};
        for (Item item : yes) a.check(StoreUses.FOOD.matches(new ItemStack(item)), item + " is food");
        a.finish();
    }
}
