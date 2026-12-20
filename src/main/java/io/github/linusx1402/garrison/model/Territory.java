package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** A named set of areas, posts and a patrol route inside one settlement (and so one dimension). */
public record Territory(UUID id, String name, UUID settlementId, UUID ownerId,
                        List<AreaEntry> areas, List<Post> posts, List<BlockPos> patrol) {
    public static final Codec<Territory> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.fieldOf("id").forGetter(Territory::id),
            Codec.STRING.fieldOf("name").forGetter(Territory::name),
            UUIDUtil.CODEC.fieldOf("settlement_id").forGetter(Territory::settlementId),
            UUIDUtil.CODEC.fieldOf("owner_id").forGetter(Territory::ownerId),
            AreaEntry.CODEC.listOf().optionalFieldOf("areas", List.of()).forGetter(Territory::areas),
            Post.CODEC.listOf().optionalFieldOf("posts", List.of()).forGetter(Territory::posts),
            BlockPos.CODEC.listOf().optionalFieldOf("patrol", List.of()).forGetter(Territory::patrol)).apply(i, Territory::new));

    public static final StreamCodec<ByteBuf, Territory> STREAM_CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, Territory::id,
            ByteBufCodecs.stringUtf8(Limits.NAME_LENGTH), Territory::name,
            UUIDUtil.STREAM_CODEC, Territory::settlementId,
            UUIDUtil.STREAM_CODEC, Territory::ownerId,
            AreaEntry.STREAM_CODEC.apply(ByteBufCodecs.list(Limits.AREAS_PER_TERRITORY)), Territory::areas,
            Post.STREAM_CODEC.apply(ByteBufCodecs.list(Limits.POSTS_PER_TERRITORY)), Territory::posts,
            BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list(Limits.PATROL_POINTS)), Territory::patrol,
            Territory::new);

    public Territory {
        areas = List.copyOf(areas);
        posts = List.copyOf(posts);
        patrol = List.copyOf(patrol);
    }

    public static Territory create(UUID id, String name, UUID settlementId, UUID ownerId) {
        return new Territory(id, name, settlementId, ownerId, List.of(), List.of(), List.of());
    }

    /** True when any area contains the point. */
    public boolean contains(int x, int y, int z) {
        for (AreaEntry entry : areas) {
            if (entry.area().contains(x, y, z)) return true;
        }
        return false;
    }

    /** Distance to the nearest area; 0 inside any area, infinity when there are no areas. */
    public double distance(int x, int y, int z) {
        double best = Double.POSITIVE_INFINITY;
        for (AreaEntry entry : areas) {
            best = Math.min(best, entry.area().distance(x, y, z));
        }
        return best;
    }

    public Territory withName(String name) {
        return new Territory(id, name, settlementId, ownerId, areas, posts, patrol);
    }

    public Territory withAreas(List<AreaEntry> areas) {
        return new Territory(id, name, settlementId, ownerId, areas, posts, patrol);
    }

    public Territory withPosts(List<Post> posts) {
        return new Territory(id, name, settlementId, ownerId, areas, posts, patrol);
    }

    public Territory withPatrol(List<BlockPos> patrol) {
        return new Territory(id, name, settlementId, ownerId, areas, posts, patrol);
    }
}
