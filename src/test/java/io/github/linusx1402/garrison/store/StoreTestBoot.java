package io.github.linusx1402.garrison.store;

import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Items;

/**
 * Boots the registries and binds minimal item components (stack size 64, bread is food): the real defaults need
 * data registries a plain unit test does not have. Item uses that need real components are covered by GameTests.
 */
final class StoreTestBoot {
    private static boolean done;

    private StoreTestBoot() {}

    static synchronized void boot() {
        if (done) return;
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        DataComponentMap plain = DataComponentMap.builder().set(DataComponents.MAX_STACK_SIZE, 64).build();
        DataComponentMap food = DataComponentMap.builder().set(DataComponents.MAX_STACK_SIZE, 64)
                .set(DataComponents.FOOD, new FoodProperties(5, 6.0f, false))
                .set(DataComponents.CONSUMABLE, net.minecraft.world.item.component.Consumable.builder().build()).build();
        BuiltInRegistries.ITEM.listElements().forEach(h -> h.bindComponents(h.is(Items.BREAD.builtInRegistryHolder().key()) ? food : plain));
        done = true;
    }
}
