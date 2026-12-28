package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.enchant.HorseArmourEnchants;
import io.github.linusx1402.garrison.registry.ModEnchantments;
import io.github.linusx1402.garrison.worldgen.GuardSpawns;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;
import tallestegg.guardvillagers.GuardEntityType;

/** Loot tables of the mounted guard and its horse, and the horse armour enchantment helper. */
// Dedicated-server dist only, like the other data tests: the integrated server of runClient would sync them to the client.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class MountedLootGameTests {
    private static final ResourceKey<LootTable> GUARD_TABLE = table("entities/mounted_guard");
    private static final ResourceKey<LootTable> HORSE_TABLE = table("entities/mounted_guard_horse");
    private static final List<Item> HORSE_ARMOURS =
            List.of(Items.LEATHER_HORSE_ARMOR, Items.COPPER_HORSE_ARMOR, Items.GOLDEN_HORSE_ARMOR, Items.IRON_HORSE_ARMOR);
    private static final List<ResourceKey<Enchantment>> HORSE_ENCHANTS =
            List.of(ModEnchantments.GALLOPING, ModEnchantments.LEAPING, ModEnchantments.FORDING, ModEnchantments.WAR_BARDING);
    private static final int ROLLS = 200;

    private MountedLootGameTests() {}

    private static ResourceKey<LootTable> table(String path) {
        return ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, path));
    }

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "mounted_loot_guard_table", MountedLootGameTests::guardTable);
        register(event, "mounted_loot_horse_table", MountedLootGameTests::horseTable);
        register(event, "mounted_loot_armour_enchants", MountedLootGameTests::armourEnchants);
    }

    private static void register(RegisterGameTestsEvent event, String name, Consumer<GameTestHelper> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(event.registerEnvironment(id), Identifier.withDefaultNamespace("empty"), 400, 1, true), body));
    }

    /** Same path as {@code GuardSpawns.applyBuildingGear}, with the mounted guard's table. */
    private static void guardTable(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        LootTable loaded = level.getServer().reloadableRegistries().getLootTable(GUARD_TABLE);
        helper.assertTrue(loaded != LootTable.EMPTY, "mounted_guard table did not load");
        int armoured = 0;
        for (int seed = 0; seed < ROLLS; seed++) {
            Guard guard = GuardEntityType.GUARD.get().create(level, EntitySpawnReason.COMMAND);
            helper.assertTrue(guard != null, "guard did not spawn");
            LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, guard)
                    .create(tallestegg.guardvillagers.loot_tables.GuardLootTables.SLOT);
            loaded.getRandomItems(params, seed * 7919L + 13);
            helper.assertTrue(guard.getItemBySlot(EquipmentSlot.MAINHAND).is(Items.IRON_SPEAR),
                    "seed " + seed + ": main hand is " + guard.getItemBySlot(EquipmentSlot.MAINHAND));
            if (!guard.getItemBySlot(EquipmentSlot.CHEST).isEmpty()) armoured++;
        }
        helper.assertTrue(armoured > 0 && armoured < ROLLS, "chest armour on " + armoured + " of " + ROLLS + " guards");
        helper.succeed();
    }

    private static void horseTable(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        LootTable loaded = level.getServer().reloadableRegistries().getLootTable(HORSE_TABLE);
        helper.assertTrue(loaded != LootTable.EMPTY, "mounted_guard_horse table did not load");
        Horse horse = EntityTypes.HORSE.create(level, EntitySpawnReason.COMMAND);
        helper.assertTrue(horse != null, "horse did not spawn");
        Map<Item, Integer> seen = new HashMap<>();
        for (int seed = 0; seed < ROLLS; seed++) {
            LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, horse)
                    .withParameter(LootContextParams.ORIGIN, Vec3.ZERO)
                    .withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().generic())
                    .create(LootContextParamSets.ENTITY);
            List<ItemStack> items = loaded.getRandomItems(params, seed * 31L + 7);
            helper.assertTrue(items.size() == 1, "seed " + seed + ": " + items.size() + " items");
            ItemStack stack = items.get(0);
            helper.assertTrue(HORSE_ARMOURS.contains(stack.getItem()), "unexpected item " + stack);
            helper.assertTrue(horse.isEquippableInSlot(stack, EquipmentSlot.BODY), stack + " is not accepted as horse body armour");
            seen.merge(stack.getItem(), 1, Integer::sum);
        }
        for (Item item : HORSE_ARMOURS) helper.assertTrue(seen.containsKey(item), item + " never rolled in " + ROLLS + " seeds");
        helper.succeed();
    }

    private static void armourEnchants(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var registry = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        RandomSource random = RandomSource.create(42);
        Map<ResourceKey<Enchantment>, Integer> seen = new HashMap<>();
        for (Item item : HORSE_ARMOURS) {
            for (int i = 0; i < ROLLS; i++) {
                ItemStack stack = new ItemStack(item);
                HorseArmourEnchants.maybeEnchant(stack, level.registryAccess(), random, 1.0);
                ItemEnchantments enchants = EnchantmentHelper.getEnchantmentsForCrafting(stack);
                helper.assertTrue(enchants.size() == 1, item + ": " + enchants.size() + " enchantments at chance 1.0");
                Holder<Enchantment> holder = enchants.keySet().iterator().next();
                helper.assertTrue(enchants.getLevel(holder) == 1, item + ": level " + enchants.getLevel(holder));
                ResourceKey<Enchantment> match = HORSE_ENCHANTS.stream().filter(holder::is).findFirst().orElse(null);
                helper.assertTrue(match != null, item + ": unexpected enchantment " + holder);
                seen.merge(match, 1, Integer::sum);

                ItemStack plain = new ItemStack(item);
                HorseArmourEnchants.maybeEnchant(plain, level.registryAccess(), random, 0.0);
                helper.assertTrue(EnchantmentHelper.getEnchantmentsForCrafting(plain).isEmpty(), item + " enchanted at chance 0.0");
            }
        }
        for (ResourceKey<Enchantment> key : HORSE_ENCHANTS)
            helper.assertTrue(seen.containsKey(key), key.identifier() + " was never picked");
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        HorseArmourEnchants.maybeEnchant(sword, level.registryAccess(), random, 1.0);
        helper.assertTrue(EnchantmentHelper.getEnchantmentsForCrafting(sword).isEmpty(), "a sword was enchanted");
        helper.assertTrue(registry.get(ModEnchantments.GALLOPING).isPresent(), "galloping missing from the registry");
        helper.succeed();
    }
}
