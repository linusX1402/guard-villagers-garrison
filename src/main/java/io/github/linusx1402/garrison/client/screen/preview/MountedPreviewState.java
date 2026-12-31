package io.github.linusx1402.garrison.client.screen.preview;

import java.util.List;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import org.joml.Quaternionfc;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * One picture of a mount and its riders. All entities are drawn into the same texture with one depth buffer, so a far
 * leg is hidden behind the animal. {@code parts} are drawn in order; {@code offset} is the entity's position in the
 * frame of {@code rotation} (world axes, Y up), {@code translation} and {@code rotation} work like those of
 * {@code GuiGraphicsExtractor#entity}.
 */
@OnlyIn(Dist.CLIENT)
public record MountedPreviewState(List<Part> parts, Vector3fc translation, Quaternionfc rotation, Quaternionfc cameraAngle,
                                  int x0, int y0, int x1, int y1, float scale, @Nullable ScreenRectangle scissorArea,
                                  @Nullable ScreenRectangle bounds) implements PictureInPictureRenderState {
    /** One entity of the picture. */
    public record Part(EntityRenderState state, Vector3fc offset) {}

    public MountedPreviewState(List<Part> parts, Vector3fc translation, Quaternionfc rotation, Quaternionfc cameraAngle,
                               int x0, int y0, int x1, int y1, float scale, @Nullable ScreenRectangle scissorArea) {
        this(parts, translation, rotation, cameraAngle, x0, y0, x1, y1, scale, scissorArea,
                PictureInPictureRenderState.getBounds(x0, y0, x1, y1, scissorArea));
    }
}
