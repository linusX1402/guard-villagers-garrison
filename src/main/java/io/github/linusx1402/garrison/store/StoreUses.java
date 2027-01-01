package io.github.linusx1402.garrison.store;

import io.github.linusx1402.garrison.rules.PotionKind;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.item.consume_effects.TeleportRandomlyConsumeEffect;

/** What a guard can do with items in its store. Anything else is only carried. */
public final class StoreUses {
    /** Food villagers never give a guard: raw food and food that makes ill. Guards may still pick it up or get it from a player. */
    public static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> NEVER_GIVEN = net.minecraft.tags.TagKey.create(
            net.minecraft.core.registries.Registries.ITEM, net.minecraft.resources.Identifier.fromNamespaceAndPath(
                    io.github.linusx1402.garrison.GarrisonMod.MOD_ID, "villagers_never_give_guards"));

    private StoreUses() {}

    private record Use(String id, java.util.function.Predicate<ItemStack> test) implements StoreUse {
        @Override
        public boolean matches(ItemStack stack) {
            return !stack.isEmpty() && test.test(stack);
        }
    }

    /**
     * Eaten to heal: needs the consumable component too, without it an item cannot be eaten. Potions are drunk, not
     * eaten. Food whose on-consume effects apply any harmful mob effect (at any
     * probability) or teleport randomly is not FOOD, nor is suspicious stew: spider eye, pufferfish, rotten flesh,
     * poisonous potato, chorus fruit. A player may still store such items by hand; the guard just never eats or
     * collects them, and they do not count as food for the farmer's gift.
     */
    public static final StoreUse FOOD = new Use("food",
            s -> s.has(DataComponents.FOOD) && s.has(DataComponents.CONSUMABLE) && !s.is(Items.POTION) && !s.is(Items.SUSPICIOUS_STEW) && !isHarmful(s));

    private static boolean isHarmful(ItemStack stack) {
        Consumable consumable = stack.get(DataComponents.CONSUMABLE);
        if (consumable == null) return false;
        for (var effect : consumable.onConsumeEffects()) {
            if (effect instanceof TeleportRandomlyConsumeEffect) return true;
            if (effect instanceof ApplyStatusEffectsConsumeEffect apply) {
                for (var instance : apply.effects()) {
                    if (instance.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) return true;
                }
            }
        }
        return false;
    }

    /** Shot first by ranged guards (tipped, and spectral by default). */
    public static final StoreUse TIPPED_ARROW = new Use("tipped_arrow",
            s -> s.is(Items.TIPPED_ARROW) || s.is(Items.SPECTRAL_ARROW));

    /** A drinkable potion that heals or regenerates. Splash and lingering do not count. */
    public static final StoreUse HEALING_POTION = new Use("healing_potion", s -> {
        if (!s.is(Items.POTION)) return false;
        PotionContents contents = s.get(DataComponents.POTION_CONTENTS);
        if (contents == null) return false;
        for (var effect : contents.getAllEffects()) {
            if (effect.getEffect().is(MobEffects.INSTANT_HEALTH) || effect.getEffect().is(MobEffects.REGENERATION)) return true;
        }
        return false;
    });

    /** A drinkable strength, swiftness or turtle master potion. Splash and lingering do not count. */
    public static final StoreUse COMBAT_POTION = new Use("combat_potion", s -> {
        PotionKind kind = PotionKinds.of(s);
        return kind != null && kind != PotionKind.FIRE_RESISTANCE;
    });

    /** A drinkable fire resistance potion. */
    public static final StoreUse FIRE_RESISTANCE_POTION = new Use("fire_resistance_potion", s -> PotionKinds.of(s) == PotionKind.FIRE_RESISTANCE);

    /** Same test as the gear pickup: a shield or anything that blocks attacks. */
    public static final StoreUse SPARE_SHIELD = new Use("spare_shield",
            s -> s.is(Items.SHIELD) || s.has(DataComponents.BLOCKS_ATTACKS));

    public static final List<StoreUse> ALL = List.of(FOOD, TIPPED_ARROW, HEALING_POTION, COMBAT_POTION, FIRE_RESISTANCE_POTION, SPARE_SHIELD);

    public static boolean isUseful(ItemStack stack) {
        for (StoreUse use : ALL) if (use.matches(stack)) return true;
        return false;
    }
}
