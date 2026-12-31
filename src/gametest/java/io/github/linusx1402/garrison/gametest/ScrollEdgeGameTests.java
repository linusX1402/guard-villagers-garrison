package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.network.SnapshotFactory;
import io.github.linusx1402.garrison.registry.ModItems;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/** The scroll's settlement frame (edge rings, zone text) also reaches a manager standing in the outskirts. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class ScrollEdgeGameTests {
    private static final int Z = -182_000;

    private ScrollEdgeGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "scroll_edge_frame_in_outskirts", 200, -96_000, Z, ScrollEdgeGameTests::outskirtsFrame);
    }

    private static ServerPlayer holder(M3aArena a, BlockPos at) {
        ServerPlayer player = a.player(at, true);
        player.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ORDERS_SCROLL.get()));
        return player;
    }

    private static void outskirtsFrame(M3aArena a) {
        Settlement s = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.ground(0, 0));
        a.onRelease(() -> a.data().removeSettlement(s.id()));
        // The middle of the chunk two east of the centre chunk: the padding ring of the 3x3 land.
        BlockPos outskirts = a.level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,
                new BlockPos(((s.center().getX() >> 4) + 2) * 16 + 8, 0, s.center().getZ()));
        ServerPlayer manager = holder(a, outskirts);
        ServerPlayer stranger = holder(a, outskirts);
        a.data().setAccess(s.id(), a.data().access(s.id()).withOwner(Optional.of(manager.getUUID())));

        var frame = SnapshotFactory.orders(manager).frame();
        a.check(frame.isPresent(), "a manager in the outskirts gets the frame");
        a.check(frame.isPresent() && frame.get().centre().equals(s.center()), "it is the settlement's frame");
        a.check(SnapshotFactory.orders(stranger).frame().isEmpty(), "a stranger gets no frame");
        a.check(a.data().settlementAt(a.level.dimension(), outskirts).isEmpty(), "the rule lookup still does not see the outskirts");
        a.finish();
    }
}
