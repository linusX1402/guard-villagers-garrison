package io.github.linusx1402.garrison.mixin.compat;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.Collection;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.world.item.enchantment.Enchantment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

/**
 * Why: Enchanting Infuser divides its maximum price by the summed cost of the vanilla enchantments an item can take.
 * Horse armour takes none, so that is a division by zero and every enchantment costs 2147483647 levels. For such an item
 * all its enchantments count instead (an empty namespace list, the same as {@code scale_costs_by_vanilla_only = false}).
 * Optional: skipped without that mod, and also when a later version of it no longer has this method.
 */
@Pseudo
@Mixin(targets = "fuzs.enchantinginfuser.common.util.EnchantmentCostHelper", remap = false)
public abstract class InfuserCostMixin {
    @WrapMethod(method = "getScalingEnchantmentCosts", require = 0)
    private static int garrison$scaleWithoutVanillaEnchantments(Collection<Holder<Enchantment>> enchantments,
            Collection<String> namespaces, Operation<Integer> original) {
        int costs = original.call(enchantments, namespaces);
        return costs > 0 || namespaces.isEmpty() ? costs : original.call(enchantments, Set.of());
    }
}
