package io.github.linusx1402.garrison.registry;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.menu.GuardMenu;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModMenus {
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, GarrisonMod.MOD_ID);

    /** The guard screen: equipment slots plus orders card. Opened only by {@code GuardScreens}. */
    public static final DeferredHolder<MenuType<?>, MenuType<GuardMenu>> GUARD =
            MENUS.register("guard", () -> IMenuTypeExtension.create(GuardMenu::client));

    private ModMenus() {}
}
