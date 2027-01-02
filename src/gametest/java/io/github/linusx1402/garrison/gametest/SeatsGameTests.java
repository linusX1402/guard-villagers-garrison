package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.ai.Seats;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.List;
import java.util.Optional;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** The two seats of a camel. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class SeatsGameTests {
    private SeatsGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        GameTestArena.register(event, "driver_and_gunner_by_order", 100, SeatsGameTests::byOrder);
        GameTestArena.register(event, "swap_reorders_without_dismount", 100, SeatsGameTests::swapReorders);
        GameTestArena.register(event, "partner_and_driver_of", 100, SeatsGameTests::partnerAndDriverOf);
        GameTestArena.register(event, "gunner_survives_save_and_load_in_order", 100, SeatsGameTests::saveAndLoad);
        GameTestArena.register(event, "behind_player_is_gunner", 100, SeatsGameTests::behindPlayer);
        GameTestArena.register(event, "rider_sits_at_the_saddle_point", 100, SeatsGameTests::sitsAtSaddle);
    }

    private static Camel camel(GameTestArena a) {
        return a.spawn(EntityTypes.CAMEL, a.at(4, 4), c -> c.setNoAi(true));
    }

    private static Guard guard(GameTestArena a, int x) {
        return a.spawn(GuardEntityType.GUARD.get(), a.at(x, 2), g -> g.setNoAi(true));
    }

    private static void seat(GameTestArena a, Guard guard, Camel camel, boolean gunner) {
        guard.setData(ModAttachments.MOUNT, new MountLink(Optional.of(camel.getUUID()), true, 0L, gunner));
        a.check(guard.startRiding(camel, true, true), "the guard should get on");
    }

    private static void byOrder(GameTestArena a) {
        Camel camel = camel(a);
        Guard front = guard(a, 2);
        Guard back = guard(a, 6);
        a.check(Seats.driver(camel).isEmpty() && Seats.gunner(camel).isEmpty(), "an empty camel has neither");
        seat(a, front, camel, false);
        a.check(Seats.driver(camel).orElse(null) == front && Seats.gunner(camel).isEmpty(), "the first one drives");
        seat(a, back, camel, true);
        a.check(Seats.driver(camel).orElse(null) == front, "the first one still drives");
        a.check(Seats.gunner(camel).orElse(null) == back, "the second one is the gunner");
        a.check(!Seats.isGunner(front) && Seats.isGunner(back), "only the back guard is a gunner");
        a.check(Seats.ridesLinkedMount(front) && Seats.ridesLinkedMount(back), "both ride their mount");
        a.check(Mounts.ridesOwnMount(front) && !Mounts.ridesOwnMount(back), "own mount means the front seat");
        a.succeed();
    }

    private static void swapReorders(GameTestArena a) {
        Camel camel = camel(a);
        Guard first = guard(a, 2);
        Guard second = guard(a, 6);
        seat(a, first, camel, false);
        a.check(!Seats.swap(camel), "nothing to swap with one rider");
        seat(a, second, camel, true);
        List<Entity> before = camel.getPassengers();
        a.check(Seats.swap(camel), "two riders swap");
        // The comparison ServerEntity makes before it sends the passengers again.
        a.check(!camel.getPassengers().equals(before), "the new order must count as a change");
        a.check(camel.getPassengers().equals(List.of(second, first)), "the seats are exchanged");
        a.check(first.getVehicle() == camel && second.getVehicle() == camel, "nobody got off");
        // A mob without AI has no controlling passenger.
        camel.setNoAi(false);
        a.check(camel.getControllingPassenger() == second, "the new front rider controls the camel");
        a.check(second.getNavigation() == camel.getNavigation() && first.getNavigation() != camel.getNavigation(),
                "the camel's navigation goes with the front seat");
        a.check(!first.getData(ModAttachments.MOUNT).gunner() && second.getData(ModAttachments.MOUNT).gunner(),
                "the flags are not touched");
        Seats.moveToFront(first);
        a.check(camel.getPassengers().equals(List.of(first, second)), "moved back to the front");
        Seats.moveToFront(first);
        a.check(camel.getPassengers().equals(List.of(first, second)), "already in front");
        a.succeed();
    }

    private static void partnerAndDriverOf(GameTestArena a) {
        Camel camel = camel(a);
        Guard front = guard(a, 2);
        Guard back = guard(a, 6);
        a.check(Seats.partner(front).isEmpty() && Seats.driverOf(front) == front, "on foot");
        seat(a, front, camel, false);
        a.check(Seats.partner(front).isEmpty() && Seats.driverOf(front) == front, "alone");
        seat(a, back, camel, true);
        a.check(Seats.partner(front).orElse(null) == back && Seats.partner(back).orElse(null) == front, "partners");
        a.check(Seats.driverOf(front) == front && Seats.driverOf(back) == front, "the front guard leads both");
        front.stopRiding();
        a.check(Seats.partner(back).isEmpty() && Seats.driverOf(back) == front, "the steering gunner passes orders on to the driver expected back");
        a.check(!Seats.isGunner(back), "it sits in front now");
        a.succeed();
    }

    private static void saveAndLoad(GameTestArena a) {
        Camel camel = camel(a);
        Guard front = guard(a, 2);
        Guard back = guard(a, 6);
        // Boarded the other way round, so that the saved order is the one set by moveToFront.
        seat(a, back, camel, true);
        seat(a, front, camel, false);
        Seats.moveToFront(front);
        var access = a.level.registryAccess();
        var out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, access);
        a.check(camel.save(out), "the camel saves with its riders");
        Entity loaded = EntityType.loadEntityRecursive(TagValueInput.create(ProblemReporter.DISCARDING, access, out.buildResult()),
                a.level, EntitySpawnReason.LOAD, entity -> entity);
        a.check(loaded != null && loaded.getPassengers().size() == 2, "both riders load");
        a.check(loaded.getPassengers().get(0).getUUID().equals(front.getUUID()), "the driver stays in front");
        a.check(loaded.getPassengers().get(1).getUUID().equals(back.getUUID()), "the gunner stays behind");
        Guard loadedBack = Seats.gunner(loaded).orElseThrow();
        a.check(loadedBack.getData(ModAttachments.MOUNT).gunner() && Seats.isGunner(loadedBack), "it is still the gunner");
        a.check(!Seats.driver(loaded).orElseThrow().getData(ModAttachments.MOUNT).gunner(), "the driver is not");
        a.succeed();
    }

    @SuppressWarnings("deprecation")
    private static void behindPlayer(GameTestArena a) {
        Camel camel = camel(a);
        Guard guard = guard(a, 2);
        seat(a, guard, camel, false);
        ServerPlayer player = a.helper.makeMockServerPlayerInLevel();
        a.check(player.startRiding(camel, true, true), "the player gets on");
        a.check(camel.getFirstPassenger() == player, "a boarding player takes the front seat");
        a.check(Seats.isGunner(guard), "the guard behind the player is the gunner");
        a.check(Seats.driver(camel).isEmpty() && Seats.gunner(camel).orElse(null) == guard, "no guard drives");
        a.check(Seats.driverOf(guard) == guard && Seats.partner(guard).isEmpty(), "it has no guard partner");
        player.stopRiding();
        a.check(!Seats.isGunner(guard), "alone again it is in front");
        a.succeed();
    }

    /** The base guard loses its riding offset at the first dimension refresh; the mixin keeps it, so the feet hang 0.7 below the seat point. */
    private static void sitsAtSaddle(GameTestArena a) {
        Camel camel = camel(a);
        Horse horse = a.spawn(EntityTypes.HORSE, a.at(8, 4), h -> h.setNoAi(true));
        Guard onCamel = guard(a, 2);
        Guard onHorse = guard(a, 6);
        seat(a, onCamel, camel, false);
        a.check(onHorse.startRiding(horse, true, true), "the guard gets on the horse");
        for (Guard g : new Guard[] {onCamel, onHorse}) {
            g.refreshDimensions();
            Entity mount = g.getVehicle();
            double lift = g.getVehicleAttachmentPoint(mount).y;
            a.check(Math.abs(lift - 0.7) < 0.01, "the vehicle attachment is 0.7 (was " + lift + ")");
            mount.positionRider(g);
            double below = mount.getPassengerRidingPosition(g).y - g.getY();
            a.check(Math.abs(below - 0.7) < 0.01, "the feet hang 0.7 below the seat point (were " + below + ")");
        }
        a.succeed();
    }
}
