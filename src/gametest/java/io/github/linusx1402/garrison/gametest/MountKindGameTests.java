package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.Optional;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** The Mount order with the other kinds of mounts. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class MountKindGameTests {
    private MountKindGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        GameTestArena.register(event, "mount_order_takes_donkey", 200, a -> takes(a, EntityTypes.DONKEY));
        GameTestArena.register(event, "mount_order_takes_mule", 200, a -> takes(a, EntityTypes.MULE));
        GameTestArena.register(event, "mount_order_takes_camel", 200, a -> takes(a, EntityTypes.CAMEL));
        GameTestArena.register(event, "mount_order_refuses_camel_husk_and_skeleton_horse", 100, MountKindGameTests::refusesRelatives);
    }

    @SuppressWarnings("deprecation")
    private static ServerPlayer player(GameTestArena a) {
        ServerPlayer player = a.helper.makeMockServerPlayerInLevel();
        player.setPos(a.centre.getX() + 1.5, a.centre.getY(), a.centre.getZ() + 1.5);
        return player;
    }

    private static Guard guard(GameTestArena a, ServerPlayer owner) {
        return a.spawn(GuardEntityType.GUARD.get(), a.at(2, 2),
                g -> g.setData(ModAttachments.GUARD_DUTY, GuardDuty.UNASSIGNED.withCommander(Optional.of(owner.getUUID()))));
    }

    /** A still, tamed and saddled animal of the player's. */
    private static <T extends AbstractHorse> T mount(GameTestArena a, EntityType<T> type, int x, int z, ServerPlayer owner) {
        return a.spawn(type, a.at(x, z), animal -> {
            animal.setNoAi(true);
            animal.setTamed(true);
            animal.setOwner(owner);
            animal.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        });
    }

    private static <T extends AbstractHorse> void takes(GameTestArena a, EntityType<T> type) {
        ServerPlayer player = player(a);
        Guard guard = guard(a, player);
        T animal = mount(a, type, 8, 2, player);
        GuardOrders.Result result = GuardOrders.mount(player, guard);
        a.check(result.success(), "the order should be accepted, got " + refusal(result));
        a.check(guard.getVehicle() == null, "no teleport");
        a.helper.startSequence().thenWaitUntil(() -> {
            a.helper.assertTrue(guard.getVehicle() == animal && Mounts.ridesOwnMount(guard), "the guard should ride it as its own mount");
            a.helper.assertTrue(Mounts.link(guard).equals(new MountLink(Optional.of(animal.getUUID()), true, 0L)),
                    "the link should name the animal, got " + Mounts.link(guard));
        }).thenExecute(a::succeed);
    }

    private static void refusesRelatives(GameTestArena a) {
        ServerPlayer player = player(a);
        Guard guard = guard(a, player);
        for (AbstractHorse animal : new AbstractHorse[] {mount(a, EntityTypes.CAMEL_HUSK, 5, 2, player),
                mount(a, EntityTypes.SKELETON_HORSE, 8, 2, player)}) {
            String picked = refusal(GuardOrders.mountHorse(player, guard, animal.getUUID()));
            a.check(picked.endsWith("order.horse_wrong_kind"), animal.getType() + " picked, got " + picked);
        }
        String nearest = refusal(GuardOrders.mount(player, guard));
        a.check(nearest.endsWith("order.horse_not_usable"), "neither is taken by the Mount order, got " + nearest);
        a.check(DutyState.of(guard).mountTarget() == null && !Mounts.link(guard).wantsMount(), "a refused order leaves no state");
        a.succeed();
    }

    private static String refusal(GuardOrders.Result result) {
        return result.refusal() == null ? "" : ((TranslatableContents) result.refusal().getContents()).getKey();
    }
}
