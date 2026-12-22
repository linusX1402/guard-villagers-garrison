package io.github.linusx1402.garrison.client.screen.map;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import io.github.linusx1402.garrison.GarrisonMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;

/**
 * A fixed-size dynamic GPU texture holding the sampled terrain. Created lazily by the map widget and closed with
 * its screen; {@link #close()} releases the texture manager entry and the GPU resources.
 */
public final class MapTexture implements AutoCloseable {
    public static final Identifier ID = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "dynamic/territory_map");

    private final int size;
    private final TextureResources resources;
    private boolean closed;

    public MapTexture(int size) {
        this.size = size;
        GpuDevice device = RenderSystem.getDevice();
        GpuTexture texture = device.createTexture(() -> "Garrison territory map", 5, GpuFormat.RGBA8_UNORM, size, size, 1, 1);
        GpuSampler sampler = RenderSystem.getSamplerCache().getRepeat(FilterMode.NEAREST);
        GpuTextureView view = device.createTextureView(texture);
        this.resources = new TextureResources(texture, view, sampler);
        Minecraft.getInstance().getTextureManager().registerProvider(ID, new ExternalTextureProvider(this.resources));
    }

    public int size() {
        return size;
    }

    /** Writes {@code size * size} ARGB pixels (row-major) to the texture. */
    public void upload(int[] argb) {
        if (closed) {
            return;
        }
        if (argb.length != size * size) {
            throw new IllegalArgumentException("expected " + size * size + " pixels, got " + argb.length);
        }
        try (NativeImage px = new NativeImage(size, size, false)) {
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    px.setPixel(x, y, argb[y * size + x]);
                }
            }
            px.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), resources.texture());
        }
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        Minecraft.getInstance().getTextureManager().release(ID);
        resources.close();
    }
}
