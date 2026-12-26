package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** The speed of a horse ridden by its guard (compensator removed, our modifier set so the speed is sqrt(factor * base)): applied, reload-safe, removed on dismount. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class MountedSpeedGameTests {
    private MountedSpeedGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "mount_speed_applied", MountedSpeedGameTests::applied);
        register(event, "mount_speed_reload", MountedSpeedGameTests::reload);
        register(event, "mount_speed_dismount", MountedSpeedGameTests::dismount);
        register(event, "mount_speed_not_own_mount", MountedSpeedGameTests::notOwnMount);
    }

    private static void register(RegisterGameTestsEvent event, String name, Consumer<GameTestHelper> body) {
        if (!GarrisonGameTests.selected(name)) return;
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(event.registerEnvironment(id), Identifier.withDefaultNamespace("empty"), 100, 1, true), body));
    }

    private static AttributeInstance speed(Horse horse) {
        return horse.getAttribute(Attributes.MOVEMENT_SPEED);
    }

    private static void assertBoth(GameTestHelper helper, Horse horse, String when) {
        AttributeModifier comp = speed(horse).getModifier(Mounts.COMPENSATOR_ID);
        AttributeModifier ours = speed(horse).getModifier(Mounts.SPEED_ID);
        helper.assertTrue(comp == null, when + ": the base compensator should be removed, got " + comp);
        double raw = speed(horse).getBaseValue();
        double expected = Math.sqrt(GarrisonConfig.MOUNTED_SPEED_FACTOR.get() * raw);
        helper.assertTrue(ours != null && ours.operation() == AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL,
                when + ": our modifier should be a multiplied-total one, got " + ours);
        helper.assertTrue(Math.abs(speed(horse).getValue() - expected) < 1e-9,
                when + ": the speed should be sqrt(factor * base) = " + expected + ", got " + speed(horse).getValue());
    }

    private static Horse horse(GameTestHelper helper, int x) {
        Horse horse = helper.spawn(EntityTypes.HORSE, new BlockPos(x, 1, 2));
        horse.setNoAi(true);
        return horse;
    }

    private static void applied(GameTestHelper helper) {
        Guard guard = helper.spawn(GuardEntityType.GUARD.get(), new BlockPos(2, 1, 2));
        Horse horse = horse(helper, 2);
        guard.setData(ModAttachments.MOUNT, MountLink.EMPTY.withHorse(Optional.of(horse.getUUID())).withWants(true));
        guard.startRiding(horse, true, true);
        Mounts.ensureModifiers(guard);
        assertBoth(helper, horse, "after ensure");
        double once = speed(horse).getValue();
        Mounts.ensureModifiers(guard);
        for (int i = 0; i < 50; i++) Mounts.ensureModifiers(guard);
        helper.assertTrue(Math.abs(speed(horse).getValue() - once) < 1e-12, "fifty more ensures must not drift: " + once + " vs " + speed(horse).getValue());
        helper.succeed();
    }

    /**
     * Real load path: save the horse with its passenger, load it with loadEntityRecursive (which seats the guard through
     * startRiding, so the base mod restores its compensator by itself), then join. Only our own modifier needs the join hook.
     */
    private static void reload(GameTestHelper helper) {
        Guard guard = helper.spawn(GuardEntityType.GUARD.get(), new BlockPos(2, 1, 2));
        Horse horse = horse(helper, 2);
        guard.setData(ModAttachments.MOUNT, MountLink.EMPTY.withHorse(Optional.of(horse.getUUID())).withWants(true));
        guard.startRiding(horse, true, true);
        Mounts.ensureModifiers(guard);
        var access = helper.getLevel().registryAccess();
        var horseOut = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, access);
        horse.save(horseOut);
        var horseTag = horseOut.buildResult();
        guard.discard();
        horse.discard();
        helper.runAfterDelay(3, () -> {
            Entity loaded = EntityType.loadEntityRecursive(
                    TagValueInput.create(ProblemReporter.DISCARDING, access, horseTag), helper.getLevel(), EntitySpawnReason.LOAD, e -> e);
            helper.assertTrue(loaded instanceof Horse, "setup: the saved horse should load as a horse, got " + loaded);
            Horse loadedHorse = (Horse) loaded;
            helper.assertTrue(loadedHorse.getFirstPassenger() instanceof Guard, "setup: the guard should be restored as passenger");
            Guard loadedGuard = (Guard) loadedHorse.getFirstPassenger();
            loadedHorse.setNoAi(true);
            helper.assertTrue(speed(loadedHorse).getModifier(Mounts.COMPENSATOR_ID) != null,
                    "the base mod should restore its compensator through startRiding on load, before anything joins");
            helper.assertTrue(speed(loadedHorse).getModifier(Mounts.SPEED_ID) == null, "our modifier is transient and absent right after load");
            helper.getLevel().addFreshEntityWithPassengers(loadedHorse);
            assertBoth(helper, loadedHorse, "after the reload join");
            double once = speed(loadedHorse).getValue();
            Mounts.ensureModifiers(loadedGuard);
            helper.assertTrue(Math.abs(speed(loadedHorse).getValue() - once) < 1e-12, "a further ensure must not stack, " + once + " vs " + speed(loadedHorse).getValue());
            helper.succeed();
        });
    }

    private static void dismount(GameTestHelper helper) {
        Guard guard = helper.spawn(GuardEntityType.GUARD.get(), new BlockPos(2, 1, 2));
        Horse horse = horse(helper, 2);
        double base = speed(horse).getBaseValue();
        guard.setData(ModAttachments.MOUNT, MountLink.EMPTY.withHorse(Optional.of(horse.getUUID())).withWants(true));
        guard.startRiding(horse, true, true);
        Mounts.ensureModifiers(guard);
        assertBoth(helper, horse, "while riding");
        guard.stopRiding();
        helper.assertTrue(speed(horse).getModifier(Mounts.COMPENSATOR_ID) == null, "the compensator should be gone after the dismount");
        helper.assertTrue(speed(horse).getModifier(Mounts.SPEED_ID) == null, "our modifier should be gone after the dismount");
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.startRiding(horse, true, true);
        helper.assertTrue(speed(horse).getValue() == base, "a player should see the base speed " + base + ", got " + speed(horse).getValue());
        helper.succeed();
    }

    private static void notOwnMount(GameTestHelper helper) {
        Guard guard = helper.spawn(GuardEntityType.GUARD.get(), new BlockPos(2, 1, 2));
        Horse own = horse(helper, 2);
        Horse other = horse(helper, 4);
        Mob pig = helper.spawn(EntityTypes.PIG, new BlockPos(6, 1, 2));
        pig.setNoAi(true);
        guard.setData(ModAttachments.MOUNT, MountLink.EMPTY.withHorse(Optional.of(own.getUUID())).withWants(true));
        // The base mod's Guard.startRiding puts its own compensator on any LivingEntity vehicle (pig, other horse), so only
        // our SPEED_ID is asserted absent here, never "no modifiers at all".
        guard.startRiding(pig, true, true);
        Mounts.ensureModifiers(guard);
        helper.assertTrue(pig.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(Mounts.SPEED_ID) == null, "a pig gets none of ours");
        guard.stopRiding();
        guard.startRiding(other, true, true);
        Mounts.ensureModifiers(guard);
        helper.assertTrue(speed(other).getModifier(Mounts.SPEED_ID) == null, "a different horse gets none of ours");
        helper.succeed();
    }
}
