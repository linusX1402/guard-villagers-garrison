package io.github.linusx1402.garrison.store;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.attachment.IAttachmentSerializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * What a guard waits with while it eats from its pouch with the main hand: the weapon that is put aside (possibly empty,
 * an unarmed guard eats too). {@code active} is the only sign that a meal is under way. Saved with the guard, never synced.
 */
public record StowedWeapon(boolean active, ItemStack weapon) {
    public static final StowedWeapon NONE = new StowedWeapon(false, ItemStack.EMPTY);

    private static final Logger LOGGER = LoggerFactory.getLogger(StowedWeapon.class);

    /** Reads leniently (a bad weapon is lost, the meal flag stays so the food still goes back); writes nothing when idle. */
    public static final class Serializer implements IAttachmentSerializer<StowedWeapon> {
        @Override
        public StowedWeapon read(IAttachmentHolder holder, ValueInput input) {
            if (!input.getBooleanOr("active", false)) return NONE;
            ItemStack weapon = ItemStack.EMPTY;
            try {
                weapon = input.read("weapon", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
            } catch (RuntimeException e) {
                LOGGER.warn("Unreadable stowed weapon on {}; dropped", holder, e);
            }
            return new StowedWeapon(true, weapon);
        }

        @Override
        public boolean write(StowedWeapon value, ValueOutput output) {
            if (!value.active()) return false;
            output.putBoolean("active", true);
            if (!value.weapon().isEmpty()) output.store("weapon", ItemStack.OPTIONAL_CODEC, value.weapon());
            return true;
        }
    }
}
