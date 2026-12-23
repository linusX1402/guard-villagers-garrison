package io.github.linusx1402.garrison.registry;

import io.github.linusx1402.garrison.GarrisonMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModCreativeTabs {
    public static final DeferredRegister<CreativeModeTab> CREATIVE_TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, GarrisonMod.MOD_ID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> GARRISON = CREATIVE_TABS.register("garrison",
            () -> CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup." + GarrisonMod.MOD_ID))
                    .icon(() -> new ItemStack(ModItems.ORDERS_SCROLL.get()))
                    .displayItems((parameters, output) -> {
                        output.accept(ModItems.GARRISON_BOARD.get());
                        output.accept(ModItems.ORDERS_SCROLL.get());
                    })
                    .build());

    private ModCreativeTabs() {}
}
