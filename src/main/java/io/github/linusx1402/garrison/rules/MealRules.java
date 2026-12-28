package io.github.linusx1402.garrison.rules;

/** When a hurt guard eats food that gives regeneration or absorption, such as a golden apple. */
public final class MealRules {
    private MealRules() {}

    /**
     * Another one only once something the last one gave is gone: the regeneration ran out or the absorption is used up.
     * Until then the guard eats plain food, or waits if it has none. Plain food is always fine.
     */
    public static boolean mayEat(boolean givesRegeneration, boolean givesAbsorption, boolean hasRegeneration, boolean hasAbsorption) {
        if (!givesRegeneration && !givesAbsorption) return true;
        return givesRegeneration && !hasRegeneration || givesAbsorption && !hasAbsorption;
    }
}
