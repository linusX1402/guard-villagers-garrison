package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.command.Homes;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** A guard's home is always on the ground: set home, stay and a rider in the air, and the repair of a saved mid-air home. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class HomeGroundGameTests {
    private static final int AIR = 6;

    private HomeGroundGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        GameTestArena.register(event, "home_ground_set_home_in_air", 60, HomeGroundGameTests::setHomeInAir);
        GameTestArena.register(event, "home_ground_stay_in_air", 60, HomeGroundGameTests::stayInAir);
        GameTestArena.register(event, "home_ground_rider_in_air", 60, HomeGroundGameTests::riderInAir);
        GameTestArena.register(event, "home_ground_no_floor_refused", 60, HomeGroundGameTests::noFloor);
        GameTestArena.register(event, "home_ground_saved_home_repaired", 100, HomeGroundGameTests::repaired);
        GameTestArena.register(event, "home_ground_unloaded_chunk_untouched", 60, HomeGroundGameTests::unloaded);
    }

    /** A stone floor under the arena, with air above it; returns the standing spot above the floor at (x, z). */
    private static BlockPos floor(GameTestArena a, int x, int z) {
        BlockPos floorPos = a.at(x, z).below();
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            a.level.setBlockAndUpdate(floorPos.offset(dx, 0, dz), Blocks.STONE.defaultBlockState());
            for (int dy = 0; dy <= AIR + 3; dy++) a.level.setBlockAndUpdate(floorPos.offset(dx, 1 + dy, dz), Blocks.AIR.defaultBlockState());
        }
        return floorPos.above();
    }

    private static ServerPlayer player(GameTestArena a) {
        ServerPlayer player = (ServerPlayer) a.helper.makeMockServerPlayer(GameType.SURVIVAL);
        player.setPos(a.centre.getX() + 1.5, a.centre.getY(), a.centre.getZ() + 1.5);
        return player;
    }

    private static GuardDuty owned(ServerPlayer player) {
        return GuardDuty.UNASSIGNED.withCommander(Optional.of(player.getUUID())).withRole(GuardRole.HOME);
    }

    private static Guard guardIn(GameTestArena a, BlockPos pos, GuardDuty duty) {
        return a.spawn(GuardEntityType.GUARD.get(), pos, g -> {
            g.setData(ModAttachments.GUARD_DUTY, duty);
            g.setNoAi(true);
            g.setNoGravity(true);
        });
    }

    private static Optional<GlobalPos> home(Guard guard) {
        return guard.getData(ModAttachments.GUARD_DUTY).home();
    }

    private static void setHomeInAir(GameTestArena a) {
        ServerPlayer player = player(a);
        BlockPos ground = floor(a, 3, 3);
        Guard guard = guardIn(a, ground.above(AIR), owned(player));
        a.check(GuardOrders.setHome(player, guard).success(), "set home should work");
        a.check(home(guard).map(GlobalPos::pos).equals(Optional.of(ground)), "the home is on the floor, got " + home(guard));
        a.succeed();
    }

    private static void stayInAir(GameTestArena a) {
        ServerPlayer player = player(a);
        BlockPos ground = floor(a, 3, 3);
        Guard guard = guardIn(a, ground.above(AIR), owned(player));
        a.check(GuardOrders.stay(player, guard).success(), "stay should work");
        a.check(home(guard).map(GlobalPos::pos).equals(Optional.of(ground)), "the hold spot is on the floor, got " + home(guard));
        a.succeed();
    }

    private static void riderInAir(GameTestArena a) {
        ServerPlayer player = player(a);
        BlockPos ground = floor(a, 3, 3);
        Horse horse = a.spawn(EntityTypes.HORSE, ground.above(AIR), h -> {
            h.setNoAi(true);
            h.setNoGravity(true);
            h.setTamed(true);
            h.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        });
        Guard guard = guardIn(a, ground.above(AIR), owned(player));
        guard.setData(ModAttachments.MOUNT, new MountLink(Optional.of(horse.getUUID()), true, 0L, false));
        a.check(guard.startRiding(horse, true, true), "the guard gets on");
        a.check(GuardOrders.setHome(player, guard).success(), "set home should work for a rider");
        a.check(home(guard).map(GlobalPos::pos).equals(Optional.of(ground)), "the home is on the floor below the mount, got " + home(guard));
        a.succeed();
    }

    private static void noFloor(GameTestArena a) {
        ServerPlayer player = player(a);
        BlockPos ground = floor(a, 3, 3);
        // Remove the floor and the 24 blocks below it as far as the arena goes: nothing to stand on.
        for (int dy = 0; dy <= 30; dy++) a.level.setBlockAndUpdate(ground.below(1 + dy), Blocks.AIR.defaultBlockState());
        Guard guard = guardIn(a, ground.above(AIR), owned(player));
        GuardOrders.Result result = GuardOrders.setHome(player, guard);
        a.check(!result.success(), "set home is refused without ground");
        a.check(home(guard).isEmpty(), "and no home was written, got " + home(guard));
        a.succeed();
    }

    private static void repaired(GameTestArena a) {
        BlockPos ground = floor(a, 3, 3);
        GlobalPos mid = GlobalPos.of(a.level.dimension(), ground.above(AIR));
        Guard guard = guardIn(a, ground, GuardDuty.UNASSIGNED.withRole(GuardRole.STAY).withHome(Optional.of(mid)));
        a.helper.runAfterDelay(20, () -> {
            a.check(home(guard).map(GlobalPos::pos).equals(Optional.of(ground)), "the saved mid-air home sits on the floor after load, got " + home(guard));
            a.succeed();
        });
    }

    private static void unloaded(GameTestArena a) {
        // A home far away, in a chunk nobody loaded: the repair must neither load it nor change the home.
        BlockPos far = a.centre.offset(20_000, 0, 20_000);
        GlobalPos farHome = GlobalPos.of(a.level.dimension(), far);
        BlockPos ground = floor(a, 3, 3);
        Guard guard = guardIn(a, ground, GuardDuty.UNASSIGNED.withRole(GuardRole.STAY).withHome(Optional.of(farHome)));
        a.check(Homes.repair(guard).isEmpty(), "nothing to repair in an unloaded chunk");
        a.helper.runAfterDelay(20, () -> {
            a.check(home(guard).equals(Optional.of(farHome)), "the home was left alone, got " + home(guard));
            a.check(!a.level.isLoaded(far), "the chunk was not loaded by the repair");
            a.succeed();
        });
    }
}
