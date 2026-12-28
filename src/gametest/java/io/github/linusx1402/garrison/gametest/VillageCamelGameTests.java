package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.worldgen.HorsePens.PieceRef;
import io.github.linusx1402.garrison.worldgen.VillageMountedGuards;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * The camel pair at the vanilla desert camel piece. Pieces are made up (a camel piece in a yard on a meeting point) and fed
 * to {@link VillageMountedGuards#afterStructure} chunk by chunk, as the {@code StructureStart} mixin does.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class VillageCamelGameTests {
    private static final String CAMEL = "minecraft:village/desert/camel_spawn";
    private static final String STABLE = "guardvillagersgarrison:village/desert/stable";

    private VillageCamelGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        GameTestArena.register(event, "camel_piece_brings_one_pair", 200, VillageCamelGameTests::onePair);
        GameTestArena.register(event, "camel_spot_needs_four_headroom", 200, VillageCamelGameTests::headroom);
    }

    /** A camel piece in a 7 x 7 yard around (x, z), on a meeting point of 49 x 49, optionally with a garrison stable far away. */
    private static List<PieceRef> pieces(GameTestArena a, int x, int z, boolean stable) {
        int ground = a.centre.getY() - 1;
        BoundingBox centre = new BoundingBox(x - 24, ground, z - 24, x + 24, ground + 8, z + 24);
        List<PieceRef> pieces = new java.util.ArrayList<>(List.of(
                new PieceRef(CAMEL, new BoundingBox(x - 1, ground, z - 1, x + 1, ground + 2, z + 1)),
                new PieceRef("minecraft:village/desert/animal_pen_1", new BoundingBox(x - 3, ground, z - 3, x + 3, ground + 2, z + 3)),
                new PieceRef("minecraft:village/desert/town_centers/desert_meeting_point_1", centre)));
        if (stable) pieces.add(new PieceRef(STABLE, new BoundingBox(x + 40, ground, z + 40, x + 54, ground + 8, z + 54)));
        return pieces;
    }

    private static void run(GameTestArena a, List<PieceRef> pieces) {
        // the camel tests expect a limit of 1 (the default is 2), set and restored within one tick
        int perVillage = io.github.linusx1402.garrison.GarrisonConfig.MOUNTED_GUARDS_PER_VILLAGE.get();
        try {
            io.github.linusx1402.garrison.GarrisonConfig.MOUNTED_GUARDS_PER_VILLAGE.set(1);
        BoundingBox village = pieces.get(2).box();
        for (int x = village.minX() >> 4; x <= village.maxX() >> 4; x++) {
            for (int z = village.minZ() >> 4; z <= village.maxZ() >> 4; z++) {
                BoundingBox chunk = new BoundingBox(x << 4, a.level.getMinY(), z << 4, (x << 4) + 15, a.level.getMaxY(), (z << 4) + 15);
                VillageMountedGuards.afterStructure(() -> pieces, a.level, chunk);
            }
        }
        } finally {
            io.github.linusx1402.garrison.GarrisonConfig.MOUNTED_GUARDS_PER_VILLAGE.set(perVillage);
        }
    }

    private static List<Camel> camels(GameTestArena a, BoundingBox box) {
        return a.level.getEntitiesOfClass(Camel.class, AABB.of(box).inflate(2, 16, 2));
    }

    private static void track(GameTestArena a, List<Camel> camels) {
        for (Camel camel : camels) {
            a.spawned.add(camel);
            a.spawned.addAll(camel.getPassengers());
        }
    }

    private static void onePair(GameTestArena a) {
        int cx = (a.centre.getX() & ~15) + 8;
        int cz = (a.centre.getZ() & ~15) + 8;

        // a garrison stable brings its own pair, which counts in the limit (pinned to 1 in run): the camel piece brings none
        List<PieceRef> withStable = pieces(a, cx, cz, true);
        BoundingBox village = withStable.get(2).box();
        run(a, withStable);
        a.check(camels(a, village).isEmpty(), "a village with a garrison stable got a camel pair at its camel piece");

        List<PieceRef> pieces = pieces(a, cx, cz, false);
        run(a, pieces);
        List<Camel> camels = camels(a, village);
        track(a, camels);
        a.check(camels.size() == 1, "expected exactly one camel for one camel piece, got " + camels.size());
        Camel camel = camels.get(0);
        a.check(camel.getPassengers().size() == 2 && camel.getPassengers().get(0) instanceof Guard
                && camel.getPassengers().get(1) instanceof Guard, "the camel does not carry two guards: " + camel.getPassengers());
        Guard driver = (Guard) camel.getPassengers().get(0);
        Guard gunner = (Guard) camel.getPassengers().get(1);
        a.check(camel.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.SADDLE).is(Items.SADDLE), "the camel has no saddle");
        a.check(driver.getMainHandItem().is(Items.IRON_SPEAR), "driver holds " + driver.getMainHandItem());
        a.check(gunner.getMainHandItem().is(Items.CROSSBOW), "gunner holds " + gunner.getMainHandItem());
        MountLink driverLink = driver.getData(ModAttachments.MOUNT);
        MountLink gunnerLink = gunner.getData(ModAttachments.MOUNT);
        a.check(!driverLink.gunner() && gunnerLink.gunner(), "gunner flags: " + driverLink + " / " + gunnerLink);
        for (Guard guard : List.of(driver, gunner)) {
            var membership = guard.getData(ModAttachments.GUARD_DUTY).membership();
            a.check(membership.pendingVillage() || membership.isMember(), "membership is " + membership);
        }
        a.succeed();
    }

    private static void headroom(GameTestArena a) {
        int cx = (a.centre.getX() & ~15) + 8;
        int cz = (a.centre.getZ() & ~15) + 8;
        List<PieceRef> pieces = pieces(a, cx, cz, false);
        BoundingBox village = pieces.get(2).box();
        // three free blocks above the floor are enough for a horse, not for a camel
        roof(a, village, a.centre.getY() + 3, true);
        run(a, pieces);
        int under = camels(a, village).size();
        roof(a, village, a.centre.getY() + 3, false);
        a.check(under == 0, "a camel pair was spawned under a 3 high canopy");

        // four free blocks fit a camel and its rider
        roof(a, village, a.centre.getY() + 4, true);
        run(a, pieces);
        List<Camel> camels = camels(a, village);
        roof(a, village, a.centre.getY() + 4, false);
        track(a, camels);
        a.check(camels.size() == 1, "expected one camel pair under a 4 high canopy, got " + camels.size());
        a.succeed();
    }

    /** Leaves: a solid roof counts as indoors at any height, a canopy only takes headroom. */
    private static void roof(GameTestArena a, BoundingBox area, int y, boolean closed) {
        for (int x = area.minX(); x <= area.maxX(); x++) {
            for (int z = area.minZ(); z <= area.maxZ(); z++) {
                a.level.setBlock(new BlockPos(x, y, z), (closed ? Blocks.OAK_LEAVES : Blocks.AIR).defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
    }
}
