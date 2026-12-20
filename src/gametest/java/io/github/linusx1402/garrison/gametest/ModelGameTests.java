package io.github.linusx1402.garrison.gametest;

import com.mojang.serialization.JsonOps;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.*;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** S02: guard duty persistence and GarrisonData round trip. */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class ModelGameTests {
    private ModelGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "duty_survives_save", ModelGameTests::dutySurvivesSave);
        register(event, "duty_malformed_falls_back", ModelGameTests::malformedDutyFallsBack);
        register(event, "garrison_data_roundtrip", ModelGameTests::dataRoundTrip);
    }

    private static void register(RegisterGameTestsEvent event, String name, java.util.function.Consumer<GameTestHelper> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        var env = event.registerEnvironment(id);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(env, Identifier.withDefaultNamespace("empty"), 40, 1, true), body));
    }

    private static CompoundTag save(GameTestHelper helper, Guard guard) {
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
        guard.saveWithoutId(out);
        return out.buildResult();
    }

    private static void load(GameTestHelper helper, Guard guard, CompoundTag tag) {
        guard.load(TagValueInput.create(ProblemReporter.DISCARDING, helper.getLevel().registryAccess(), tag));
    }

    private static void dutySurvivesSave(GameTestHelper helper) {
        Guard guard = helper.spawn(GuardEntityType.GUARD.get(), BlockPos.ZERO);
        GuardDuty duty = GuardDuty.UNASSIGNED.withRole(GuardRole.AREA)
                .withCommander(Optional.of(UUID.randomUUID())).withTerritoryId(Optional.of(UUID.randomUUID()))
                .withHome(Optional.of(GlobalPos.of(Level.OVERWORLD, new BlockPos(3, 4, 5))));
        guard.setData(ModAttachments.GUARD_DUTY, duty);
        CompoundTag tag = save(helper, guard);

        Guard fresh = helper.spawn(GuardEntityType.GUARD.get(), new BlockPos(2, 0, 2));
        helper.assertTrue(fresh.getData(ModAttachments.GUARD_DUTY).equals(GuardDuty.UNASSIGNED), "new guard starts unassigned");
        load(helper, fresh, tag);
        helper.assertTrue(duty.equals(fresh.getData(ModAttachments.GUARD_DUTY)),
                "duty after load was " + fresh.getData(ModAttachments.GUARD_DUTY));
        helper.succeed();
    }

    private static void malformedDutyFallsBack(GameTestHelper helper) {
        Guard guard = helper.spawn(GuardEntityType.GUARD.get(), BlockPos.ZERO);
        guard.setData(ModAttachments.GUARD_DUTY, GuardDuty.UNASSIGNED.withRole(GuardRole.POST));
        CompoundTag tag = save(helper, guard);
        String key = GarrisonMod.MOD_ID + ":guard_duty";
        CompoundTag attachments = tag.getCompoundOrEmpty(AttachmentHolder.ATTACHMENTS_NBT_KEY);
        helper.assertTrue(attachments.contains(key), "saved tag holds the duty under " + key + ": " + tag);

        for (var broken : List.of(StringTag.valueOf("garbage"), badRole())) {
            CompoundTag damaged = tag.copy();
            damaged.getCompoundOrEmpty(AttachmentHolder.ATTACHMENTS_NBT_KEY).put(key, broken);
            Guard fresh = helper.spawn(GuardEntityType.GUARD.get(), new BlockPos(2, 0, 2));
            load(helper, fresh, damaged);
            helper.assertTrue(fresh.getData(ModAttachments.GUARD_DUTY).equals(GuardDuty.UNASSIGNED),
                    "malformed duty should fall back, got " + fresh.getData(ModAttachments.GUARD_DUTY));
            helper.assertTrue(fresh.isAlive(), "guard still loads");
        }
        helper.succeed();
    }

    private static CompoundTag badRole() {
        CompoundTag c = new CompoundTag();
        c.putString("role", "bogus");
        return c;
    }

    private static void dataRoundTrip(GameTestHelper helper) {
        GarrisonData data = GarrisonData.get(helper.getLevel().getServer());
        helper.assertTrue(data == GarrisonData.get(helper.getLevel().getServer()), "same instance per server");

        GarrisonData local = new GarrisonData();
        Settlement s = local.registerSettlement(SettlementKind.VILLAGE, Level.OVERWORLD, new BlockPos(10, 64, 10));
        helper.assertTrue(s.equals(local.registerSettlement(SettlementKind.BOARD, Level.OVERWORLD, new BlockPos(90, 64, 10))),
                "configured radius merges nearby registration");
        UUID player = UUID.randomUUID();
        local.putTerritory(Territory.create(UUID.randomUUID(), "Gate", s.id(), player)
                .withAreas(List.of(new AreaEntry(UUID.randomUUID(), CircleArea.of(10, 10, 8, 60, 70)))));
        local.updateStanding(player, p -> p.withCommander(true).withReputation(12));

        var encoded = GarrisonData.CODEC.encodeStart(NbtOps.INSTANCE, local).getOrThrow();
        GarrisonData back = GarrisonData.CODEC.parse(NbtOps.INSTANCE, encoded).getOrThrow();
        helper.assertTrue(local.settlements().equals(back.settlements()), "settlements survive");
        helper.assertTrue(List.copyOf(local.territoriesOf(s.id())).equals(List.copyOf(back.territoriesOf(s.id()))), "territories survive");
        helper.assertTrue(local.standing(player).equals(back.standing(player)), "standing survives");
        helper.succeed();
    }
}
