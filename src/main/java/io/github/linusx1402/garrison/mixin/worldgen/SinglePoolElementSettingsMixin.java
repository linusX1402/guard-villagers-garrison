package io.github.linusx1402.garrison.mixin.worldgen;

import com.mojang.datafixers.util.Either;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.worldgen.BuildingDecor;
import io.github.linusx1402.garrison.worldgen.BuildingDecorProcessor;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Why: the garrison buildings get their worldgen decor (bed colours, shelf and bookshelf items, armour stand gear) from
 * {@link BuildingDecorProcessor}, which has to run inside the template placement to see each block and entity before it
 * exists. Appending it here covers {@code LegacySinglePoolElement} too (its {@code getSettings} calls super). Only the 15
 * building templates match; vanilla pieces and garrison streets are left alone.
 */
@Mixin(SinglePoolElement.class)
public abstract class SinglePoolElementSettingsMixin {
    @Shadow
    @Final
    protected Either<Identifier, StructureTemplate> template;

    @Inject(method = "getSettings", at = @At("RETURN"))
    private void garrison$addBuildingDecor(Rotation rotation, BoundingBox chunkBB, LiquidSettings liquidSettings, boolean keepJigsaws,
            CallbackInfoReturnable<StructurePlaceSettings> cir) {
        Identifier id = template.left().orElse(null);
        if (id == null) return;
        BuildingDecor.building(id.getNamespace(), GarrisonMod.MOD_ID, id.getPath())
                .ifPresent(b -> cir.getReturnValue().addProcessor(new BuildingDecorProcessor(b.style(), b.type())));
    }
}
