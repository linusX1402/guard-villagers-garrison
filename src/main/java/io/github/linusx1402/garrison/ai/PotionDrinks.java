package io.github.linusx1402.garrison.ai;

import net.minecraft.world.entity.LivingEntity;
import tallestegg.guardvillagers.common.entities.Guard;

/** Combat and fire resistance drinks (S5, S6 fill it in). */
public final class PotionDrinks {
    private PotionDrinks() {}

    public static void install(Guard guard) {}

    public static boolean vetoes(Guard guard, LivingEntity target) { return false; }

    public static boolean isDrinking(Guard guard) { return false; }

    public static boolean isFireDrink(Guard guard) { return false; }
}
