package io.github.linusx1402.garrison.data;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.land.LandConversion;
import io.github.linusx1402.garrison.land.LandGeometry;
import io.github.linusx1402.garrison.land.SettlementLand;
import io.github.linusx1402.garrison.model.Area;
import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.RectArea;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.rules.SettlementLevels;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/**
 * Gives settlements of old worlds their land once, when the server has started: the minimum claim that holds every
 * area, post, patrol point and saved guard home. Settlements that already have land are left alone, so a second run
 * changes nothing. Nothing is loaded: positions come from saved data only.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class LandConverter {
    private LandConverter() {}

    @SubscribeEvent
    static void onStarted(ServerStartedEvent event) {
        convert(event.getServer());
    }

    static void convert(MinecraftServer server) {
        convert(GarrisonData.get(server));
    }

    /** Returns how many settlements got land. */
    public static int convert(GarrisonData data) {
        Map<ResourceKey<Level>, List<Settlement>> byDimension = new LinkedHashMap<>();
        for (Settlement s : data.settlements()) {
            if (data.land(s.id()).isEmpty()) byDimension.computeIfAbsent(s.dimension(), d -> new ArrayList<>()).add(s);
        }
        int converted = 0;
        for (Map.Entry<ResourceKey<Level>, List<Settlement>> e : byDimension.entrySet()) {
            ResourceKey<Level> dimension = e.getKey();
            List<LandConversion.Input> inputs = new ArrayList<>();
            for (Settlement s : e.getValue()) {
                inputs.add(new LandConversion.Input(s.id(), LandGeometry.of(s.center()), shapeChunks(data, s),
                        data.members(s.id()).size(), s.kind() == SettlementKind.VILLAGE));
            }
            var plan = LandConversion.plan(inputs, SettlementLevels.table(),
                    c -> data.settlementAtChunk(dimension, c).isPresent());
            for (Settlement s : e.getValue()) {
                LandConversion.Result r = plan.get(s.id());
                data.setLand(new SettlementLand(s.id(), r.level(), r.chunks(), r.pending()));
                converted++;
                LogUtils.getLogger().info("Converted settlement {} to land: {} chunks, level {}{}", s.id(), r.chunks().size(),
                        r.level(), r.chunks().isEmpty() ? " (landless, its centre chunk is taken)" : "");
            }
        }
        return converted;
    }

    /** Chunks of everything that must stay usable: areas, posts, patrol points and the saved guard homes. */
    static Set<ChunkPos> shapeChunks(GarrisonData data, Settlement s) {
        Set<ChunkPos> out = new HashSet<>();
        for (Territory t : data.territoriesOf(s.id())) {
            for (AreaEntry a : t.areas()) out.addAll(chunksOf(a.area()));
            for (Post p : t.posts()) out.add(LandGeometry.of(p.pos()));
            for (PatrolRoute r : t.routes()) {
                for (BlockPos p : r.points()) out.add(LandGeometry.of(p));
            }
        }
        // RosterEntry.post is only the id of a post of a territory above, so its chunk is already in.
        for (RosterEntry m : data.members(s.id())) {
            m.home().filter(h -> h.dimension().equals(s.dimension())).map(GlobalPos::pos)
                    .ifPresent(p -> out.add(LandGeometry.of(p)));
        }
        return out;
    }

    // Private until the shared helper of the land shapes step replaces it.
    private static List<ChunkPos> chunksOf(Area area) {
        if (area instanceof RectArea r) return LandConversion.chunksOfBox(r.minX(), r.minZ(), r.maxX(), r.maxZ());
        CircleArea c = (CircleArea) area;
        List<ChunkPos> out = new ArrayList<>();
        for (ChunkPos p : LandConversion.chunksOfBox(c.centerX() - c.radius(), c.centerZ() - c.radius(),
                c.centerX() + c.radius(), c.centerZ() + c.radius())) {
            int nx = Math.max(Math.max(p.getMinBlockX() - c.centerX(), c.centerX() - p.getMaxBlockX()), 0);
            int nz = Math.max(Math.max(p.getMinBlockZ() - c.centerZ(), c.centerZ() - p.getMaxBlockZ()), 0);
            if ((long) nx * nx + (long) nz * nz <= (long) c.radius() * c.radius()) out.add(p);
        }
        return out;
    }
}
