package io.github.linusx1402.garrison.client.highlight;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.client.GarrisonClientConfig;
import java.util.Collection;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.Vec3;

/**
 * A small icon above the head of guards that follow the local player. The set of followers is pushed in with
 * {@link #setFollowers}; the entity renderer mixin asks {@link #shows} while extracting a render state and calls
 * {@link #submit} when the entity is drawn. The icon is a camera-facing quad above the name tag, so it never overlaps
 * the name. It is not drawn for invisible entities, with the HUD hidden (F1), beyond {@link #LIMIT} blocks, and fades out
 * from {@link #FADE_START} blocks on. Switched off with the {@code followMarker} client setting.
 */
public final class FollowMarkers {
    /** The sprite in the GUI atlas, for lists and screens ({@code textures/gui/sprites/icon/follow.png}, 12x12). */
    public static final Identifier ICON = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "icon/follow");
    /** The same picture as a plain texture, for drawing it in the world. */
    public static final Identifier ICON_TEXTURE = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "textures/gui/sprites/icon/follow.png");

    public static final double FADE_START = 24.0;
    public static final double LIMIT = 32.0;

    private static final float SIZE = 0.3F;
    /** Vanilla draws the top of the name tag text this far above the attachment point (SubmitNodeCollection), plus its background. */
    static final float TAG_TOP = 0.525F;
    /** From the attachment point to the icon bottom when a name tag shows, in blocks. */
    static final float TAG_GAP = TAG_TOP + 0.1F;
    /** From the top of the entity to the icon bottom without a name tag. */
    static final float HEAD_GAP = 0.8F;

    private static volatile Set<Integer> followers = Set.of();

    private FollowMarkers() {}

    /** Replaces the set of entity ids that follow the local player. Unknown ids do nothing. */
    public static void setFollowers(Collection<Integer> entityIds) {
        followers = Set.copyOf(entityIds);
    }

    public static boolean isFollower(int entityId) {
        return followers.contains(entityId);
    }

    /** Whether the render state of this entity should carry the icon (setting on and the entity is a follower). */
    public static boolean shows(int entityId) {
        return !followers.isEmpty() && followers.contains(entityId) && GarrisonClientConfig.FOLLOW_MARKER.get();
    }

    /** Opacity 0..1 for the squared camera distance: 1 up to {@link #FADE_START}, 0 from {@link #LIMIT}. */
    public static float alpha(double distanceSq) {
        double d = Math.sqrt(distanceSq);
        if (d <= FADE_START) return 1.0F;
        if (d >= LIMIT) return 0.0F;
        return (float) ((LIMIT - d) / (LIMIT - FADE_START));
    }

    /** Draws the icon for a render state that was flagged by {@link #shows}. Called at the end of the entity's submit. */
    public static void submit(EntityRenderState state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.isInvisible || Minecraft.getInstance().gui.hud.isHidden()) return;
        float alpha = alpha(state.distanceToCameraSq);
        if (alpha <= 0.0F) return;
        Vec3 tag = state.nameTag != null ? state.nameTagAttachment : null;
        Vec3 at = tag != null ? tag.add(0, TAG_GAP, 0) : new Vec3(0, state.boundingBoxHeight + HEAD_GAP, 0);
        int colour = ARGB.color(Math.round(alpha * 255.0F), 255, 255, 255);
        int light = state.lightCoords;
        pose.pushPose();
        pose.translate(at.x, at.y, at.z);
        pose.rotate(camera.orientation);
        collector.submitCustomGeometry(pose, RenderTypes.entityTranslucent(ICON_TEXTURE), (p, buffer) -> {
            float h = SIZE / 2.0F;
            quad(buffer, p, -h, 0, h, SIZE, colour, light);
        });
        pose.popPose();
    }

    private static void quad(com.mojang.blaze3d.vertex.VertexConsumer buffer, PoseStack.Pose p, float x0, float y0, float x1, float y1, int colour, int light) {
        vertex(buffer, p, x0, y0, 0, 1, colour, light);
        vertex(buffer, p, x1, y0, 1, 1, colour, light);
        vertex(buffer, p, x1, y1, 1, 0, colour, light);
        vertex(buffer, p, x0, y1, 0, 0, colour, light);
    }

    private static void vertex(com.mojang.blaze3d.vertex.VertexConsumer buffer, PoseStack.Pose p, float x, float y, float u, float v, int colour, int light) {
        buffer.addVertex(p, x, y, 0).setColor(colour).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, 0, 0, 1);
    }
}
