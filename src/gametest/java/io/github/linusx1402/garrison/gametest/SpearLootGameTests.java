package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.worldgen.GuardSpawns;
import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** The spear of a mounted guard: Knockback 50/30/20, and on top a separate 25% for one more enchantment. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class SpearLootGameTests {
    private SpearLootGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "mounted_spear_enchants");
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(event.registerEnvironment(id), Identifier.withDefaultNamespace("empty"), 400, 1, true),
                SpearLootGameTests::spears));
    }

    private static void spears(GameTestHelper helper) {
        Guard guard = GuardEntityType.GUARD.get().create(helper.getLevel(), EntitySpawnReason.COMMAND);
        helper.assertTrue(guard != null, "guard did not spawn");
        int rolls = 2000, none = 0, one = 0, two = 0, extra = 0, extraWithKnockback = 0;
        for (int seed = 0; seed < rolls; seed++) {
            guard.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            GuardSpawns.applyMountedGear(guard, helper.getLevel(), seed * 104729L + 5);
            ItemStack spear = guard.getMainHandItem();
            helper.assertTrue(spear.is(Items.IRON_SPEAR), "no spear on seed " + seed);
            ItemEnchantments enchants = spear.getEnchantments();
            int kb = 0, others = 0;
            for (Holder<Enchantment> e : enchants.keySet()) {
                if (e.is(Enchantments.KNOCKBACK)) kb = enchants.getLevel(e);
                else others++;
                helper.assertTrue(!e.is(Enchantments.MENDING) && !e.is(Enchantments.VANISHING_CURSE), "treasure or curse on seed " + seed);
            }
            helper.assertTrue(others <= 1, "more than one extra enchantment on seed " + seed);
            if (kb == 0) none++;
            else if (kb == 1) one++;
            else if (kb == 2) two++;
            else helper.assertTrue(false, "knockback " + kb);
            if (others == 1) {
                extra++;
                if (kb > 0) extraWithKnockback++;
            }
        }
        helper.assertTrue(near(none, rolls, 0.50), "no knockback " + none);
        helper.assertTrue(near(one, rolls, 0.30), "knockback I " + one);
        helper.assertTrue(near(two, rolls, 0.20), "knockback II " + two);
        helper.assertTrue(near(extra, rolls, 0.25), "extra enchantments " + extra);
        // Independent of the knockback roll: about half of the extras sit on a knockback spear.
        helper.assertTrue(extraWithKnockback > extra * 0.40 && extraWithKnockback < extra * 0.60, "extras on knockback spears " + extraWithKnockback + "/" + extra);
        helper.succeed();
    }

    private static boolean near(int count, int rolls, double expected) {
        double fraction = count / (double) rolls;
        return Math.abs(fraction - expected) < 0.04;
    }
}
