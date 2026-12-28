package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.rules.PotionKind;
import io.github.linusx1402.garrison.store.GuardStore;
import io.github.linusx1402.garrison.store.PotionKinds;
import io.github.linusx1402.garrison.store.StoreUses;
import net.minecraft.core.Holder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.Potions;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Which pouch use the combat and fire resistance potions match. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class StoreUsesGameTests {
    private static final int Z = -220_000;

    private StoreUsesGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "store_uses_combat_potions", 100, -220_000, Z, StoreUsesGameTests::combatPotions);
    }

    private static ItemStack bottle(Holder<Potion> potion) {
        return PotionContents.createItemStack(Items.POTION, potion);
    }

    private static void combatPotions(M3aArena a) {
        Object[][] cases = {
                {Potions.STRENGTH, PotionKind.STRENGTH}, {Potions.STRONG_STRENGTH, PotionKind.STRENGTH}, {Potions.LONG_STRENGTH, PotionKind.STRENGTH},
                {Potions.SWIFTNESS, PotionKind.SWIFTNESS}, {Potions.LONG_SWIFTNESS, PotionKind.SWIFTNESS}, {Potions.STRONG_SWIFTNESS, PotionKind.SWIFTNESS},
                {Potions.TURTLE_MASTER, PotionKind.TURTLE_MASTER}, {Potions.STRONG_TURTLE_MASTER, PotionKind.TURTLE_MASTER},
                {Potions.FIRE_RESISTANCE, PotionKind.FIRE_RESISTANCE}, {Potions.LONG_FIRE_RESISTANCE, PotionKind.FIRE_RESISTANCE},
        };
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, true);
        for (Object[] c : cases) {
            @SuppressWarnings("unchecked") ItemStack s = bottle((Holder<Potion>) c[0]);
            PotionKind kind = (PotionKind) c[1];
            boolean fire = kind == PotionKind.FIRE_RESISTANCE;
            a.check(PotionKinds.of(s) == kind, s.getHoverName().getString() + " is " + kind);
            a.check(StoreUses.COMBAT_POTION.matches(s) == !fire && StoreUses.FIRE_RESISTANCE_POTION.matches(s) == fire, kind + " matches the right use");
            a.check(StoreUses.isUseful(s) && GuardStore.of(guard).canInsert(s), kind + " is useful and fits the pouch");
        }
        ItemStack[] no = {
                PotionContents.createItemStack(Items.SPLASH_POTION, Potions.STRENGTH), PotionContents.createItemStack(Items.LINGERING_POTION, Potions.FIRE_RESISTANCE),
                bottle(Potions.POISON), bottle(Potions.HEALING), new ItemStack(Items.POTION)};
        for (ItemStack s : no) {
            a.check(PotionKinds.of(s) == null && !StoreUses.COMBAT_POTION.matches(s) && !StoreUses.FIRE_RESISTANCE_POTION.matches(s),
                    s.getItem() + " is no combat potion");
        }
        GuardStore store = GuardStore.of(guard);
        store.setItem(0, bottle(Potions.SWIFTNESS));
        store.setItem(1, bottle(Potions.STRENGTH));
        a.check(PotionKinds.findKind(store, PotionKind.STRENGTH) == 1 && PotionKinds.findKind(store, PotionKind.FIRE_RESISTANCE) == -1, "findKind finds the slot of a kind");
        a.finish();
    }
}
