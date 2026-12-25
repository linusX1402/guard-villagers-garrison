package io.github.linusx1402.garrison.client.screen;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.network.GuardEntry;
import io.github.linusx1402.garrison.network.GuardEquipment;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.slf4j.Logger;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * A small framed 3D view of a guard with the armour and weapons it carries, drawn like the smithing table's armour
 * stand. The guard is a client-only stand-in entity that is never added to the level: its equipment comes from the real
 * entity when the client has it loaded, else from the snapshot. It only idles (slow sway around a three-quarter view,
 * a little head turn and nod); it never follows the mouse. Not focusable.
 */
final class GuardPreviewWidget extends AbstractWidget {
    private static final Logger LOG = LogUtils.getLogger();
    /** One stand-in per guard (entity id); dropped with {@link #clearCache()} when the screen closes. */
    private static final Map<Integer, Standin> CACHE = new HashMap<>();
    private static boolean failed;

    /** Three-quarter front view, degrees added to the body yaw (180 = facing the viewer). */
    private static final float VIEW_YAW = 28.0F;
    private static final float SWAY_DEG = 9.0F;
    private static final float HEAD_TURN_DEG = 7.0F;
    private static final float HEAD_NOD_DEG = 3.0F;
    private static final float TILT_RAD = 0.12F;

    private final GuardEntry guard;

    GuardPreviewWidget(int x, int y, int width, int height, GuardEntry guard) {
        super(x, y, width, height, Component.translatable("screen.guardvillagersgarrison.guard.preview", GuardPanel.guardName(guard)));
        this.guard = guard;
        this.active = false;
    }

    /** Drops every stand-in; call from {@code Screen.removed()}. */
    static void clearCache() {
        CACHE.clear();
    }

    /** A stand-in and the look it currently shows. */
    private static final class Standin {
        final ClientLevel level;
        final Guard entity;
        GuardEquipment shown;

        Standin(ClientLevel level, Guard entity) {
            this.level = level;
            this.entity = entity;
        }
    }

    private Standin standin(Minecraft mc) {
        if (failed || mc.level == null) return null;
        Standin s = CACHE.get(guard.entityId());
        if (s != null && s.level != mc.level) {
            CACHE.remove(guard.entityId());
            s = null;
        }
        if (s == null) {
            try {
                Guard entity = GuardEntityType.GUARD.get().create(mc.level, EntitySpawnReason.LOAD);
                if (entity == null) throw new IllegalStateException("guard type did not create an entity");
                // The renderer needs an id; a negative one can never be a real entity id and the entity is not in the level.
                entity.setId(-1_000_000 - guard.entityId());
                s = new Standin(mc.level, entity);
                CACHE.put(guard.entityId(), s);
            } catch (RuntimeException e) {
                failed = true;
                LOG.warn("Cannot build the guard preview, it stays empty", e);
                return null;
            }
        }
        refresh(mc, s);
        return s;
    }

    /** Copies the look from the real guard if the client has it, else from the snapshot; only touches changed slots. */
    private void refresh(Minecraft mc, Standin s) {
        GuardEquipment look = guard.equipment();
        if (mc.level.getEntity(guard.entityId()) instanceof Guard real && real.isAlive()) {
            look = new GuardEquipment(real.getVariant() == null ? "" : real.getVariant(),
                    real.getItemBySlot(EquipmentSlot.HEAD), real.getItemBySlot(EquipmentSlot.CHEST),
                    real.getItemBySlot(EquipmentSlot.LEGS), real.getItemBySlot(EquipmentSlot.FEET),
                    real.getItemBySlot(EquipmentSlot.MAINHAND), real.getItemBySlot(EquipmentSlot.OFFHAND));
        }
        if (look.equals(s.shown)) return;
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
                EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};
        List<ItemStack> stacks = look.stacks();
        for (int i = 0; i < slots.length; i++) {
            s.entity.setItemSlot(slots[i], stacks.get(i).copy());
        }
        if (!look.variant().isEmpty()) s.entity.setVariant(look.variant());
        // Keep an immutable copy so later changes to the live stacks are noticed by equals().
        s.shown = new GuardEquipment(look.variant(), look.head().copy(), look.chest().copy(), look.legs().copy(),
                look.feet().copy(), look.mainHand().copy(), look.offHand().copy());
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
        graphics.blitSprite(GuiPipeline.TEXTURED, Theme.INSET, getX(), getY(), width, height);
        Minecraft mc = Minecraft.getInstance();
        Standin s = standin(mc);
        if (s == null) return;

        int x0 = getX() + 2, y0 = getY() + 2, x1 = getX() + width - 2, y1 = getY() + height - 2;
        EntityRenderer<? super Entity, ?> renderer = mc.getEntityRenderDispatcher().getRenderer(s.entity);
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        EntityRenderState state = renderer.createRenderState(s.entity, partial);
        state.shadowPieces.clear();
        state.outlineColor = 0;
        // The stand-in is no follower: the follow icon never shows above the preview.
        ((io.github.linusx1402.garrison.client.highlight.MarkerCarrier) state).garrison$setFollowMarker(false);
        float time = mc.level.getGameTime() + partial;
        state.ageInTicks = time;
        if (state instanceof LivingEntityRenderState living) {
            living.boundingBoxWidth /= living.scale;
            living.boundingBoxHeight /= living.scale;
            living.eyeHeight /= living.scale;
            living.scale = 1.0F;
            living.walkAnimationPos = 0.0F;
            living.walkAnimationSpeed = 0.0F;
            living.bodyRot = 180.0F + VIEW_YAW + SWAY_DEG * (float) Math.sin(time * 0.06F);
            living.yRot = HEAD_TURN_DEG * (float) Math.sin(time * 0.09F + 1.0F);
            living.xRot = HEAD_NOD_DEG * (float) Math.sin(time * 0.07F + 2.0F);
        }
        float blocks = Math.max(0.5F, state.boundingBoxHeight);
        float size = (y1 - y0) / (blocks * 1.25F);
        Quaternionf tilt = new Quaternionf().rotateX(TILT_RAD);
        Quaternionf rotation = new Quaternionf().rotateZ((float) Math.PI).mul(tilt);
        graphics.enableScissor(getX() + 1, getY() + 1, getX() + width - 1, getY() + height - 1);
        graphics.entity(state, size, new Vector3f(0.0F, blocks / 2.0F + 0.0625F, 0.0F), rotation, tilt, x0, y0, x1, y1);
        graphics.disableScissor();
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
    }
}
