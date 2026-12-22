package io.github.linusx1402.garrison.mixin.worldgen;

import com.mojang.datafixers.util.Pair;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.List;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Template pools are data driven and have no API to add elements, so {@link io.github.linusx1402.garrison.worldgen.VillagePieces}
 * appends to both lists: {@code templates} (one entry per weight point, what jigsaw placement draws from) and
 * {@code rawTemplates} (element and weight pairs, what the codec writes).
 */
@Mixin(StructureTemplatePool.class)
public interface StructureTemplatePoolAccessor {
    @Accessor("templates")
    ObjectArrayList<StructurePoolElement> garrison$templates();

    @Accessor("rawTemplates")
    List<Pair<StructurePoolElement, Integer>> garrison$rawTemplates();

    /** The decoded list may be immutable, so it is replaced by a mutable copy. */
    @Mutable
    @Accessor("rawTemplates")
    void garrison$setRawTemplates(List<Pair<StructurePoolElement, Integer>> rawTemplates);
}
