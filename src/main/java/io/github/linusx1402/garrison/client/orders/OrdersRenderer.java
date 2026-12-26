package io.github.linusx1402.garrison.client.orders;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.linusx1402.garrison.GarrisonMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import java.util.ArrayList;
import java.util.List;
import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.Territory;
import net.minecraft.network.chat.Component;
import net.minecraft.util.LightCoordsUtil;
import org.jetbrains.annotations.Nullable;

/**
 * Draws the preview through the 26.4 hooks: geometry is built in {@link ExtractLevelRenderStateEvent} and stored in
 * the level render state, then submitted in {@link SubmitCustomGeometryEvent} (translucent fills, then lines).
 * Nothing is built unless a ready orders scroll is in hand or a guard is selected with it.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.CLIENT)
public final class OrdersRenderer {
    private static final ContextKey<List<Scene>> SCENE = new ContextKey<>(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "orders_preview"));

    private static final ContextKey<List<Label>> LABELS = new ContextKey<>(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "orders_labels"));
    /** Labels are drawn within this many blocks of the camera. */
    private static final double LABEL_RANGE = 32;
    private static final double POST_LABEL_Y = 2.4;
    private static final double ROUTE_LABEL_Y = 1.4;
    /** Area names hang this far above the player's block height, clamped into the area's own height range. */
    private static final double AREA_LABEL_Y = 2.4;

    /** A floating name: the point it hangs above (centre of the block, already lifted) and its text. */
    record Label(double x, double y, double z, Component text) {}

    private OrdersRenderer() {}

    /** Label size factor: grows with distance so a name stays readable out to {@link #LABEL_RANGE} (1 up close, 3 far). */
    static float labelScale(double dist) {
        return (float) Math.min(3, Math.max(1, dist / 8));
    }

    /**
     * Names of the active territory's areas (above the centre, at the player's height clamped into the area), posts
     * and routes (first point), within range of the player.
     */
    static List<Label> labels(Territory territory, double px, double py, double pz) {
        return labels(territory, true, px, py, pz);
    }

    static List<Label> labels(Territory territory, boolean areaLabels, double px, double py, double pz) {
        List<Label> out = new ArrayList<>();
        double max = LABEL_RANGE * LABEL_RANGE;
        for (int i = 0; areaLabels && i < territory.areas().size(); i++) {
            AreaEntry area = territory.areas().get(i);
            int[] b = area.area().bounds();
            double y = Math.max(b[1], Math.min(b[4], Math.floor(py))) + AREA_LABEL_Y;
            Label l = new Label((b[0] + b[3] + 1) / 2.0, y, (b[2] + b[5] + 1) / 2.0,
                    Component.literal(DisplayNames.area(area.name(), i)));
            if (near(l, px, py, pz, max)) out.add(l);
        }
        for (int i = 0; i < territory.posts().size(); i++) {
            Post post = territory.posts().get(i);
            Label l = new Label(post.pos().getX() + 0.5, post.pos().getY() + POST_LABEL_Y, post.pos().getZ() + 0.5,
                    Component.literal(DisplayNames.post(post.name(), i)));
            if (near(l, px, py, pz, max)) out.add(l);
        }
        for (int i = 0; i < territory.routes().size(); i++) {
            PatrolRoute route = territory.routes().get(i);
            if (route.points().isEmpty()) continue;
            var first = route.points().get(0);
            Label l = new Label(first.getX() + 0.5, first.getY() + ROUTE_LABEL_Y, first.getZ() + 0.5,
                    Component.literal(DisplayNames.route(route.name(), i)));
            if (near(l, px, py, pz, max)) out.add(l);
        }
        return out;
    }

    private static boolean near(Label l, double px, double py, double pz, double maxSq) {
        double dx = l.x() - px, dy = l.y() - py, dz = l.z() - pz;
        return dx * dx + dy * dy + dz * dz <= maxSq;
    }

    @SubscribeEvent
    static void extract(ExtractLevelRenderStateEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        float partial = event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        OrdersClient.Eval eval = OrdersClient.INSTANCE.evaluate(partial);
        Vec3 at = mc.player.position();
        List<Scene> scenes = eval == null ? new ArrayList<>()
                : PreviewScenes.INSTANCE.frame(eval, OrdersClient.INSTANCE.state, mc.level.getGameTime(), at.x, at.y, at.z);
        // A camp's one area cannot be renamed, so it gets no "Area 1" label; its posts keep theirs.
        List<Label> labels = eval == null ? new ArrayList<>() : labels(eval.held().active(), !eval.held().drawsCamp(), at.x, at.y, at.z);
        // The selected guard's home needs no active territory.
        GuardPreview.INSTANCE.add(scenes, labels, partial, at);
        // The ride-blocker highlight draws without the scroll in hand; with it, aiming at a blocker names its reason.
        var blockers = io.github.linusx1402.garrison.client.RideBlockersState.drawn();
        if (blockers != null) {
            scenes.add(RideBlockerScenes.build(blockers));
            if (eval != null && eval.hit() != null) {
                var p = eval.hit().getBlockPos();
                Component why = RideBlockerScenes.reasonAt(blockers, p);
                if (why != null) labels.add(new Label(p.getX() + 0.5, p.getY() + 1.6, p.getZ() + 0.5, why));
            }
        }
        if (!scenes.isEmpty()) event.getRenderState().setRenderData(SCENE, scenes);
        if (!labels.isEmpty()) event.getRenderState().setRenderData(LABELS, labels);
    }

    @SubscribeEvent
    static void submit(SubmitCustomGeometryEvent event) {
        @Nullable List<Scene> scenes = event.getLevelRenderState().getRenderData(SCENE);
        Vec3 cam = event.getLevelRenderState().cameraRenderState.pos;
        PoseStack poseStack = event.getPoseStack();
        @Nullable List<Label> labels = event.getLevelRenderState().getRenderData(LABELS);
        if (labels != null) {
            // Vanilla name tags: submitNameTag lifts the text 0.5 above the pose, turns it to face the camera, and
            // draws a dark background; seeThrough = false keeps normal depth testing.
            for (Label l : labels) {
                poseStack.pushPose();
                double dx = l.x() - cam.x, dy = l.y() - cam.y, dz = l.z() - cam.z;
                poseStack.translate(dx, dy - 0.5, dz);
                float scale = labelScale(Math.sqrt(dx * dx + dy * dy + dz * dz));
                poseStack.scale(scale, scale, scale);
                event.getSubmitNodeCollector().submitNameTag(poseStack, Vec3.ZERO, 0, l.text(), false, LightCoordsUtil.FULL_BRIGHT,
                        event.getLevelRenderState().cameraRenderState);
                poseStack.popPose();
            }
        }
        if (scenes == null) return;
        float width = Minecraft.getInstance().gameRenderer.gameRenderState().windowRenderState.appropriateLineWidth;

        if (scenes.stream().anyMatch(s -> !s.quads().isEmpty())) {
            event.getSubmitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.debugFilledBox(), (pose, buffer) -> {
                for (Scene scene : scenes) {
                    for (Scene.Quad q : scene.quads()) {
                        double[] c = q.c();
                        for (int i = 0; i < 12; i += 3) {
                            buffer.addVertex(pose, (float) (c[i] - cam.x), (float) (c[i + 1] - cam.y), (float) (c[i + 2] - cam.z)).setColor(q.argb());
                        }
                    }
                }
            });
        }
        if (scenes.stream().anyMatch(s -> !s.lines().isEmpty())) {
            event.getSubmitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.linesTranslucent(), (pose, buffer) -> {
                for (Scene scene : scenes) {
                    for (Scene.Line l : scene.lines()) {
                        float dx = (float) (l.x2() - l.x1());
                        float dy = (float) (l.y2() - l.y1());
                        float dz = (float) (l.z2() - l.z1());
                        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
                        if (len < 1.0E-4F) continue;
                        dx /= len; dy /= len; dz /= len;
                        buffer.addVertex(pose, (float) (l.x1() - cam.x), (float) (l.y1() - cam.y), (float) (l.z1() - cam.z))
                                .setColor(l.argb()).setNormal(pose, dx, dy, dz).setLineWidth(width);
                        buffer.addVertex(pose, (float) (l.x2() - cam.x), (float) (l.y2() - cam.y), (float) (l.z2() - cam.z))
                                .setColor(l.argb()).setNormal(pose, dx, dy, dz).setLineWidth(width);
                    }
                }
            });
        }
    }
}
