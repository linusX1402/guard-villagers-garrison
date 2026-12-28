package io.github.linusx1402.garrison.mixin.client;

import io.github.linusx1402.garrison.rules.SpearJab;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.KineticWeapon;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import tallestegg.guardvillagers.client.renderer.GuardRenderer;
import tallestegg.guardvillagers.client.renderer.state.GuardRenderState;
import tallestegg.guardvillagers.common.entities.Guard;

/** Why: guards lower a spear faster ({@code SpearSetupEvents}, server side); the pose has to be down when the spear can hit. */
@Mixin(GuardRenderer.class)
abstract class GuardSpearTimeMixin {
    @Inject(method = "extractRenderState(Ltallestegg/guardvillagers/common/entities/Guard;Ltallestegg/guardvillagers/client/renderer/state/GuardRenderState;F)V",
            at = @At("TAIL"))
    private void garrison$fasterSpear(Guard guard, GuardRenderState state, float partialTick, CallbackInfo ci) {
        KineticWeapon weapon = state.isUsingItem ? guard.getUseItem().get(DataComponents.KINETIC_WEAPON) : null;
        if (weapon != null) state.ticksUsingItem = SpearJab.shownTicks(guard.getTicksUsingItem(partialTick), weapon.delayTicks());
    }
}
