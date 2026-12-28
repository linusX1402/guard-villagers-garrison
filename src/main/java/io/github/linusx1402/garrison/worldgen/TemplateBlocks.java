package io.github.linusx1402.garrison.worldgen;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/** Reads the blocks of a template (first palette, air included) and moves them to world positions for one placement. */
public final class TemplateBlocks {
    /** Template-local blocks of each template (first palette), keyed by the template instance. */
    private static final Map<StructureTemplate, Map<BlockPos, BlockState>> BLOCKS = Collections.synchronizedMap(new WeakHashMap<>());

    private TemplateBlocks() {}

    /** The template's blocks moved to their world positions for this placement. */
    public static Map<BlockPos, BlockState> world(StructureTemplate template, BlockPos position, Rotation rotation) {
        StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(rotation);
        Map<BlockPos, BlockState> local = BLOCKS.computeIfAbsent(template, TemplateBlocks::localBlocks);
        Map<BlockPos, BlockState> world = new HashMap<>(local.size() * 2);
        local.forEach((pos, state) -> world.put(StructureTemplate.calculateRelativePosition(settings, pos).offset(position), state.rotate(rotation)));
        return world;
    }

    private static Map<BlockPos, BlockState> localBlocks(StructureTemplate template) {
        CompoundTag tag = template.save(new CompoundTag());
        ListTag palette = tag.getList("palettes").map(p -> p.getListOrEmpty(0)).orElseGet(() -> tag.getListOrEmpty("palette"));
        List<BlockState> states = new ArrayList<>(palette.size());
        for (int i = 0; i < palette.size(); i++) {
            states.add(NbtUtils.readBlockState(BuiltInRegistries.BLOCK, palette.getCompoundOrEmpty(i)));
        }
        Map<BlockPos, BlockState> blocks = new HashMap<>();
        tag.getListOrEmpty("blocks").compoundStream().forEach(block -> {
            ListTag pos = block.getListOrEmpty("pos");
            int id = block.getIntOr("state", -1);
            if (id >= 0 && id < states.size()) {
                blocks.put(new BlockPos(pos.getIntOr(0, 0), pos.getIntOr(1, 0), pos.getIntOr(2, 0)), states.get(id));
            }
        });
        return blocks;
    }

}
