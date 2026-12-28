package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.gametest.dev.DevCommands;
import io.github.linusx1402.garrison.worldgen.ArmouryVillagers;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/** The /garrisondev grid reset: a second run must not keep villagers or items of the first, and must leave the outside alone. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class GridClearGameTests {
    private GridClearGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "grid_clear_removes_villagers_and_items_inside_only", 100, 0, -200_000, a -> a.guarded(() -> run(a)));
    }

    private static Villager villager(M3aArena a, BlockPos pos, boolean armoury) {
        Villager v = EntityTypes.VILLAGER.create(a.level, EntitySpawnReason.COMMAND);
        v.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        v.setPersistenceRequired();
        if (armoury) v.addTag(ArmouryVillagers.TAG);
        a.level.addFreshEntity(v);
        a.track(v);
        return v;
    }

    private static void run(M3aArena a) {
        BlockPos in = a.ground(0, 0).above(), out = a.ground(0, 40).above();
        BoundingBox box = new BoundingBox(in.getX() - 4, in.getY() - 1, in.getZ() - 4, in.getX() + 4, in.getY() + 6, in.getZ() + 4);
        Villager tagged = villager(a, in, true), plain = villager(a, in.east(2), false), outside = villager(a, out, true);
        ItemEntity item = new ItemEntity(a.level, in.getX() + 0.5, in.getY(), in.getZ() + 0.5, new ItemStack(Items.TORCH));
        a.level.addFreshEntity(item);
        a.level.setBlock(in.above(2), Blocks.STONE.defaultBlockState(), 3);

        DevCommands.clear(a.level, box);
        DevCommands.clear(a.level, box); // a second run changes nothing more

        a.check(tagged.isRemoved() && plain.isRemoved(), "villagers inside the box are discarded");
        a.check(item.isRemoved(), "items inside the box are discarded");
        a.check(a.level.getBlockState(in.above(2)).isAir(), "blocks inside the box are cleared");
        a.check(!outside.isRemoved(), "a villager outside the box is untouched");
        a.check(a.level.getEntitiesOfClass(ItemEntity.class, AABB.of(box).inflate(8)).isEmpty(), "no dropped items are left");
        a.finish();
    }
}
