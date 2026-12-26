package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.ai.MountedDutyCheck;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.Rideable;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** The ride check of a duty with a camel under a roof that leaves 3 free blocks: enough for a horse, not for a camel. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class CamelRideCheckGameTests {
    private static final int X0 = -2, X1 = 22, Z0 = -2, Z1 = 14;
    private static final BlockPos ROOFED = new BlockPos(12, 1, 6);
    private static final BlockPos OPEN = new BlockPos(3, 1, 11);

    private CamelRideCheckGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "camel_duty_refused_under_three_high", CamelRideCheckGameTests::camelRefused);
        register(event, "horse_duty_unchanged_under_three_high", CamelRideCheckGameTests::horseAccepted);
    }

    private static void register(RegisterGameTestsEvent event, String name, Consumer<GameTestHelper> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(event.registerEnvironment(id), Identifier.withDefaultNamespace("empty"), 200, 1, true), body));
    }

    private static void camelRefused(GameTestHelper helper) {
        Setup s = setup(helper);

        Guard rider = mounted(helper, s, EntityTypes.CAMEL);
        GuardOrders.Result r = assign(s, rider, s.roofed);
        helper.assertTrue(lowCeiling(r), "a camel rider is refused the post under the roof, got " + r.refusal() + " " + r.blockers());
        helper.assertTrue(rider.getData(ModAttachments.GUARD_DUTY).role() == GuardRole.UNASSIGNED, "the old duty stays");
        GuardOrders.Result open = assign(s, rider, s.open);
        helper.assertTrue(open.success(), "a post in the open is accepted on a camel, got " + open.refusal() + " " + open.blockers());

        // A Mount order onto a camel is judged for the camel, not for the guard on foot.
        Guard walker = guard(helper, s, new BlockPos(2, 1, 4));
        walker.setData(ModAttachments.GUARD_DUTY, walker.getData(ModAttachments.GUARD_DUTY).withRole(GuardRole.POST)
                .withTerritoryId(Optional.of(s.territory.id())).withPostId(Optional.of(s.roofed)));
        AbstractHorse camel = animal(helper, EntityTypes.CAMEL, new BlockPos(5, 1, 3));
        camel.setTamed(true);
        camel.setOwner(s.owner);
        camel.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        GuardOrders.Result mount = GuardOrders.mountHorse(s.owner, walker, camel.getUUID());
        helper.assertTrue(lowCeiling(mount), "the Mount order onto the camel is refused, got " + mount.refusal());
        helper.assertTrue(DutyState.of(walker).mountTarget() == null, "nothing pending");
        helper.succeed();
    }

    private static void horseAccepted(GameTestHelper helper) {
        Setup s = setup(helper);
        Guard rider = mounted(helper, s, EntityTypes.HORSE);
        GuardOrders.Result r = assign(s, rider, s.roofed);
        helper.assertTrue(r.success(), "a horse rider gets the post under the roof, got " + r.refusal() + " " + r.blockers());
        // The request without a guard: a horse passes here and a camel does not.
        MountedDutyCheck.Result horse = MountedDutyCheck.check(helper.getLevel(), s.territory.id(), s.territory, GuardRole.POST,
                Optional.of(s.roofed), Optional.empty(), null, io.github.linusx1402.garrison.rules.MountKind.HORSE);
        helper.assertTrue(horse.ok() && MountedDutyCheck.horsesOnly(helper.getLevel(), s.territory.id(), s.territory, GuardRole.POST,
                Optional.of(s.roofed), Optional.empty(), horse), "the roofed post fits horses only");
        helper.succeed();
    }

    private record Setup(ServerPlayer owner, Settlement settlement, Territory territory, UUID roofed, UUID open) {}

    /** A walled stone floor with a roof at y=4 around one of two posts. */
    @SuppressWarnings("deprecation")
    private static Setup setup(GameTestHelper helper) {
        MountedDutyCheck.clearCache();
        fill(helper, X0, 1, Z0, X1, 8, Z1, Blocks.AIR);
        fill(helper, X0, 0, Z0, X1, 0, Z1, Blocks.STONE);
        fill(helper, X0, 1, Z0, X1, 5, Z0, Blocks.STONE);
        fill(helper, X0, 1, Z1, X1, 5, Z1, Blocks.STONE);
        fill(helper, X0, 1, Z0, X0, 5, Z1, Blocks.STONE);
        fill(helper, X1, 1, Z0, X1, 5, Z1, Blocks.STONE);
        fill(helper, 9, 4, 3, 16, 4, 10, Blocks.STONE);
        GarrisonData data = GarrisonData.get(helper.getLevel().getServer());
        ServerPlayer owner = helper.makeMockServerPlayerInLevel();
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        owner.setPos(at.x, at.y, at.z);
        data.updateStanding(owner.getUUID(), standing -> standing.withCommander(true));
        Settlement settlement = data.registerSettlement(SettlementKind.BOARD, helper.getLevel().dimension(),
                helper.absolutePos(new BlockPos(0, 1, 0)), 1);
        Post roofed = new Post(UUID.randomUUID(), helper.absolutePos(ROOFED));
        Post open = new Post(UUID.randomUUID(), helper.absolutePos(OPEN));
        Territory territory = new Territory(UUID.randomUUID(), "T", settlement.id(), owner.getUUID(), List.of(),
                List.of(roofed, open), List.of());
        data.putTerritory(territory);
        return new Setup(owner, settlement, territory, roofed.id(), open.id());
    }

    private static Guard guard(GameTestHelper helper, Setup s, BlockPos pos) {
        Guard guard = helper.spawn(GuardEntityType.GUARD.get(), pos);
        guard.setData(ModAttachments.GUARD_DUTY, GuardDuty.UNASSIGNED
                .withMembership(Membership.NONE.joined(s.settlement.id(), 1L)).withCommander(Optional.of(s.owner.getUUID())));
        return guard;
    }

    private static <T extends AbstractHorse> T animal(GameTestHelper helper, EntityType<T> type, BlockPos pos) {
        T animal = helper.spawn(type, pos);
        animal.setNoAi(true);
        return animal;
    }

    /** A guard on its own, linked mount. */
    private static <T extends AbstractHorse> Guard mounted(GameTestHelper helper, Setup s, EntityType<T> type) {
        Guard guard = guard(helper, s, new BlockPos(3, 1, 6));
        T animal = animal(helper, type, new BlockPos(3, 1, 6));
        guard.setData(ModAttachments.MOUNT, new MountLink(Optional.of(animal.getUUID()), true, 0L));
        helper.assertTrue(guard.startRiding(animal, true, false), "the guard should board its mount");
        return guard;
    }

    private static GuardOrders.Result assign(Setup s, Guard guard, UUID post) {
        return GuardOrders.assign(s.owner, guard, s.territory.id(), GuardRole.POST, Optional.of(post));
    }

    private static boolean lowCeiling(GuardOrders.Result r) {
        return !r.success() && r.refusal().getContents() instanceof TranslatableContents t && t.getKey().endsWith(".duty_not_rideable")
                && r.blockers().stream().anyMatch(b -> b.reason() == Rideable.Reason.LOW_CEILING);
    }

    private static void fill(GameTestHelper helper, int x0, int y0, int z0, int x1, int y1, int z1, Block block) {
        for (int x = x0; x <= x1; x++)
            for (int y = y0; y <= y1; y++)
                for (int z = z0; z <= z1; z++) helper.setBlock(new BlockPos(x, y, z), block);
    }
}
