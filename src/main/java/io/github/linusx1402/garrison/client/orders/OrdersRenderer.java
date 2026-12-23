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
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * Draws the preview through the 26.4 hooks: geometry is built in {@link ExtractLevelRenderStateEvent} and stored in
 * the level render state, then submitted in {@link SubmitCustomGeometryEvent} (translucent fills, then lines).
 * Nothing is built unless a ready orders scroll is in hand.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.CLIENT)
public final class OrdersRenderer {
    private static final ContextKey<List<Scene>> SCENE = new ContextKey<>(Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "orders_preview"));

    private OrdersRenderer() {}

    @SubscribeEvent
    static void extract(ExtractLevelRenderStateEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        float partial = event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        OrdersClient.Eval eval = OrdersClient.INSTANCE.evaluate(partial);
        if (eval == null) return;
        Vec3 at = mc.player.position();
        List<Scene> scenes = PreviewScenes.INSTANCE.frame(eval, OrdersClient.INSTANCE.state, mc.level.getGameTime(), at.x, at.y, at.z);
        if (!scenes.isEmpty()) event.getRenderState().setRenderData(SCENE, scenes);
    }

    @SubscribeEvent
    static void submit(SubmitCustomGeometryEvent event) {
        @Nullable List<Scene> scenes = event.getLevelRenderState().getRenderData(SCENE);
        if (scenes == null) return;
        Vec3 cam = event.getLevelRenderState().cameraRenderState.pos;
        PoseStack poseStack = event.getPoseStack();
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
