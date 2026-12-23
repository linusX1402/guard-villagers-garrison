package io.github.linusx1402.garrison.mixin.basemod;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Why: {@code Guard.finalizeSpawn} only sets {@code spawnWithArmor}; the base mod rolls its equipment loot table on
 * the guard's first tick while the flag is set. Guards from garrison buildings get their own gear, so the flag is
 * cleared after their gear is rolled, or the base roll would replace the weapon.
 */
@Mixin(Guard.class)
public interface GuardAccessor {
    @Accessor("spawnWithArmor")
    void garrison$setSpawnWithArmor(boolean value);
}
