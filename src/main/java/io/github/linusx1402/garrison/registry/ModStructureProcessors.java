package io.github.linusx1402.garrison.registry;

import com.mojang.serialization.MapCodec;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.worldgen.BuildingDecorProcessor;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Structure processor types of the mod, so their codecs resolve (the processors are only added in code, never in JSON). */
public final class ModStructureProcessors {
    public static final DeferredRegister<MapCodec<? extends StructureProcessor>> PROCESSORS =
            DeferredRegister.create(Registries.STRUCTURE_PROCESSOR, GarrisonMod.MOD_ID);

    public static final DeferredHolder<MapCodec<? extends StructureProcessor>, MapCodec<BuildingDecorProcessor>> BUILDING_DECOR =
            PROCESSORS.register("building_decor", () -> BuildingDecorProcessor.CODEC);

    private ModStructureProcessors() {}
}
