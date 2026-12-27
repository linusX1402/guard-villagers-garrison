package io.github.linusx1402.garrison.client.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;

/** Health for the guard screens: the client's own copy of the guard while it is loaded, else the value the screen was opened with. */
final class LiveHealth {
    private LiveHealth() {}

    /** The live value when the guard is loaded on the client and alive, else the snapshot. */
    static float pick(boolean loadedAndAlive, float live, float snapshot) {
        return loadedAndAlive ? live : snapshot;
    }

    static float health(int entityId, float snapshot) {
        LivingEntity guard = entity(entityId);
        return pick(guard != null, guard == null ? 0f : guard.getHealth(), snapshot);
    }

    static float maxHealth(int entityId, float snapshot) {
        LivingEntity guard = entity(entityId);
        return pick(guard != null, guard == null ? 0f : guard.getMaxHealth(), snapshot);
    }

    private static LivingEntity entity(int entityId) {
        Minecraft mc = Minecraft.getInstance();
        if (entityId < 0 || mc.level == null) return null;
        return mc.level.getEntity(entityId) instanceof LivingEntity living && living.isAlive() ? living : null;
    }
}
