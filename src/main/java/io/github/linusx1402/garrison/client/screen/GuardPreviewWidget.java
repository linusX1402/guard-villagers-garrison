package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.screen.preview.MountedPreviewState;
import io.github.linusx1402.garrison.client.screen.preview.PreviewLayout;
import io.github.linusx1402.garrison.client.screen.preview.PreviewStandIns;
import io.github.linusx1402.garrison.client.screen.preview.PreviewSubject;
import io.github.linusx1402.garrison.network.GuardEntry;
import io.github.linusx1402.garrison.network.PersonalRow;
import io.github.linusx1402.garrison.network.RideInfo;
import io.github.linusx1402.garrison.network.RidePartner;
import io.github.linusx1402.garrison.rules.MountKind;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.EquineRenderState;
import net.minecraft.client.renderer.entity.state.CamelRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * A framed 3D view of a guard with the armour and weapons it carries, drawn like the smithing table's armour stand. A
 * guard that rides its own horse, donkey, mule or camel is drawn together with the mount and, on a camel, both riders,
 * in one picture (see {@link MountedPreviewState}), so the far leg of a rider is hidden behind the animal. The guards and
 * mounts are client-only stand-ins that are never added to the level ({@link PreviewStandIns}): their look comes from the
 * real entity when the client has it loaded, else from the snapshot. It only idles (slow sway around a three-quarter
 * view, a little head turn and nod); it never follows the mouse. Not focusable. Any size works: the picture is scaled
 * from the bounding box of the mount and its riders.
 */
final class GuardPreviewWidget extends AbstractWidget {
    /** Three-quarter front view, degrees added to the body yaw (180 = facing the viewer). */
    private static final float VIEW_YAW = 28.0F;
    private static final float SWAY_DEG = 9.0F;
    private static final float HEAD_TURN_DEG = 7.0F;
    private static final float HEAD_NOD_DEG = 3.0F;
    private static final float TILT_RAD = 0.12F;
    private static final int TAG_MARGIN = 3;

    private final PreviewSubject subject;
    private boolean seatTags;

    GuardPreviewWidget(int x, int y, int width, int height, GuardEntry guard) {
        this(x, y, width, height, subjectOf(guard));
    }

    GuardPreviewWidget(int x, int y, int width, int height, PreviewSubject subject) {
        super(x, y, width, height, Component.translatable("screen.guardvillagersgarrison.guard.preview", subject.label()));
        this.subject = subject;
        this.active = false;
    }

    /** The preview data of a desk entry. */
    static PreviewSubject subjectOf(GuardEntry guard) {
        return new PreviewSubject(guard.entityId(), GuardPanel.guardName(guard).getString(), guard.gender(), guard.equipment(),
                Optional.of(guard.vitals()), guard.status().ride());
    }

    /** The preview data of a Personal Guards row; empty while the guard is not loaded (the server sends no look then). */
    static Optional<PreviewSubject> subjectOf(PersonalRow row) {
        if (!row.loaded() || row.equipment().isEmpty()) return Optional.empty();
        return Optional.of(new PreviewSubject(row.entityId(), GuardPanel.label(row.name(), row.assignment().number()), row.gender(),
                row.equipment().get(), row.vitals(), row.ride()));
    }

    /** Shows "Front" and "Back" tags with the names of the riders when two guards share a mount. */
    GuardPreviewWidget showSeatTags(boolean show) {
        this.seatTags = show;
        return this;
    }

    /** Drops every stand-in; call from {@code Screen.removed()}. */
    static void clearCache() {
        PreviewStandIns.clear();
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
        graphics.blitSprite(GuiPipeline.TEXTURED, Theme.INSET, getX(), getY(), width, height);
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        float time = mc.level.getGameTime() + partial;
        graphics.enableScissor(getX() + 1, getY() + 1, getX() + width - 1, getY() + height - 1);
        if (subject.ride().isEmpty() || !drawMounted(graphics, mc, subject.ride().get(), partial, time)) {
            drawAlone(graphics, mc, partial, time);
        }
        graphics.disableScissor();
    }

    /** The state of a stand-in with the idle pose: no scale, no walking, facing the view with a slow sway. */
    private static EntityRenderState stateOf(Minecraft mc, Entity entity, float partial, float time, float phase) {
        EntityRenderer<? super Entity, ?> renderer = mc.getEntityRenderDispatcher().getRenderer(entity);
        EntityRenderState state = renderer.createRenderState(entity, partial);
        state.shadowPieces.clear();
        state.outlineColor = 0;
        // The stand-in is no follower: the follow icon never shows above the preview.
        ((io.github.linusx1402.garrison.client.highlight.MarkerCarrier) state).garrison$setFollowMarker(false);
        state.ageInTicks = time;
        if (state instanceof LivingEntityRenderState living) {
            living.boundingBoxWidth /= living.scale;
            living.boundingBoxHeight /= living.scale;
            living.eyeHeight /= living.scale;
            living.scale = 1.0F;
            living.walkAnimationPos = 0.0F;
            living.walkAnimationSpeed = 0.0F;
            living.bodyRot = bodyRot(time);
            living.yRot = HEAD_TURN_DEG * (float) Math.sin(time * 0.09F + 1.0F + phase);
            living.xRot = HEAD_NOD_DEG * (float) Math.sin(time * 0.07F + 2.0F + phase);
        }
        return state;
    }

    private static float bodyRot(float time) {
        return 180.0F + VIEW_YAW + SWAY_DEG * (float) Math.sin(time * 0.06F);
    }

    /** A guard on foot (or whose mount cannot be built): exactly the single picture the preview always had. */
    private void drawAlone(GuiGraphicsExtractor graphics, Minecraft mc, float partial, float time) {
        Guard guard = PreviewStandIns.guard(mc, subject.entityId(), subject.equipment());
        if (guard == null) return;
        EntityRenderState state = stateOf(mc, guard, partial, time, 0.0F);
        int x0 = getX() + 2, y0 = getY() + 2, x1 = getX() + width - 2, y1 = getY() + height - 2;
        float blocks = Math.max(0.5F, state.boundingBoxHeight);
        float size = (y1 - y0) / (blocks * 1.25F);
        Quaternionf tilt = new Quaternionf().rotateX(TILT_RAD);
        Quaternionf rotation = new Quaternionf().rotateZ((float) Math.PI).mul(tilt);
        graphics.entity(state, size, new Vector3f(0.0F, blocks / 2.0F + 0.0625F, 0.0F), rotation, tilt, x0, y0, x1, y1);
    }

    /** One rider of the picture: who it is, and its stand-in. */
    private record Rider(String label, Guard entity) {}

    /** The mount with its riders in one pass; false when something cannot be built (the caller draws the guard alone). */
    private boolean drawMounted(GuiGraphicsExtractor graphics, Minecraft mc, RideInfo ride, float partial, float time) {
        AbstractHorse mount = PreviewStandIns.mount(mc, ride.mountId(), ride.mount());
        Guard self = PreviewStandIns.guard(mc, subject.entityId(), subject.equipment());
        if (mount == null || self == null) return false;
        MountKind kind = ride.mount().kind();
        // Seats, front first. A guard in the back seat with nobody drawn in front still sits behind.
        Rider me = new Rider(subject.label(), self);
        List<Rider> riders = new ArrayList<>(2);
        Optional<RidePartner> partner = kind.seats() >= 2 ? ride.partner() : Optional.empty();
        if (partner.isPresent()) {
            RidePartner p = partner.get();
            Guard other = PreviewStandIns.guard(mc, p.entityId(), p.equipment());
            if (other == null) return false;
            Rider them = new Rider(GuardPanel.label(p.name(), 0), other);
            if (ride.front()) {
                riders.add(me);
                riders.add(them);
            } else {
                riders.add(them);
                riders.add(me);
            }
        } else {
            riders.add(me);
        }
        int seatOf = partner.isPresent() || ride.front() ? 0 : Math.min(1, kind.seats() - 1);

        EntityRenderState mountState = stateOf(mc, mount, partial, time, 3.0F);
        if (mountState instanceof EquineRenderState equine) equine.isRidden = true;
        if (mountState instanceof CamelRenderState camel) camel.isRidden = true;
        List<EntityRenderState> riderStates = new ArrayList<>(riders.size());
        float seatY = (float) (mount.getPassengerRidingPosition(riders.get(0).entity()).y - mount.getY());
        float lift = (float) riders.get(0).entity().getVehicleAttachmentPoint(mount).y;
        for (Rider r : riders) {
            EntityRenderState s = stateOf(mc, r.entity(), partial, time, 0.0F);
            if (s instanceof HumanoidRenderState human) human.isPassenger = true;
            riderStates.add(s);
        }
        List<PreviewLayout.Box> boxes = PreviewLayout.boxes(kind, riders.size(), seatY, lift, mountState.boundingBoxHeight,
                riderStates.get(0).boundingBoxHeight);
        // A lone back rider sits in the second seat of a camel.
        if (riders.size() == 1 && seatOf == 1) {
            PreviewLayout.Box b = boxes.get(1);
            boxes.set(1, new PreviewLayout.Box(b.x(), b.y(), PreviewLayout.seatZ(kind, 1), b.radius(), b.height()));
        }
        int x0 = getX() + 2, y0 = getY() + 2, x1 = getX() + width - 2, y1 = getY() + height - 2;
        PreviewLayout.Fit fit = PreviewLayout.fit(boxes, x1 - x0, y1 - y0);

        // Offsets turn with the body yaw: the mount's own forward is (-sin yaw, cos yaw).
        float yaw = (float) Math.toRadians(bodyRot(time));
        List<MountedPreviewState.Part> parts = new ArrayList<>(riders.size() + 1);
        parts.add(new MountedPreviewState.Part(light(mountState), new Vector3f()));
        for (int i = 0; i < riderStates.size(); i++) {
            PreviewLayout.Box b = boxes.get(i + 1);
            parts.add(new MountedPreviewState.Part(light(riderStates.get(i)), new Vector3f(b.x(), b.y(), b.z()).rotateY(-yaw)));
        }
        Quaternionf tilt = new Quaternionf().rotateX(TILT_RAD);
        Quaternionf rotation = new Quaternionf().rotateZ((float) Math.PI).mul(tilt);
        graphics.submitPictureInPictureRenderState(new MountedPreviewState(parts, new Vector3f(0.0F, fit.centreY(), 0.0F), rotation, tilt,
                x0, y0, x1, y1, fit.scale(), new ScreenRectangle(getX() + 1, getY() + 1, width - 2, height - 2)));

        if (seatTags && kind.seats() >= 2) drawSeatTags(graphics, riders, seatOf);
        return true;
    }

    private static EntityRenderState light(EntityRenderState state) {
        state.lightCoords = 15728880;
        return state;
    }

    /** "Front: name" over "Back: name" in the lower corner; with one rider only its own seat. */
    private void drawSeatTags(GuiGraphicsExtractor graphics, List<Rider> riders, int ownSeat) {
        var font = Minecraft.getInstance().font;
        int room = width - 2 * TAG_MARGIN;
        int lineH = 9;
        int y = getY() + height - TAG_MARGIN - lineH * riders.size();
        for (int i = 0; i < riders.size(); i++) {
            int seat = riders.size() == 1 ? ownSeat : i;
            Component tag = Component.translatable(seat == 0 ? "screen.guardvillagersgarrison.guard.preview.front"
                    : "screen.guardvillagersgarrison.guard.preview.back", riders.get(i).label());
            graphics.text(font, Ui.fit(tag, font, room), getX() + TAG_MARGIN, y + i * lineH, 0xFFFFFFFF, true);
        }
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
    }
}
