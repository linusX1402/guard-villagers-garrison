package io.github.linusx1402.garrison.gametest;

import com.mojang.serialization.MapCodec;
import io.github.linusx1402.garrison.GarrisonMod;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInstance;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;

/** Lives in its own source set so it never ends up in the release jar. */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class GarrisonGameTests {
    private GarrisonGameTests() {}

    /** Narrow runs: with the environment variable GARRISON_ONLY (a regex) set, only matching tests are registered. */
    static boolean selected(String name) {
        String only = System.getenv("GARRISON_ONLY");
        return only == null || only.isBlank() || name.matches(only);
    }

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "guard_spawns");
        var env = event.registerEnvironment(id);
        event.registerTest(id, new LambdaTest(
                new TestData<>(env, Identifier.withDefaultNamespace("empty"), 40, 1, true),
                GarrisonGameTests::guardSpawns));
    }

    private static void guardSpawns(GameTestHelper helper) {
        var guard = helper.spawn(GuardEntityType.GUARD.get(), BlockPos.ZERO);
        helper.assertTrue(guard.isAlive(), "Guard should be alive after spawning");
        helper.assertEntityPresent(GuardEntityType.GUARD.get(), BlockPos.ZERO, 2.0);
        helper.succeed();
    }

    /**
     * The test-function registry is frozen before mods load, so tests carry their code directly.
     * The codec is only used to serialise the instance, which the GameTest server never does.
     */
    static final class LambdaTest extends GameTestInstance {
        private final Consumer<GameTestHelper> body;

        LambdaTest(TestData<Holder<TestEnvironmentDefinition<?>>> data, Consumer<GameTestHelper> body) {
            super(data);
            this.body = body;
        }

        @Override
        public void run(GameTestHelper helper) {
            body.accept(helper);
        }

        @Override
        public MapCodec<? extends GameTestInstance> codec() {
            return FunctionGameTestInstance.CODEC;
        }

        @Override
        public net.minecraft.network.chat.Component describe() {
            return net.minecraft.network.chat.Component.literal("garrison lambda test");
        }

        @Override
        protected net.minecraft.network.chat.MutableComponent typeDescription() {
            return net.minecraft.network.chat.Component.literal("lambda");
        }
    }
}
