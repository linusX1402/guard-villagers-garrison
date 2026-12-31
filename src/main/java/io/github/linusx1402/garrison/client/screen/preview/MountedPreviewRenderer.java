package io.github.linusx1402.garrison.client.screen.preview;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Quaternionf;
import org.joml.Vector3fc;

/**
 * Draws a {@link MountedPreviewState}: every entity of the picture is submitted in one pass, so they share one depth
 * buffer. Registered on the mod bus by {@code GarrisonClientMod}. Mirrors vanilla's {@code GuiEntityRenderer}.
 */
@OnlyIn(Dist.CLIENT)
public final class MountedPreviewRenderer extends PictureInPictureRenderer<MountedPreviewState> {
    private final EntityRenderDispatcher dispatcher;

    public MountedPreviewRenderer() {
        this.dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
    }

    @Override
    public Class<MountedPreviewState> getRenderStateClass() {
        return MountedPreviewState.class;
    }

    @Override
    protected void renderToTexture(MountedPreviewState state, PoseStack poseStack, SubmitNodeCollector collector) {
        Minecraft.getInstance().gameRenderer.lighting().setupFor(Lighting.Entry.ENTITY_IN_UI);
        Vector3fc translation = state.translation();
        poseStack.translate(translation.x(), translation.y(), translation.z());
        poseStack.rotate(state.rotation());
        CameraRenderState camera = new CameraRenderState();
        camera.orientation = state.cameraAngle().conjugate(new Quaternionf()).rotateY((float) Math.PI);
        for (MountedPreviewState.Part part : state.parts()) {
            Vector3fc o = part.offset();
            this.dispatcher.submit(part.state(), camera, o.x(), o.y(), o.z(), poseStack, collector);
        }
    }

    @Override
    protected float getTranslateY(int height, int guiScale) {
        return height / 2.0F;
    }

    @Override
    protected String getTextureLabel() {
        return "garrison mounted preview";
    }
}
