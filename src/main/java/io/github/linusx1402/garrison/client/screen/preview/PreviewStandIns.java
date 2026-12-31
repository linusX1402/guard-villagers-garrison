package io.github.linusx1402.garrison.client.screen.preview;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.network.GuardEquipment;
import io.github.linusx1402.garrison.network.MountLook;
import io.github.linusx1402.garrison.rules.MountKind;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.animal.equine.Variant;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.slf4j.Logger;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Client-only stand-in entities for the 3D preview: guards, horses, donkeys, mules and camels that are created but never
 * added to the level (and never ride: the preview positions them itself). One per real entity id, dropped with
 * {@link #clear()} when the screen closes or the world changes. A stand-in only changes when its look changed.
 */
@OnlyIn(Dist.CLIENT)
public final class PreviewStandIns {
    private static final Logger LOG = LogUtils.getLogger();
    private static final Map<Integer, Held<Guard, GuardEquipment>> GUARDS = new HashMap<>();
    private static final Map<Integer, Held<AbstractHorse, MountLook>> MOUNTS = new HashMap<>();
    private static boolean failed;

    private PreviewStandIns() {}

    private static final class Held<E, L> {
        final ClientLevel level;
        final E entity;
        final MountKind kind;
        @Nullable L shown;

        Held(ClientLevel level, E entity, @Nullable MountKind kind) {
            this.level = level;
            this.entity = entity;
            this.kind = kind;
        }
    }

    /** Drops every stand-in. */
    public static void clear() {
        GUARDS.clear();
        MOUNTS.clear();
    }

    /** The stand-in of this guard wearing this look; null if it cannot be built. */
    public static @Nullable Guard guard(Minecraft mc, int entityId, GuardEquipment snapshot) {
        if (failed || mc.level == null) return null;
        Held<Guard, GuardEquipment> held = GUARDS.get(entityId);
        if (held != null && held.level != mc.level) {
            GUARDS.remove(entityId);
            held = null;
        }
        if (held == null) {
            try {
                Guard entity = GuardEntityType.GUARD.get().create(mc.level, EntitySpawnReason.LOAD);
                if (entity == null) throw new IllegalStateException("guard type did not create an entity");
                // The renderer needs an id; a negative one can never be a real entity id and the entity is not in the level.
                entity.setId(-1_000_000 - entityId);
                held = new Held<>(mc.level, entity, null);
                GUARDS.put(entityId, held);
            } catch (RuntimeException e) {
                failed = true;
                LOG.warn("Cannot build the guard preview, it stays empty", e);
                return null;
            }
        }
        GuardEquipment look = snapshot;
        if (mc.level.getEntity(entityId) instanceof Guard real && real.isAlive()) {
            look = new GuardEquipment(real.getVariant() == null ? "" : real.getVariant(),
                    real.getItemBySlot(EquipmentSlot.HEAD), real.getItemBySlot(EquipmentSlot.CHEST),
                    real.getItemBySlot(EquipmentSlot.LEGS), real.getItemBySlot(EquipmentSlot.FEET),
                    real.getItemBySlot(EquipmentSlot.MAINHAND), real.getItemBySlot(EquipmentSlot.OFFHAND));
        }
        if (!look.equals(held.shown)) {
            EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
                    EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};
            var stacks = look.stacks();
            for (int i = 0; i < slots.length; i++) {
                held.entity.setItemSlot(slots[i], stacks.get(i).copy());
            }
            if (!look.variant().isEmpty()) held.entity.setVariant(look.variant());
            // Keep an immutable copy so later changes to the live stacks are noticed by equals().
            held.shown = new GuardEquipment(look.variant(), look.head().copy(), look.chest().copy(), look.legs().copy(),
                    look.feet().copy(), look.mainHand().copy(), look.offHand().copy());
        }
        return held.entity;
    }

    /** The stand-in of the mount with this look (kind, colour, armour, saddle); null if it cannot be built. */
    public static @Nullable AbstractHorse mount(Minecraft mc, int mountId, MountLook look) {
        if (failed || mc.level == null) return null;
        Held<AbstractHorse, MountLook> held = MOUNTS.get(mountId);
        if (held != null && (held.level != mc.level || held.kind != look.kind())) {
            MOUNTS.remove(mountId);
            held = null;
        }
        if (held == null) {
            try {
                EntityType<? extends AbstractHorse> type = typeOf(look.kind());
                AbstractHorse entity = type.create(mc.level, EntitySpawnReason.LOAD);
                if (entity == null) throw new IllegalStateException("mount type did not create an entity");
                entity.setId(-2_000_000 - mountId);
                held = new Held<>(mc.level, entity, look.kind());
                MOUNTS.put(mountId, held);
            } catch (RuntimeException e) {
                failed = true;
                LOG.warn("Cannot build the mount preview, it stays empty", e);
                return null;
            }
        }
        if (!look.equals(held.shown)) {
            apply(held.entity, look);
            held.shown = look;
        }
        return held.entity;
    }

    private static EntityType<? extends AbstractHorse> typeOf(MountKind kind) {
        return switch (kind) {
            case HORSE -> EntityTypes.HORSE;
            case DONKEY -> EntityTypes.DONKEY;
            case MULE -> EntityTypes.MULE;
            case CAMEL -> EntityTypes.CAMEL;
        };
    }

    private static void apply(AbstractHorse mount, MountLook look) {
        mount.setItemSlot(EquipmentSlot.SADDLE, look.saddled() ? new ItemStack(Items.SADDLE) : ItemStack.EMPTY);
        mount.setItemSlot(EquipmentSlot.BODY, look.armour().copy());
        if (mount instanceof Horse horse) setHorseLook(horse, look.variant());
    }

    private static Field variantField;

    /** The colour has a public component; the markings share one private synched int, set by reflection (none if that fails). */
    private static void setHorseLook(Horse horse, int packed) {
        horse.setComponent(DataComponents.HORSE_VARIANT, Variant.byId(packed & 0xFF));
        try {
            if (variantField == null) {
                variantField = Horse.class.getDeclaredField("DATA_ID_TYPE_VARIANT");
                variantField.setAccessible(true);
            }
            @SuppressWarnings("unchecked")
            var accessor = (net.minecraft.network.syncher.EntityDataAccessor<Integer>) variantField.get(null);
            horse.getEntityData().set(accessor, packed & 0xFFFF);
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOG.debug("Horse markings are not shown in the preview", e);
        }
    }
}
