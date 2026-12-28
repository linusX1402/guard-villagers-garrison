package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.rules.MealRules;
import io.github.linusx1402.garrison.store.GuardStore;
import io.github.linusx1402.garrison.store.StoreUses;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import tallestegg.guardvillagers.common.entities.Guard;

/** Which food a guard eats next: a golden apple first, then plain food while the apple still works ({@link MealRules}). */
final class GuardMeals {
    private GuardMeals() {}

    private static boolean gives(ItemStack food, Holder<MobEffect> effect) {
        Consumable consumable = food.get(DataComponents.CONSUMABLE);
        return consumable != null && consumable.onConsumeEffects().stream()
                .anyMatch(e -> e instanceof ApplyStatusEffectsConsumeEffect apply && apply.effects().stream().anyMatch(i -> i.getEffect().is(effect)));
    }

    private static boolean isEffectFood(ItemStack food) {
        return gives(food, MobEffects.REGENERATION) || gives(food, MobEffects.ABSORPTION);
    }

    static boolean mayEat(Guard guard, ItemStack food) {
        return MealRules.mayEat(gives(food, MobEffects.REGENERATION), gives(food, MobEffects.ABSORPTION),
                guard.hasEffect(MobEffects.REGENERATION), guard.getAbsorptionAmount() > 0);
    }

    /** The pouch slot to eat from, or -1: food with regeneration or absorption if it may eat that now, else plain food. */
    static int findFood(Guard guard) {
        GuardStore store = GuardStore.of(guard);
        int plain = -1;
        for (int i = 0; i < GuardStore.SIZE; i++) {
            ItemStack stack = store.getItem(i);
            if (!StoreUses.FOOD.matches(stack)) continue;
            if (!isEffectFood(stack)) {
                if (plain < 0) plain = i;
            } else if (mayEat(guard, stack)) {
                return i;
            }
        }
        return plain;
    }

    /** Puts {@link OffhandMealGoal} in the place of the base mod's goal that eats from the off hand. */
    static void replaceOffhandGoal(Guard guard) {
        int priority = guard.goalSelector.getAvailableGoals().stream()
                .filter(g -> g.getGoal() instanceof Guard.GuardEatFoodGoal && !(g.getGoal() instanceof OffhandMealGoal))
                .mapToInt(WrappedGoal::getPriority).findFirst().orElse(-1);
        if (priority < 0) return;
        guard.goalSelector.removeAllGoals(g -> g instanceof Guard.GuardEatFoodGoal);
        guard.goalSelector.addGoal(priority, new OffhandMealGoal(guard));
    }

    /** The base mod's goal, except that it does not eat one golden apple after the other. */
    private static final class OffhandMealGoal extends Guard.GuardEatFoodGoal {
        OffhandMealGoal(Guard guard) {
            super(guard);
        }

        @Override
        public boolean canUse() {
            return super.canUse() && (guard.isUsingItem() || mayEat(guard, guard.getOffhandItem()));
        }
    }
}
