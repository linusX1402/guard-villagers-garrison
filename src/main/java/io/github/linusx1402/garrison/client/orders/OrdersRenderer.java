package io.github.linusx1402.garrison.client.orders;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.network.ClientCache;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Draws the preview through the 26.4 hooks: geometry is built in {@link ExtractLevelRenderStateEvent} and stored in
 * the level render state, then submitted in {@link SubmitCustomGeometryEvent} (translucent fills, then lines).
 * Nothing is built unless a ready orders scroll is in hand.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.CLIENT)
public final class OrdersRenderer {
    private static final ContextKey<Scene> SCENE = new ContextKey<>(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "orders_preview"));

    private OrdersRenderer() {}

    @SubscribeEvent
    static void extract(ExtractLevelRenderStateEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        float partial = event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        OrdersClient.Eval eval = OrdersClient.INSTANCE.evaluate(partial);
        if (eval == null) return;
        Scene scene = build(eval, mc.player.position());
        if (!scene.isEmpty()) event.getRenderState().setRenderData(SCENE, scene);
    }

    private static Scene build(OrdersClient.Eval eval, Vec3 at) {
        Scene scene = new Scene();
        SelectionState state = OrdersClient.INSTANCE.state;
        Territory active = eval.held().active();
        for (Territory other : ClientCache.orders().territories()) {
            if (!other.id().equals(active.id())) {
                PreviewBuilder.territory(scene, other, PreviewBuilder.DIM, PreviewBuilder.DIM_FILL, at.x, at.y, at.z);
            }
        }
        PreviewBuilder.territory(scene, active, PreviewBuilder.GREEN, PreviewBuilder.GREEN_FILL, at.x, at.y, at.z);

        boolean bad = eval.invalid().isPresent();
        int line = bad ? PreviewBuilder.RED : PreviewBuilder.YELLOW;
        int fill = bad ? PreviewBuilder.RED_FILL : PreviewBuilder.YELLOW_FILL;
        switch (state.mode()) {
            case RECTANGLE, CIRCLE -> {
                if (eval.area() != null) PreviewBuilder.area(scene, eval.area(), line, fill);
                if (state.pending()) {
                    PreviewBuilder.marker(scene, state.anchorX(), state.anchorY(), state.anchorZ(), PreviewBuilder.BLUE, PreviewBuilder.BLUE_FILL);
                } else if (state.mode() == OrdersMode.CIRCLE && eval.hit() != null) {
                    BlockPos b = eval.hit().getBlockPos();
                    PreviewBuilder.marker(scene, b.getX(), b.getY(), b.getZ(), PreviewBuilder.BLUE, PreviewBuilder.BLUE_FILL);
                }
            }
            case POST -> {
                if (eval.spot() != null) PreviewBuilder.post(scene, eval.spot(), line, fill);
            }
            case PATROL -> {
                if (eval.spot() != null) {
                    BlockPos s = eval.spot();
                    scene.box(s.getX() + 0.3, s.getY(), s.getZ() + 0.3, s.getX() + 0.7, s.getY() + 0.5, s.getZ() + 0.7, line, fill);
                    if (!active.patrol().isEmpty()) {
                        BlockPos last = active.patrol().getLast();
                        scene.line(last.getX() + 0.5, last.getY() + 0.15, last.getZ() + 0.5, s.getX() + 0.5, s.getY() + 0.15, s.getZ() + 0.5, line);
                    }
                }
            }
            case REMOVE -> {
                Removal removal = eval.removal();
                if (removal instanceof Removal.OfArea a) {
                    PreviewBuilder.area(scene, a.entry().area(), PreviewBuilder.HIGHLIGHT, PreviewBuilder.HIGHLIGHT_FILL);
                } else if (removal instanceof Removal.OfPost p) {
                    PreviewBuilder.post(scene, p.post().pos(), PreviewBuilder.HIGHLIGHT, PreviewBuilder.HIGHLIGHT_FILL);
                } else if (removal instanceof Removal.OfPatrolPoint p) {
                    BlockPos b = p.pos();
                    scene.box(b.getX() + 0.1, b.getY(), b.getZ() + 0.1, b.getX() + 0.9, b.getY() + 0.9, b.getZ() + 0.9,
                            PreviewBuilder.HIGHLIGHT, PreviewBuilder.HIGHLIGHT_FILL);
                }
            }
        }
        return scene;
    }

    @SubscribeEvent
    static void submit(SubmitCustomGeometryEvent event) {
        @Nullable Scene scene = event.getLevelRenderState().getRenderData(SCENE);
        if (scene == null) return;
        Vec3 cam = event.getLevelRenderState().cameraRenderState.pos;
        PoseStack poseStack = event.getPoseStack();
        float width = Minecraft.getInstance().gameRenderer.gameRenderState().windowRenderState.appropriateLineWidth;

        if (!scene.quads().isEmpty()) {
            event.getSubmitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.debugFilledBox(), (pose, buffer) -> {
                for (Scene.Quad q : scene.quads()) {
                    double[] c = q.c();
                    for (int i = 0; i < 12; i += 3) {
                        buffer.addVertex(pose, (float) (c[i] - cam.x), (float) (c[i + 1] - cam.y), (float) (c[i + 2] - cam.z)).setColor(q.argb());
                    }
                }
            });
        }
        if (!scene.lines().isEmpty()) {
            event.getSubmitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.linesTranslucent(), (pose, buffer) -> {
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
            });
        }
    }
}
