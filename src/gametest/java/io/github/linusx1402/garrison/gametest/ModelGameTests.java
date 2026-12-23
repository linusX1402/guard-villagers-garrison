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
        register(event, "duty_membership_survives_save", ModelGameTests::dutyMembershipSurvivesSave);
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

    private static void dutyMembershipSurvivesSave(GameTestHelper helper) {
        Guard guard = helper.spawn(GuardEntityType.GUARD.get(), BlockPos.ZERO);
        Membership membership = Membership.NONE.withOrigin(Optional.of(UUID.randomUUID())).joined(UUID.randomUUID(), 4242L);
        GuardDuty duty = GuardDuty.UNASSIGNED.withRole(GuardRole.HOME).withCommander(Optional.of(UUID.randomUUID()))
                .withHome(Optional.of(GlobalPos.of(Level.OVERWORLD, new BlockPos(3, 4, 5))))
                .withMembership(membership);
        guard.setData(ModAttachments.GUARD_DUTY, duty);
        CompoundTag tag = save(helper, guard);

        Guard fresh = helper.spawn(GuardEntityType.GUARD.get(), new BlockPos(2, 0, 2));
        load(helper, fresh, tag);
        GuardDuty loaded = fresh.getData(ModAttachments.GUARD_DUTY);
        helper.assertTrue(duty.equals(loaded), "duty after load was " + loaded);
        helper.assertTrue(loaded.membership().equals(membership), "membership kept: " + loaded.membership());
        helper.assertTrue(loaded.modelVersion() == GuardDuty.MODEL_VERSION, "version kept: " + loaded.modelVersion());

        // Only membership differs from UNASSIGNED: still written.
        Guard pending = helper.spawn(GuardEntityType.GUARD.get(), new BlockPos(1, 0, 1));
        pending.setData(ModAttachments.GUARD_DUTY, GuardDuty.UNASSIGNED.withMembership(Membership.PENDING_VILLAGE));
        Guard pendingFresh = helper.spawn(GuardEntityType.GUARD.get(), new BlockPos(3, 0, 3));
        load(helper, pendingFresh, save(helper, pending));
        helper.assertTrue(pendingFresh.getData(ModAttachments.GUARD_DUTY).membership().pendingVillage(),
                "pending village flag kept: " + pendingFresh.getData(ModAttachments.GUARD_DUTY));

        // Saved data without the new keys (as the M3a base wrote it) loads as LEGACY with no membership.
        String key = GarrisonMod.MOD_ID + ":guard_duty";
        CompoundTag legacy = tag.copy();
        CompoundTag saved = legacy.getCompoundOrEmpty(AttachmentHolder.ATTACHMENTS_NBT_KEY).getCompoundOrEmpty(key);
        helper.assertTrue(saved.contains("model_version") && saved.contains("settlement"), "new keys are saved: " + saved);
        for (String k : List.of("settlement", "origin", "member_since", "pending_village", "model_version")) saved.remove(k);
        Guard old = helper.spawn(GuardEntityType.GUARD.get(), new BlockPos(4, 0, 4));
        load(helper, old, legacy);
        GuardDuty oldDuty = old.getData(ModAttachments.GUARD_DUTY);
        helper.assertTrue(oldDuty.modelVersion() == GuardDuty.LEGACY, "legacy version: " + oldDuty);
        helper.assertTrue(oldDuty.membership().equals(Membership.NONE), "no membership: " + oldDuty);
        helper.assertTrue(oldDuty.withMembership(membership).withModelVersion(GuardDuty.MODEL_VERSION).equals(duty),
                "the rest of the legacy duty is kept: " + oldDuty);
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
            // A non-map tag reads as an empty map: an empty duty without model_version, so LEGACY. Its migration is a
            // no-op (no commander, no home), so only the version may differ from UNASSIGNED.
            helper.assertTrue(fresh.getData(ModAttachments.GUARD_DUTY).withModelVersion(GuardDuty.MODEL_VERSION).equals(GuardDuty.UNASSIGNED),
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
