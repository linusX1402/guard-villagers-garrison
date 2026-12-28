package io.github.linusx1402.garrison.registry;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.enchant.StunnedEffect;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import org.jspecify.annotations.Nullable;

/** Keys of the custom enchantments (their data lives in the data pack), the Stunned effect and its attachments. */
public final class ModEnchantments {
    public static final ResourceKey<Enchantment> BRACE = key("brace");
    public static final ResourceKey<Enchantment> IMPALING_CHARGE = key("impaling_charge");
    public static final ResourceKey<Enchantment> FORCEFUL = key("forceful");
    public static final ResourceKey<Enchantment> HEAVY_DRAW = key("heavy_draw");
    public static final ResourceKey<Enchantment> ARMOUR_PIERCING = key("armour_piercing");
    public static final ResourceKey<Enchantment> CONCUSSIVE_GUARD = key("concussive_guard");
    public static final ResourceKey<Enchantment> GALLOPING = key("galloping");
    public static final ResourceKey<Enchantment> LEAPING = key("leaping");
    public static final ResourceKey<Enchantment> FORDING = key("fording");
    public static final ResourceKey<Enchantment> WAR_BARDING = key("war_barding");

    public static final DeferredRegister<MobEffect> MOB_EFFECTS =
            DeferredRegister.create(Registries.MOB_EFFECT, GarrisonMod.MOD_ID);
    public static final DeferredHolder<MobEffect, StunnedEffect> STUNNED =
            MOB_EFFECTS.register("stunned", StunnedEffect::new);

    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, GarrisonMod.MOD_ID);

    /** Game time until which the entity cannot be stunned again. Not saved. */
    public static final Supplier<AttachmentType<Long>> STUN_IMMUNE_UNTIL = ATTACHMENTS.register("stun_immune_until",
            () -> AttachmentType.builder(() -> 0L).build());

    /** Game time until which this blocker's Concussive Guard cannot trigger. Not saved. */
    public static final Supplier<AttachmentType<Long>> CONCUSSIVE_COOLDOWN_UNTIL = ATTACHMENTS.register(
            "concussive_cooldown_until", () -> AttachmentType.builder(() -> 0L).build());

    private ModEnchantments() {}

    public static void register(IEventBus modBus) {
        MOB_EFFECTS.register(modBus);
        ATTACHMENTS.register(modBus);
    }

    private static ResourceKey<Enchantment> key(String id) {
        return ResourceKey.create(Registries.ENCHANTMENT, Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, id));
    }

    public static Optional<Holder.Reference<Enchantment>> holder(RegistryAccess access, ResourceKey<Enchantment> key) {
        return access.lookupOrThrow(Registries.ENCHANTMENT).get(key);
    }

    /** Level of the enchantment on the stack; 0 for no stack, an empty stack or an enchantment that is not loaded. */
    public static int level(Level level, ResourceKey<Enchantment> key, @Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) return 0;
        return holder(level.registryAccess(), key)
                .map(h -> EnchantmentHelper.getItemEnchantmentLevel(h, stack))
                .orElse(0);
    }
}
