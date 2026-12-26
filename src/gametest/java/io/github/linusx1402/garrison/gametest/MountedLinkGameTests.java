package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** The saved {@link MountLink} of a guard and the "rides its own mount" test. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class MountedLinkGameTests {
    private MountedLinkGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "mount_link_saves", MountedLinkGameTests::linkSaves);
        register(event, "mount_link_old_guard", MountedLinkGameTests::oldGuardLoadsEmpty);
        register(event, "mount_rides_own_mount", MountedLinkGameTests::ridesOwnMount);
        register(event, "mount_roster_keeps_mounted", MountedLinkGameTests::rosterKeepsMounted);
    }

    private static void register(RegisterGameTestsEvent event, String name, Consumer<GameTestHelper> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(event.registerEnvironment(id), Identifier.withDefaultNamespace("empty"), 100, 1, true), body));
    }

    private static Guard reload(GameTestHelper helper, Guard old) {
        var access = helper.getLevel().registryAccess();
        var out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, access);
        old.saveWithoutId(out);
        Guard loaded = GuardEntityType.GUARD.get().create(helper.getLevel(), EntitySpawnReason.LOAD);
        loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, access, out.buildResult()));
        return loaded;
    }

    private static void linkSaves(GameTestHelper helper) {
        Guard guard = helper.spawn(GuardEntityType.GUARD.get(), new BlockPos(2, 1, 2));
        MountLink link = new MountLink(Optional.of(java.util.UUID.randomUUID()), true, 4242L);
        guard.setData(ModAttachments.MOUNT, link);
        Guard loaded = reload(helper, guard);
        helper.assertTrue(loaded.getData(ModAttachments.MOUNT).equals(link),
                "the link should survive save and load, got " + loaded.getData(ModAttachments.MOUNT));
        helper.succeed();
    }

    private static void oldGuardLoadsEmpty(GameTestHelper helper) {
        Guard foot = helper.spawn(GuardEntityType.GUARD.get(), new BlockPos(2, 1, 2));
        helper.assertTrue(foot.getData(ModAttachments.MOUNT).equals(MountLink.EMPTY), "a new guard has no link");
        // A guard saved before the feature has no `mount` data; a foot guard writes none, so this is the same tag.
        Guard loaded = reload(helper, foot);
        helper.assertTrue(loaded.getData(ModAttachments.MOUNT).equals(MountLink.EMPTY),
                "a guard without mount data should load with EMPTY, got " + loaded.getData(ModAttachments.MOUNT));
        helper.succeed();
    }

    /** A mounted guard's roster entry says so through an unload (horse as the root entity) and the reload; the link stays. */
    private static void rosterKeepsMounted(GameTestHelper helper) {
        Guard guard = helper.spawn(GuardEntityType.GUARD.get(), new BlockPos(2, 1, 2));
        Horse horse = helper.spawn(EntityTypes.HORSE, new BlockPos(2, 1, 2));
        horse.setNoAi(true);
        guard.setData(ModAttachments.GUARD_DUTY, GuardDuty.UNASSIGNED.withCommander(Optional.of(UUID.randomUUID())));
        MountLink link = MountLink.EMPTY.withHorse(Optional.of(horse.getUUID())).withWants(true);
        guard.setData(ModAttachments.MOUNT, link);
        GarrisonData data = GarrisonData.get(helper.getLevel().getServer());
        UUID id = guard.getUUID();
        Rosters.update(guard);
        helper.assertFalse(data.rosterEntry(id).orElseThrow().mounted(), "written on foot");
        guard.startRiding(horse, true, true);
        // A chunk unload posts the leave event before the removal, without a reason.
        NeoForge.EVENT_BUS.post(new EntityLeaveLevelEvent(guard, helper.getLevel()));
        helper.assertTrue(data.rosterEntry(id).orElseThrow().mounted(), "leaving without a removal reason writes the entry");

        var access = helper.getLevel().registryAccess();
        var out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, access);
        horse.save(out);
        var tag = out.buildResult();
        // The chunk unload order: passengers first, then the root vehicle.
        guard.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        horse.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        helper.assertTrue(data.rosterEntry(id).orElseThrow().mounted(), "the unloaded guard's entry says mounted");

        helper.runAfterDelay(3, () -> {
            Entity loaded = EntityType.loadEntityRecursive(
                    TagValueInput.create(ProblemReporter.DISCARDING, access, tag), helper.getLevel(), EntitySpawnReason.LOAD, e -> e);
            helper.getLevel().addFreshEntityWithPassengers(loaded);
            helper.assertTrue(loaded.getFirstPassenger() instanceof Guard, "the guard comes back on the horse");
            Guard back = (Guard) loaded.getFirstPassenger();
            helper.assertTrue(back.getData(ModAttachments.MOUNT).equals(link), "the link is intact: " + back.getData(ModAttachments.MOUNT));
            helper.assertTrue(data.rosterEntry(id).orElseThrow().mounted(), "and the entry still says mounted");
            helper.succeed();
        });
    }

    private static void ridesOwnMount(GameTestHelper helper) {
        Guard guard = helper.spawn(GuardEntityType.GUARD.get(), new BlockPos(2, 1, 2));
        Horse horse = helper.spawn(EntityTypes.HORSE, new BlockPos(2, 1, 2));
        Horse other = helper.spawn(EntityTypes.HORSE, new BlockPos(4, 1, 2));
        Mob pig = helper.spawn(EntityTypes.PIG, new BlockPos(6, 1, 2));
        Mob zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(2, 1, 4));
        for (Mob m : new Mob[]{horse, other, pig, zombie}) m.setNoAi(true);
        guard.setData(ModAttachments.MOUNT, MountLink.EMPTY.withHorse(Optional.of(horse.getUUID())).withWants(true));

        helper.assertTrue(!Mounts.ridesOwnMount(guard), "a guard on foot does not ride its own mount");

        guard.startRiding(pig, true, true);
        helper.assertTrue(!Mounts.ridesOwnMount(guard), "a pig is not the linked horse");
        guard.stopRiding();

        guard.startRiding(other, true, true);
        helper.assertTrue(!Mounts.ridesOwnMount(guard), "a horse with another UUID is not the linked horse");
        guard.stopRiding();

        guard.startRiding(horse, true, true);
        helper.assertTrue(Mounts.ridesOwnMount(guard), "the linked horse is the guard's own mount");
        guard.stopRiding();

        zombie.startRiding(horse, true, true);
        guard.startRiding(horse, true, true);
        helper.assertTrue(horse.getPassengers().getFirst() == zombie, "setup: the zombie sits first");
        helper.assertTrue(!Mounts.ridesOwnMount(guard), "a guard behind another passenger is not the rider");
        helper.succeed();
    }
}
