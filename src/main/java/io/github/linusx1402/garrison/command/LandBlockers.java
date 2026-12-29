package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.land.LandGeometry;
import io.github.linusx1402.garrison.land.LandShapes;
import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.block.GarrisonBoardBlock;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.jetbrains.annotations.Nullable;

/**
 * What keeps a chunk from being released: an area, post or patrol point of the settlement's territories, a home a player set
 * for a guard, a scribe's desk, the centre. One place for the release check and for the snapshot, so the screen and the server
 * always agree. Reads saved data only; nothing is loaded.
 */
public final class LandBlockers {
    private LandBlockers() {}

    /** Chunk to the name of the first shape (or guard home) that touches it. Areas count in every chunk they touch. */
    public static Map<ChunkPos, String> shapes(GarrisonData data, Settlement settlement) {
        Map<ChunkPos, String> out = new LinkedHashMap<>();
        for (Territory t : data.territoriesOf(settlement.id())) {
            List<AreaEntry> areas = t.areas();
            for (int i = 0; i < areas.size(); i++) {
                String name = Territory.shown(Territory.AREA_PREFIX, areas.get(i).name(), i);
                for (ChunkPos c : LandShapes.chunksOf(areas.get(i).area())) out.putIfAbsent(c, name);
            }
            List<Post> posts = t.posts();
            for (int i = 0; i < posts.size(); i++) {
                out.putIfAbsent(LandGeometry.of(posts.get(i).pos()), Territory.shown(Territory.POST_PREFIX, posts.get(i).name(), i));
            }
            List<PatrolRoute> routes = t.routes();
            for (int i = 0; i < routes.size(); i++) {
                String name = Territory.shown(Territory.ROUTE_PREFIX, routes.get(i).name(), i);
                for (BlockPos p : routes.get(i).points()) out.putIfAbsent(LandGeometry.of(p), name);
            }
        }
        for (RosterEntry entry : data.members(settlement.id())) {
            if (!playerSetHome(entry, settlement)) continue;
            String who = entry.name().isBlank() ? "Guard home" : entry.name() + "'s home";
            out.putIfAbsent(LandGeometry.of(entry.home().get().pos()), who);
        }
        return out;
    }

    /**
     * A home a player set: in the settlement's dimension and not the default home. The default home is role HOME at the
     * settlement centre (the same rule as {@code DutyZone.isAutomaticHome}).
     */
    public static boolean playerSetHome(RosterEntry entry, Settlement settlement) {
        if (entry.home().isEmpty()) return false;
        GlobalPos home = entry.home().get();
        if (!home.dimension().equals(settlement.dimension())) return false;
        return !(entry.role() == GuardRole.HOME && home.pos().equals(settlement.center()));
    }

    /** Chunks of the desks bound to the settlement, plus the chunk of {@code board} (the desk being used) when given. */
    public static Set<ChunkPos> desks(GarrisonData data, Settlement settlement, @Nullable BlockPos board) {
        Set<ChunkPos> out = new HashSet<>();
        for (BlockPos pos : data.boundBoards(settlement.dimension(), settlement.id())) out.add(LandGeometry.of(pos));
        if (board != null) out.add(LandGeometry.of(board));
        return out;
    }

    /**
     * Chunks of {@code scan} that are loaded right now and hold a desk block (any state of the board block). Never
     * loads a chunk. Catches desks nobody has used since the update, which have no saved binding.
     */
    public static Set<ChunkPos> loadedDesks(ServerLevel level, Collection<ChunkPos> scan) {
        Set<ChunkPos> out = new HashSet<>();
        for (ChunkPos c : scan) {
            LevelChunk chunk = level.getChunkSource().getChunkNow(c.x(), c.z());
            if (chunk == null) continue;
            for (LevelChunkSection section : chunk.getSections()) {
                if (!holdsDesk(section)) continue;
                out.add(c);
                break;
            }
        }
        return out;
    }

    /** The palette still lists blocks that were removed, so a hit there is only a hint: look at the blocks themselves. */
    private static boolean holdsDesk(LevelChunkSection section) {
        if (section.hasOnlyAir() || !section.maybeHas(s -> s.getBlock() instanceof GarrisonBoardBlock)) return false;
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    if (section.getBlockState(x, y, z).getBlock() instanceof GarrisonBoardBlock) return true;
                }
            }
        }
        return false;
    }

    /** Every chunk that cannot be released: the centre chunk, desk chunks and chunks with a shape or guard home. */
    public static Set<ChunkPos> blocked(ServerLevel level, GarrisonData data, Settlement settlement, @Nullable BlockPos board,
                                          Collection<ChunkPos> scan) {
        Set<ChunkPos> out = new HashSet<>(shapes(data, settlement).keySet());
        out.addAll(desks(data, settlement, board));
        out.addAll(loadedDesks(level, scan));
        out.add(LandGeometry.of(settlement.center()));
        return out;
    }
}
