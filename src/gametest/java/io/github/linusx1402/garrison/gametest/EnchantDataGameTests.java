package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.enchant.RaidEnchantEvents;
import io.github.linusx1402.garrison.enchant.WarBardingEvents;
import io.github.linusx1402.garrison.registry.ModEnchantments;
import io.github.linusx1402.garrison.worldgen.GuardSpawns;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;
import tallestegg.guardvillagers.loot_tables.GuardLootTables;

/** The custom enchantments: registry data, tags, compatibility, table enchantability, horse armour, loot and raids. */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class EnchantDataGameTests {
    private static final List<ResourceKey<Enchantment>> ALL = List.of(ModEnchantments.BRACE, ModEnchantments.IMPALING_CHARGE,
            ModEnchantments.FORCEFUL, ModEnchantments.HEAVY_DRAW, ModEnchantments.ARMOUR_PIERCING, ModEnchantments.CONCUSSIVE_GUARD,
            ModEnchantments.GALLOPING, ModEnchantments.LEAPING, ModEnchantments.FORDING, ModEnchantments.WAR_BARDING);
    private static final List<ResourceKey<Enchantment>> WEAPONS = ALL.subList(0, 5);
    private static final List<Item> HORSE_ARMOURS = List.of(Items.LEATHER_HORSE_ARMOR, Items.COPPER_HORSE_ARMOR,
            Items.IRON_HORSE_ARMOR, Items.GOLDEN_HORSE_ARMOR, Items.DIAMOND_HORSE_ARMOR, Items.NETHERITE_HORSE_ARMOR);
    private static final int ROLLS = 200;

    private EnchantDataGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "enchant_registry_and_tags", EnchantDataGameTests::registryAndTags);
        register(event, "enchant_compatibility", EnchantDataGameTests::compatibility);
        register(event, "enchant_table_enchantable", EnchantDataGameTests::tableEnchantable);
        register(event, "enchant_horse_attributes", 7000, helper -> EnchantCombatGameTests.inArena(helper, area -> horseAttributes(helper, area)));
        register(event, "enchant_infuser_price", EnchantDataGameTests::infuserPrice);
        register(event, "enchant_war_barding", EnchantDataGameTests::warBarding);
        register(event, "enchant_garrison_loot", EnchantDataGameTests::garrisonLoot);
        register(event, "enchant_building_guard_gear", EnchantDataGameTests::buildingGuardGear);
        register(event, "enchant_raid_buff", EnchantDataGameTests::raidBuff);
    }

    private static void register(RegisterGameTestsEvent event, String name, Consumer<GameTestHelper> body) {
        register(event, name, 400, body);
    }

    private static void register(RegisterGameTestsEvent event, String name, int maxTicks, Consumer<GameTestHelper> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(event.registerEnvironment(id), Identifier.withDefaultNamespace("empty"), maxTicks, 1, true), body));
    }

    // ------------------------------------------------------------------ helpers

    private static Holder.Reference<Enchantment> ench(ServerLevel level, ResourceKey<Enchantment> key) {
        return level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key);
    }

    private static TagKey<Enchantment> mcTag(String path) {
        return TagKey.create(Registries.ENCHANTMENT, Identifier.withDefaultNamespace(path));
    }

    private static TagKey<Enchantment> modTag(String path) {
        return TagKey.create(Registries.ENCHANTMENT, Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, path));
    }

    private static ResourceKey<LootTable> table(String id) {
        return ResourceKey.create(Registries.LOOT_TABLE, Identifier.parse(id));
    }

    private static boolean isMod(Holder<Enchantment> holder) {
        return holder.unwrapKey().map(k -> k.identifier().getNamespace().equals(GarrisonMod.MOD_ID)).orElse(false);
    }

    /** Mod enchantments on a stack, whether it is enchanted or an enchanted book. */
    private static List<Holder<Enchantment>> modEnchants(ItemStack stack) {
        List<Holder<Enchantment>> found = new ArrayList<>();
        for (var component : List.of(DataComponents.ENCHANTMENTS, DataComponents.STORED_ENCHANTMENTS)) {
            ItemEnchantments enchantments = stack.get(component);
            if (enchantments != null) for (Holder<Enchantment> h : enchantments.keySet()) if (isMod(h)) found.add(h);
        }
        return found;
    }

    private static boolean has(ItemStack stack, ResourceKey<Enchantment> key) {
        return modEnchants(stack).stream().anyMatch(h -> h.is(key));
    }

    private static List<ItemStack> carried(Guard guard) {
        List<ItemStack> items = new ArrayList<>();
        for (EquipmentSlot slot : EquipmentSlot.values()) items.add(guard.getItemBySlot(slot));
        for (int i = 0; i < guard.guardInventory.getContainerSize(); i++) items.add(guard.guardInventory.getItem(i));
        return items;
    }

    private static Guard fresh(GameTestHelper helper) {
        Guard guard = GuardEntityType.GUARD.get().create(helper.getLevel(), EntitySpawnReason.COMMAND);
        helper.assertTrue(guard != null, "guard did not spawn");
        return guard;
    }

    private static LootParams chestParams(ServerLevel level) {
        return new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.ZERO).create(LootContextParamSets.CHEST);
    }

    // ------------------------------------------------------------------ 1. registry and tags

    private static void registryAndTags(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var registry = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        List<String> problems = new ArrayList<>();
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        for (ResourceKey<Enchantment> key : ALL) {
            String name = key.identifier().getPath();
            var holder = registry.get(key);
            if (holder.isEmpty()) { problems.add(name + " is not registered"); continue; }
            Holder<Enchantment> h = holder.get();
            for (String tag : List.of("in_enchanting_table", "on_random_loot", "tradeable"))
                if (!h.is(mcTag(tag))) problems.add(name + " not in #minecraft:" + tag);
            boolean weapon = WEAPONS.contains(key);
            if (h.is(mcTag("on_mob_spawn_equipment")) != weapon)
                problems.add(name + (weapon ? " missing from" : " must not be in") + " #minecraft:on_mob_spawn_equipment");
            if (h.value().getMaxLevel() != 3) problems.add(name + " max level " + h.value().getMaxLevel());
            if (h.value().isSupportedItem(sword)) problems.add(name + " supports a sword");

            List<Item> supported = switch (name) {
                case "forceful", "heavy_draw", "armour_piercing" -> List.of(Items.CROSSBOW);
                case "brace", "impaling_charge" -> List.of(Items.IRON_SPEAR);
                case "concussive_guard" -> List.of(Items.SHIELD);
                default -> List.of(Items.IRON_HORSE_ARMOR, Items.COPPER_HORSE_ARMOR);
            };
            for (Item item : supported) if (!h.value().isSupportedItem(new ItemStack(item))) problems.add(name + " does not support " + item);
        }
        helper.assertTrue(problems.isEmpty(), "enchantment data: " + String.join("; ", problems));
        helper.succeed();
    }

    // ------------------------------------------------------------------ 2. compatibility

    private static void compatibility(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var heavy = ench(level, ModEnchantments.HEAVY_DRAW);
        var quick = ench(level, Enchantments.QUICK_CHARGE);
        var gallop = ench(level, ModEnchantments.GALLOPING);
        var leap = ench(level, ModEnchantments.LEAPING);
        List<String> problems = new ArrayList<>();
        expect(problems, "heavy_draw+quick_charge", heavy, quick, false);
        expect(problems, "quick_charge+heavy_draw", quick, heavy, false);
        expect(problems, "galloping+leaping", gallop, leap, false);
        expect(problems, "leaping+galloping", leap, gallop, false);
        expect(problems, "forceful+heavy_draw", ench(level, ModEnchantments.FORCEFUL), heavy, true);
        expect(problems, "forceful+armour_piercing", ench(level, ModEnchantments.FORCEFUL), ench(level, ModEnchantments.ARMOUR_PIERCING), true);
        expect(problems, "heavy_draw+armour_piercing", heavy, ench(level, ModEnchantments.ARMOUR_PIERCING), true);
        expect(problems, "brace+impaling_charge", ench(level, ModEnchantments.BRACE), ench(level, ModEnchantments.IMPALING_CHARGE), true);
        expect(problems, "war_barding+galloping", ench(level, ModEnchantments.WAR_BARDING), gallop, true);
        expect(problems, "war_barding+leaping", ench(level, ModEnchantments.WAR_BARDING), leap, true);
        for (var other : List.of(ModEnchantments.GALLOPING, ModEnchantments.LEAPING, ModEnchantments.WAR_BARDING))
            expect(problems, "fording+" + other.identifier().getPath(), ench(level, ModEnchantments.FORDING), ench(level, other), true);
        helper.assertTrue(problems.isEmpty(), "compatibility: " + String.join("; ", problems));
        helper.succeed();
    }

    private static void expect(List<String> problems, String name, Holder<Enchantment> a, Holder<Enchantment> b, boolean compatible) {
        if (Enchantment.areCompatible(a, b) != compatible) problems.add(name + " should be " + (compatible ? "compatible" : "incompatible"));
    }

    // ------------------------------------------------------------------ 3. enchanting table

    private static void tableEnchantable(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<String> problems = new ArrayList<>();
        List<Item> items = new ArrayList<>(HORSE_ARMOURS);
        items.add(Items.SHIELD);
        for (Item item : items) {
            var enchantable = new ItemStack(item).get(DataComponents.ENCHANTABLE);
            if (enchantable == null || enchantable.value() <= 0) problems.add(item + " is not enchantable (" + enchantable + ")");
        }
        var registry = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        boolean concussive = false, horse = false;
        for (int seed = 0; seed < ROLLS; seed++) {
            Stream<Holder<Enchantment>> pool = registry.getOrThrow(mcTag("in_enchanting_table")).stream();
            for (var e : EnchantmentHelper.selectEnchantment(RandomSource.create(seed), new ItemStack(Items.SHIELD), 30, pool))
                if (e.enchantment().is(ModEnchantments.CONCUSSIVE_GUARD)) concussive = true;
            pool = registry.getOrThrow(mcTag("in_enchanting_table")).stream();
            for (var e : EnchantmentHelper.selectEnchantment(RandomSource.create(seed), new ItemStack(Items.IRON_HORSE_ARMOR), 30, pool))
                if (e.enchantment().is(ModEnchantments.GALLOPING) || e.enchantment().is(ModEnchantments.LEAPING)
                        || e.enchantment().is(ModEnchantments.WAR_BARDING)) horse = true;
        }
        if (!concussive) problems.add("a level 30 shield never offered Concussive Guard in " + ROLLS + " seeds");
        if (!horse) problems.add("level 30 iron horse armour never offered a horse enchantment in " + ROLLS + " seeds");
        helper.assertTrue(problems.isEmpty(), "enchanting table: " + String.join("; ", problems));
        helper.succeed();
    }

    // ------------------------------------------------------------------ 4. horse attributes

    private static void horseAttributes(GameTestHelper helper, TickingArea area) {
        ServerLevel level = helper.getLevel();
        Horse horse = EntityTypes.HORSE.create(level, EntitySpawnReason.COMMAND);
        helper.assertTrue(horse != null, "horse did not spawn");
        horse.snapTo(EnchantCombatGameTests.arenaPos(area, 4.5, 0, 4.5));
        level.addFreshEntity(horse);
        var speed = horse.getAttribute(Attributes.MOVEMENT_SPEED);
        var jump = horse.getAttribute(Attributes.JUMP_STRENGTH);
        helper.assertTrue(speed != null && jump != null, "horse lacks movement speed or jump strength");
        double baseSpeed = speed.getBaseValue(), baseJump = jump.getBaseValue();
        var swim = horse.getAttribute(NeoForgeMod.SWIM_SPEED);
        helper.assertTrue(swim != null, "horse lacks swim speed");
        double baseSwim = swim.getBaseValue();

        ItemStack galloping = new ItemStack(Items.IRON_HORSE_ARMOR);
        galloping.enchant(ench(level, ModEnchantments.GALLOPING), 3);
        horse.setItemSlot(EquipmentSlot.BODY, galloping);
        EnchantCombatGameTests.afterTicks(helper, 2, () -> {
            helper.assertTrue(Math.abs(speed.getValue() - baseSpeed * 1.3) < 1e-3,
                    "Galloping III speed " + speed.getValue() + ", expected " + baseSpeed * 1.3);
            helper.assertTrue(Math.abs(jump.getValue() - baseJump) < 1e-3, "Galloping changed the jump strength to " + jump.getValue());
            helper.assertTrue(Math.abs(swim.getValue() - baseSwim) < 1e-3, "Galloping changed the swim speed to " + swim.getValue());
            ItemStack leaping = new ItemStack(Items.IRON_HORSE_ARMOR);
            leaping.enchant(ench(level, ModEnchantments.LEAPING), 3);
            leaping.enchant(ench(level, ModEnchantments.FORDING), 3);
            horse.setItemSlot(EquipmentSlot.BODY, leaping);
            EnchantCombatGameTests.afterTicks(helper, 2, () -> {
                helper.assertTrue(Math.abs(jump.getValue() - baseJump * 1.45) < 1e-3,
                        "Leaping III jump " + jump.getValue() + ", expected " + baseJump * 1.45);
                helper.assertTrue(Math.abs(speed.getValue() - baseSpeed) < 1e-3,
                        "speed after swapping to Leaping is " + speed.getValue() + ", expected the base " + baseSpeed);
                helper.assertTrue(Math.abs(swim.getValue() - baseSwim * 2.5) < 1e-3,
                        "Fording III swim speed " + swim.getValue() + ", expected " + baseSwim * 2.5);
                area.release();
                helper.succeed();
            }, horse);
        }, horse);
    }

    // ------------------------------------------------------------------ Enchanting Infuser

    /** Needs the Enchanting Infuser jar in the run's mods folder; without that mod there is nothing to check. */
    private static void infuserPrice(GameTestHelper helper) {
        if (!ModList.get().isLoaded("enchantinginfuser")) {
            helper.succeed();
            return;
        }
        ServerLevel level = helper.getLevel();
        List<Holder<Enchantment>> horse = new ArrayList<>();
        for (var key : List.of(ModEnchantments.GALLOPING, ModEnchantments.LEAPING, ModEnchantments.FORDING, ModEnchantments.WAR_BARDING))
            horse.add(ench(level, key));
        // Anvil cost times max level: Galloping or Leaping 6, Fording 6, War Barding 12.
        helper.assertValueEqual(infuserScale(horse), 24, "scaling cost of horse armour");
        List<Holder<Enchantment>> crossbow = List.of(ench(level, ModEnchantments.FORCEFUL), ench(level, Enchantments.QUICK_CHARGE));
        int vanilla = ench(level, Enchantments.QUICK_CHARGE).value().getAnvilCost() * 3;
        helper.assertValueEqual(infuserScale(crossbow), vanilla, "scaling cost of an item with vanilla enchantments");
        helper.succeed();
    }

    private static int infuserScale(List<Holder<Enchantment>> enchantments) {
        try {
            return (int) Class.forName("fuzs.enchantinginfuser.common.util.EnchantmentCostHelper")
                    .getMethod("getScalingEnchantmentCosts", Collection.class, Collection.class)
                    .invoke(null, enchantments, List.of("minecraft"));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Enchanting Infuser has changed, check InfuserCostMixin", e);
        }
    }

    // ------------------------------------------------------------------ 5. war barding

    private static void warBarding(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        float[] knockback = {0.8f, 0.6f, 0.4f};
        float[] charge = {1.0f, 0.9f, 0.8f};
        for (int l = 1; l <= 3; l++) {
            helper.assertTrue(Math.abs(WarBardingEvents.knockbackFactor(l) - knockback[l - 1]) < 1e-4,
                    "knockbackFactor(" + l + ") = " + WarBardingEvents.knockbackFactor(l) + ", expected " + knockback[l - 1]);
            helper.assertTrue(Math.abs(WarBardingEvents.chargeDamageFactor(l) - charge[l - 1]) < 1e-4,
                    "chargeDamageFactor(" + l + ") = " + WarBardingEvents.chargeDamageFactor(l) + ", expected " + charge[l - 1]);
        }
        Horse bare = helper.spawn(EntityTypes.HORSE, new BlockPos(1, 1, 1));
        Horse armoured = helper.spawn(EntityTypes.HORSE, new BlockPos(4, 1, 4));
        ItemStack barding = new ItemStack(Items.IRON_HORSE_ARMOR);
        barding.enchant(ench(level, ModEnchantments.WAR_BARDING), 3);
        armoured.setItemSlot(EquipmentSlot.BODY, barding);
        bare.setDeltaMovement(Vec3.ZERO);
        armoured.setDeltaMovement(Vec3.ZERO);
        bare.knockback(1.0, 1.0, 0.0, level.damageSources().generic(), 0.0f);
        armoured.knockback(1.0, 1.0, 0.0, level.damageSources().generic(), 0.0f);
        double bareSpeed = Math.hypot(bare.getDeltaMovement().x, bare.getDeltaMovement().z);
        double armouredSpeed = Math.hypot(armoured.getDeltaMovement().x, armoured.getDeltaMovement().z);
        helper.assertTrue(bareSpeed > 0.0, "the unarmoured horse took no knockback");
        double ratio = armouredSpeed / bareSpeed;
        helper.assertTrue(Math.abs(ratio - 0.4) < 0.02, "War Barding III knockback ratio " + ratio + ", expected about 0.4");
        helper.succeed();
    }

    // ------------------------------------------------------------------ 6. garrison loot

    private static void garrisonLoot(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        MinecraftServer server = level.getServer();
        List<String> problems = new ArrayList<>();

        // The base chest table has no book pool: the style wrappers hold the single roll (see BookLootDataTest).
        List<String> tables = new ArrayList<>(List.of(GarrisonMod.MOD_ID + ":shelves/village/chiseled_bookshelf"));
        for (String style : List.of("plains", "desert", "savanna", "snowy", "taiga"))
            tables.add(GarrisonMod.MOD_ID + ":chests/village/" + style + "/armoury");
        LootParams params = chestParams(level);
        for (String id : tables) {
            LootTable loot = server.reloadableRegistries().getLootTable(table(id));
            if (loot == LootTable.EMPTY) { problems.add(id + " does not resolve"); continue; }
            boolean found = false;
            for (int seed = 0; seed < ROLLS && !found; seed++)
                for (ItemStack stack : loot.getRandomItems(params, RandomSource.create(seed * 7919L + 31)))
                    if (!modEnchants(stack).isEmpty()) { found = true; break; }
            if (!found) problems.add(id + " never rolled a mod enchantment in " + ROLLS + " seeds");
        }

        LootTable armor = server.reloadableRegistries().getLootTable(table("guardvillagers:entities/guard_armor"));
        if (armor == LootTable.EMPTY) problems.add("guardvillagers:entities/guard_armor does not resolve");
        int ordinary = 0;
        for (int seed = 0; seed < ROLLS && armor != LootTable.EMPTY; seed++) {
            Guard guard = fresh(helper);
            LootParams slot = new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, guard).create(GuardLootTables.SLOT);
            armor.getRandomItems(slot, seed * 7919L + 17);
            for (ItemStack stack : carried(guard)) if (!modEnchants(stack).isEmpty()) ordinary++;
        }
        if (ordinary > 0) problems.add(ordinary + " ordinary guard items carry a mod enchantment");
        helper.assertTrue(problems.isEmpty(), "garrison loot: " + String.join("; ", problems));
        helper.succeed();
    }

    // ------------------------------------------------------------------ 7. building guard gear

    private static void buildingGuardGear(GameTestHelper helper) {
        int guards = 300, enchanted = 0, both = 0;
        for (int seed = 0; seed < guards; seed++) {
            Guard guard = fresh(helper);
            GuardSpawns.applyBuildingGear(guard, helper.getLevel(), seed * 7919L + 13);
            boolean any = false;
            for (ItemStack stack : carried(guard)) {
                if (!modEnchants(stack).isEmpty()) any = true;
                if (stack.is(Items.CROSSBOW) && has(stack, ModEnchantments.HEAVY_DRAW)
                        && EnchantmentHelper.getEnchantmentsForCrafting(stack).keySet().stream().anyMatch(h -> h.is(Enchantments.QUICK_CHARGE)))
                    both++;
            }
            if (any) enchanted++;
        }
        helper.assertTrue(enchanted > 0, "no building guard carried a mod enchantment in " + guards + " rolls");
        helper.assertTrue(both == 0, both + " crossbows have both Heavy Draw and Quick Charge");
        helper.succeed();
    }

    // ------------------------------------------------------------------ 8. raid buff

    private static void raidBuff(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var heavy = ench(level, ModEnchantments.HEAVY_DRAW);
        var quick = ench(level, Enchantments.QUICK_CHARGE);
        int level2 = 0;
        List<String> problems = new ArrayList<>();
        for (int seed = 0; seed < 300; seed++) {
            ItemStack crossbow = new ItemStack(Items.CROSSBOW);
            var picked = RaidEnchantEvents.apply(level, crossbow, RandomSource.create(seed));
            ItemEnchantments enchantments = crossbow.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
            if (picked == null || enchantments.size() != 1) { problems.add("seed " + seed + ": " + enchantments.size() + " enchantments"); continue; }
            if (!picked.is(modTag("crossbow"))) problems.add("seed " + seed + ": " + picked + " is not in #guardvillagersgarrison:crossbow");
            int lvl = enchantments.getLevel(picked);
            if (lvl < 1 || lvl > 2) problems.add("seed " + seed + ": level " + lvl + ", raiders only get I or II");
            if (lvl == 2) level2++;
        }
        if (level2 == 0) problems.add("level II was never rolled in 300 seeds");
        for (int seed = 0; seed < 100; seed++) {
            ItemStack crossbow = new ItemStack(Items.CROSSBOW);
            crossbow.enchant(quick, 3);
            RaidEnchantEvents.apply(level, crossbow, RandomSource.create(seed));
            if (crossbow.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY).getLevel(heavy) > 0)
                problems.add("seed " + seed + ": Heavy Draw added to a Quick Charge crossbow");
        }
        helper.assertTrue(problems.isEmpty(), "raid buff: " + String.join("; ", problems.subList(0, Math.min(problems.size(), 8))));
        helper.succeed();
    }
}
