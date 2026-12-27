package io.github.linusx1402.garrison.mixin.basemod;

import io.github.linusx1402.garrison.store.StoreEvents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Why: when a guard turns into a zombie villager (killed by a zombie) or a witch (lightning), the base mod copies the
 * gear and calls {@code discard()} without a death drop, so no drops event runs and the store would vanish. Only these
 * two discards are hooked, never discards in general, so a guard carried off by another mod does not duplicate its store.
 */
@Mixin(Guard.class)
public abstract class GuardStoreDropMixin {
    private static final String DISCARD = "Ltallestegg/guardvillagers/common/entities/Guard;discard()V";

    /** A meal in progress ends first, so a zombie villager gets the weapon and a normal death drops it by the base rules. */
    @Inject(method = "die", at = @At("HEAD"))
    private void garrison$endMealOnDeath(net.minecraft.world.damagesource.DamageSource source, CallbackInfo ci) {
        io.github.linusx1402.garrison.ai.MainHandMeal.end((Guard) (Object) this);
    }

    @Inject(method = "thunderHit", at = @At("HEAD"))
    private void garrison$endMealOnLightning(net.minecraft.server.level.ServerLevel level, net.minecraft.world.entity.LightningBolt bolt, CallbackInfo ci) {
        io.github.linusx1402.garrison.ai.MainHandMeal.end((Guard) (Object) this);
    }

    @Inject(method = "die", at = @At(value = "INVOKE", target = DISCARD), require = 1)
    private void garrison$dropStoreOnConversion(net.minecraft.world.damagesource.DamageSource source, CallbackInfo ci) {
        StoreEvents.dropAll((Guard) (Object) this);
    }

    @Inject(method = "thunderHit", at = @At(value = "INVOKE", target = DISCARD), require = 1)
    private void garrison$dropStoreOnLightning(net.minecraft.server.level.ServerLevel level,
                                               net.minecraft.world.entity.LightningBolt bolt, CallbackInfo ci) {
        StoreEvents.dropAll((Guard) (Object) this);
    }
}
