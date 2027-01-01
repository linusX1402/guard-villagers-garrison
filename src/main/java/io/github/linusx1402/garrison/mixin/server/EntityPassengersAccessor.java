package io.github.linusx1402.garrison.mixin.server;

import com.google.common.collect.ImmutableList;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Lets {@link io.github.linusx1402.garrison.ai.Seats} reorder a mount's passengers without a dismount. */
@Mixin(Entity.class)
public interface EntityPassengersAccessor {
    @Accessor("passengers")
    void garrison$setPassengers(ImmutableList<Entity> passengers);
}
