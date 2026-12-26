package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.rules.SpearJab;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.KineticWeapon;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Guards lower a spear faster than vanilla mobs: against an enemy that runs at them the vanilla delay is longer than the
 * way in. The use starts as if it had been going on for a while; {@code GuardSpearTimeMixin} speeds the animation up to match.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class SpearSetupEvents {
    private SpearSetupEvents() {}

    @SubscribeEvent
    static void onStart(LivingEntityUseItemEvent.Start event) {
        KineticWeapon weapon = event.getItem().get(DataComponents.KINETIC_WEAPON);
        if (weapon != null && event.getEntity() instanceof Guard) event.setDuration(event.getDuration() - SpearJab.setupLead(weapon.delayTicks()));
    }
}
