package io.github.linusx1402.garrison.client.screen.map;

import io.github.linusx1402.garrison.GarrisonMod;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;

/** Client only: feeds {@link TerrainRecorder} and opens and closes the {@link TerrainMemory} with the world. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.CLIENT)
public final class TerrainEvents {
    private TerrainEvents() {}

    @SubscribeEvent
    static void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        Path folder = folder(Minecraft.getInstance());
        if (folder != null) TerrainMemory.open(folder);
    }

    @SubscribeEvent
    static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        TerrainRecorder.reset();
        TerrainMemory.close();
    }

    @SubscribeEvent
    static void onChunkLoad(ChunkEvent.Load event) {
        if (event.getLevel() instanceof ClientLevel level) {
            TerrainRecorder.onChunkLoad(level, event.getChunk().getPos().x(), event.getChunk().getPos().z());
        }
    }

    @SubscribeEvent
    static void onChunkUnload(ChunkEvent.Unload event) {
        if (event.getLevel() instanceof ClientLevel level) {
            TerrainRecorder.onChunkUnload(level, event.getChunk().getPos().x(), event.getChunk().getPos().z());
        }
    }

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        TerrainRecorder.tick(Minecraft.getInstance().level);
        TerrainMemory memory = TerrainMemory.current();
        if (memory != null) memory.tick();
    }

    /** Singleplayer: inside the world's save folder. Servers: under the game directory by a cleaned address. */
    private static Path folder(Minecraft mc) {
        if (mc.getSingleplayerServer() != null) {
            return mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).resolve("garrison_terrain");
        }
        ServerData server = mc.getCurrentServer();
        if (server == null || server.ip == null) return null;
        return mc.gameDirectory.toPath().resolve("garrison_terrain").resolve(TerrainFolders.safeName(server.ip));
    }
}
