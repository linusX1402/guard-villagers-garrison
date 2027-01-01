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
        GameTestArena.register(event, "home_ground_over_slab_lands_on_slab", 60, HomeGroundGameTests::overSlab);
        GameTestArena.register(event, "home_ground_over_water_refused", 60, HomeGroundGameTests::overWater);
        GameTestArena.register(event, "home_ground_slab_home_repaired_not_dropped_to_cellar", 100, HomeGroundGameTests::slabRepair);
        GameTestArena.register(event, "home_ground_scroll_foreign_guard_like_unknown", 60, HomeGroundGameTests::foreignLikeUnknown);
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

    /** Turns the floor under (x, z) into a bottom slab with a stone cellar floor 6 blocks lower; returns the spot above the slab. */
    private static BlockPos slabOverCellar(GameTestArena a, int x, int z) {
        BlockPos ground = floor(a, x, z);
        BlockPos floorPos = ground.below();
        a.level.setBlockAndUpdate(floorPos, Blocks.STONE_SLAB.defaultBlockState());
        for (int dy = 1; dy <= 6; dy++) a.level.setBlockAndUpdate(floorPos.below(dy), Blocks.AIR.defaultBlockState());
        a.level.setBlockAndUpdate(floorPos.below(7), Blocks.STONE.defaultBlockState());
        return ground;
    }

    private static void overSlab(GameTestArena a) {
        ServerPlayer player = player(a);
        BlockPos ground = slabOverCellar(a, 3, 3);
        Guard guard = guardIn(a, ground.above(AIR), owned(player));
        a.check(GuardOrders.setHome(player, guard).success(), "set home should work");
        a.check(home(guard).map(GlobalPos::pos).equals(Optional.of(ground)), "the home is on the slab, not in the cellar, got " + home(guard));
        a.succeed();
    }

    private static void overWater(GameTestArena a) {
        ServerPlayer player = player(a);
        BlockPos ground = floor(a, 3, 3);
        // A lake instead of the floor, a stone bottom 6 blocks lower: water is no ground, the bottom is never reached.
        a.level.setBlockAndUpdate(ground.below(), Blocks.WATER.defaultBlockState());
        for (int dy = 2; dy <= 6; dy++) a.level.setBlockAndUpdate(ground.below(dy), Blocks.WATER.defaultBlockState());
        a.level.setBlockAndUpdate(ground.below(7), Blocks.STONE.defaultBlockState());
        Guard guard = guardIn(a, ground.above(AIR), owned(player));
        a.check(!GuardOrders.setHome(player, guard).success(), "set home is refused over water");
        a.check(home(guard).isEmpty(), "no home was written, got " + home(guard));
        a.succeed();
    }

    private static void slabRepair(GameTestArena a) {
        BlockPos ground = slabOverCellar(a, 3, 3);
        GlobalPos mid = GlobalPos.of(a.level.dimension(), ground.above(AIR));
        Guard guard = guardIn(a, ground, GuardDuty.UNASSIGNED.withRole(GuardRole.STAY).withHome(Optional.of(mid)));
        a.helper.runAfterDelay(20, () -> {
            a.check(home(guard).map(GlobalPos::pos).equals(Optional.of(ground)), "the repaired home is on the slab, not in the cellar, got " + home(guard));
            a.succeed();
        });
    }

    /** A scroll order for a guard the player may not command is answered exactly like one for an unknown guard. */
    private static void foreignLikeUnknown(GameTestArena a) {
        ServerPlayer stranger = player(a);
        stranger.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
                new ItemStack(io.github.linusx1402.garrison.registry.ModItems.ORDERS_SCROLL.get()));
        BlockPos ground = floor(a, 3, 3);
        Guard foreign = guardIn(a, ground, GuardDuty.UNASSIGNED.withCommander(Optional.of(java.util.UUID.randomUUID())).withRole(GuardRole.HOME));
        java.util.List<net.minecraft.network.protocol.common.custom.CustomPacketPayload> got = new java.util.ArrayList<>();
        io.github.linusx1402.garrison.network.GarrisonNetwork.intercept(stranger.getUUID(), got::add);
        var send = (java.util.function.Consumer<java.util.UUID>) id -> io.github.linusx1402.garrison.network.ServerHandlers.onCampAction(stranger,
                new io.github.linusx1402.garrison.network.CampActionPayload(
                        new io.github.linusx1402.garrison.network.CampAction.AssignGuard(id, Optional.empty())));
        send.accept(foreign.getUUID());
        java.util.List<net.minecraft.network.protocol.common.custom.CustomPacketPayload> forForeign = new java.util.ArrayList<>(got);
        got.clear();
        send.accept(java.util.UUID.randomUUID());
        a.check(!forForeign.isEmpty() && forForeign.equals(got), "same answer for a foreign and an unknown guard: " + forForeign + " vs " + got);
        a.succeed();
    }
}
