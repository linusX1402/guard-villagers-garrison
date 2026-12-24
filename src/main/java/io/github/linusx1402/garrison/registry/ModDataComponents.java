package io.github.linusx1402.garrison.registry;

import io.github.linusx1402.garrison.GarrisonMod;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Unit;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModDataComponents {
    public static final DeferredRegister.DataComponents DATA_COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, GarrisonMod.MOD_ID);

    /** Territory the orders scroll currently draws into. Never set together with {@link #ACTIVE_CAMP}. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<UUID>> ACTIVE_TERRITORY =
            DATA_COMPONENTS.registerComponentType("active_territory",
                    b -> b.persistent(UUIDUtil.CODEC).networkSynchronized(UUIDUtil.STREAM_CODEC));

    /**
     * Marker (M4-S3): the orders scroll draws into its holder's own camp. Never set together with {@link #ACTIVE_TERRITORY};
     * cleared by the orders sync when the holder has no camp.
     */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<Unit>> ACTIVE_CAMP =
            DATA_COMPONENTS.registerComponentType("active_camp",
                    b -> b.persistent(Unit.CODEC).networkSynchronized(StreamCodec.unit(Unit.INSTANCE)));

    private ModDataComponents() {}
}
