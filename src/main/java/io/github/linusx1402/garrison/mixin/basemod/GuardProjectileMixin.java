package io.github.linusx1402.garrison.mixin.basemod;

import io.github.linusx1402.garrison.ai.TippedAmmo;
import io.github.linusx1402.garrison.store.GuardStore;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import tallestegg.guardvillagers.common.entities.Guard;

/** Bow and crossbow guards use a tipped or spectral arrow from their pouch first. */
@Mixin(Guard.class)
public abstract class GuardProjectileMixin {
    /**
     * Why: the base mod hands out the held projectile or an endless plain arrow here, once per bow shot and once per
     * crossbow load. Returning a separate count-1 copy keeps the pouch stack intact when vanilla shrinks the result.
     */
    @Inject(method = "getProjectile", at = @At("HEAD"), cancellable = true)
    private void garrison$tippedFirst(ItemStack weapon, CallbackInfoReturnable<ItemStack> cir) {
        Guard guard = (Guard) (Object) this;
        if (guard.level().isClientSide()) return;
        ItemStack arrow = TippedAmmo.forShot(weapon, GuardStore.of(guard));
        if (arrow.isEmpty() && TippedAmmo.usesPouchAmmo(weapon.getItem())) arrow = TippedAmmo.takeFromOffHand(guard);
        if (!arrow.isEmpty()) cir.setReturnValue(arrow);
    }
}
