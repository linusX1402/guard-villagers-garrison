package io.github.linusx1402.garrison.registry;

import io.github.linusx1402.garrison.GarrisonMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.CreativeModeTab;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModCreativeTabs {
    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, GarrisonMod.MOD_ID);

    private ModCreativeTabs() {}
}
