package io.github.linusx1402.garrison.naming;

import io.github.linusx1402.garrison.GarrisonMod;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Gives every unnamed guard a generated name as its real custom name (like a name tag). Guards from garrison buildings carry
 * {@link #BUILDING_TAG} and get an epithet too. The naming waits {@link #NAME_DELAY_TICKS} ticks so that a name set by the player
 * or by a villager-names style mod wins, and it never overwrites or changes a name. {@code tickCount} restarts after a load, so
 * unnamed guards from older worlds are named shortly after they load.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class GuardNaming {
    /** Vanilla entity tag (saved with the entity) marking a guard that a garrison building spawned. */
    public static final String BUILDING_TAG = "guardvillagersgarrison.building_guard";
    public static final int NAME_DELAY_TICKS = 40;

    private GuardNaming() {}

    @SubscribeEvent
    static void onTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Guard guard) || !(guard.level() instanceof ServerLevel)) return;
        if (guard.tickCount < NAME_DELAY_TICKS || guard.hasCustomName()) return;
        nameIfUnnamed(guard);
    }

    /** Sets the generated name unless the guard already has a custom name. Returns true when it named the guard. */
    public static boolean nameIfUnnamed(Guard guard) {
        if (guard.hasCustomName()) return false;
        long seed = GuardNames.seedOf(guard.getUUID());
        String name = guard.entityTags().contains(BUILDING_TAG) ? GuardNames.withEpithet(seed) : GuardNames.firstName(seed);
        guard.setCustomName(Component.literal(name));
        return true;
    }
}
