package io.github.linusx1402.garrison.gametest;

import static io.github.linusx1402.garrison.gametest.M3aArena.duty;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.attachment.AttachmentHolder;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** Phase 3 "Existing worlds" (M3a-S3): legacy guards are migrated once on their first tick, by the rules of DutyMigration. */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class MigrationGameTests {
    private static final int Z = -112_000;

    private MigrationGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "migration_rules_first_tick", 200, -90_000, Z, MigrationGameTests::rulesFirstTick);
        M3aArena.register(event, "migration_runs_once_after_save", 200, -92_000, Z, MigrationGameTests::runsOnceAfterSave);
        M3aArena.register(event, "migration_from_nbt_without_version", 200, -94_000, Z, MigrationGameTests::fromNbtWithoutVersion);
        M3aArena.register(event, "gender_from_saved_tag_missing_or_invalid", 200, -154_000, Z, MigrationGameTests::genderFromSavedTag);
    }

    /** A VILLAGE settlement at the arena corner and a BOARD settlement 40 blocks away, with a territory in the board one. */
    private record World(Settlement village, Settlement board, Territory territory) {}

    private static World world(M3aArena a) {
        Settlement village = a.data().registerSettlement(SettlementKind.VILLAGE, a.level.dimension(), a.ground(0, 0), 1);
        Settlement board = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.ground(40, 0), 1);
        Territory t = Territory.create(UUID.randomUUID(), "Gate", board.id());
        a.data().putTerritory(t);
        a.onRelease(() -> {
            a.data().removeSettlement(village.id());
            a.data().removeSettlement(board.id());
        });
        return new World(village, board, t);
    }

    private static GuardDuty legacy(GuardDuty duty) {
        return duty.withModelVersion(GuardDuty.LEGACY);
    }

    private static GlobalPos at(M3aArena a, BlockPos pos) {
        return GlobalPos.of(a.level.dimension(), pos);
    }

    private static boolean memberOf(Guard guard, Settlement s) {
        return duty(guard).membership().settlement().equals(Optional.of(s.id()));
    }

    private static boolean listed(List<RosterEntry> entries, Guard guard) {
        return entries.stream().anyMatch(e -> e.guard().equals(guard.getUUID()));
    }

    /** Every rule gives the stated kind after the first tick, and the roster shows each guard where it belongs. */
    private static void rulesFirstTick(M3aArena a) {
        World w = world(a);
        UUID owner = UUID.randomUUID();
        UUID leader = UUID.randomUUID();
        GuardDuty claimed = GuardDuty.UNASSIGNED.withCommander(Optional.of(owner));
        GlobalPos inVillage = at(a, a.ground(2, 2));
        GlobalPos inBoard = at(a, a.ground(42, 2));
        GlobalPos between = at(a, a.ground(20, 20));

        Guard ownedMember = a.guard(a.ground(-4, 4), legacy(claimed.withRole(GuardRole.AREA).withTerritoryId(Optional.of(w.territory().id()))
                .withHome(Optional.of(inVillage))), true);
        Guard goneTerritory = a.guard(a.ground(-4, 6), legacy(claimed.withRole(GuardRole.AREA)
                .withTerritoryId(Optional.of(UUID.randomUUID())).withHome(Optional.of(inVillage))), true);
        Guard claimedHome = a.guard(a.ground(-4, 8), legacy(claimed.withRole(GuardRole.HOME).withHome(Optional.of(inVillage))), true);
        Guard claimedStay = a.guard(a.ground(-4, 10), legacy(claimed.withRole(GuardRole.STAY).withHome(Optional.of(between))), true);
        Guard villageHome = a.guard(a.ground(-6, 4), legacy(GuardDuty.UNASSIGNED.withRole(GuardRole.HOME).withHome(Optional.of(inVillage))), true);
        Guard boardHome = a.guard(a.ground(-6, 6), legacy(GuardDuty.UNASSIGNED.withRole(GuardRole.HOME).withHome(Optional.of(inBoard))), true);
        Guard unclaimedAssigned = a.guard(a.ground(-6, 8), legacy(GuardDuty.UNASSIGNED.withRole(GuardRole.PATROL)
                .withTerritoryId(Optional.of(w.territory().id())).withHome(Optional.of(inBoard))), true);
        Guard follower = a.guard(a.ground(-6, 10), legacy(GuardDuty.UNASSIGNED.withRole(GuardRole.STAY)
                .withHome(Optional.of(between)).withLeader(Optional.of(leader))), true);

        a.later(3, () -> {
            for (Guard g : List.of(ownedMember, goneTerritory, claimedHome, claimedStay, villageHome, boardHome, unclaimedAssigned, follower)) {
                a.check(duty(g).modelVersion() == GuardDuty.MODEL_VERSION, "migrated to the current version: " + duty(g));
            }
            a.check(GuardKind.of(duty(ownedMember)) == GuardKind.SETTLEMENT_OWNED && memberOf(ownedMember, w.board())
                    && duty(ownedMember).commander().equals(Optional.of(owner)) && duty(ownedMember).role() == GuardRole.AREA,
                    "R2: claimed with a territory is an owned member of the territory's settlement: " + duty(ownedMember));
            a.check(GuardKind.of(duty(goneTerritory)) == GuardKind.PERSONAL, "R3: claimed, territory gone: personal: " + duty(goneTerritory));
            a.check(GuardKind.of(duty(claimedHome)) == GuardKind.PERSONAL && duty(claimedHome).role() == GuardRole.HOME
                    && duty(claimedHome).home().equals(Optional.of(inVillage)), "R3: a claimed HOME guard at a village is personal: " + duty(claimedHome));
            a.check(GuardKind.of(duty(claimedStay)) == GuardKind.PERSONAL && duty(claimedStay).role() == GuardRole.STAY,
                    "R3: a claimed STAY guard is personal: " + duty(claimedStay));
            a.check(GuardKind.of(duty(villageHome)) == GuardKind.VILLAGE && memberOf(villageHome, w.village())
                    && duty(villageHome).home().equals(Optional.of(inVillage)), "R4: unclaimed HOME at a village is its member: " + duty(villageHome));
            a.check(GuardKind.of(duty(boardHome)) == GuardKind.STRAY && duty(boardHome).role() == GuardRole.UNASSIGNED
                    && duty(boardHome).home().isEmpty(), "R6: unclaimed HOME at a board settlement is a stray: " + duty(boardHome));
            a.check(GuardKind.of(duty(unclaimedAssigned)) == GuardKind.VILLAGE && memberOf(unclaimedAssigned, w.board())
                    && duty(unclaimedAssigned).role() == GuardRole.PATROL, "R5: unclaimed with a territory is a member: " + duty(unclaimedAssigned));
            a.check(GuardKind.of(duty(follower)) == GuardKind.STRAY && duty(follower).leader().equals(Optional.of(leader))
                    && duty(follower).role() == GuardRole.UNASSIGNED, "R6: an unclaimed follower is a stray with its leader: " + duty(follower));

            List<RosterEntry> boardMembers = a.data().members(w.board().id());
            List<RosterEntry> villageMembers = a.data().members(w.village().id());
            List<RosterEntry> personal = a.data().personalGuards(owner);
            a.check(listed(boardMembers, ownedMember) && listed(boardMembers, unclaimedAssigned) && boardMembers.size() == 2,
                    "the board settlement's roster has its two members: " + boardMembers);
            a.check(listed(villageMembers, villageHome) && villageMembers.size() == 1, "the village roster has its member: " + villageMembers);
            a.check(listed(personal, goneTerritory) && listed(personal, claimedHome) && listed(personal, claimedStay) && personal.size() == 3,
                    "the owner's personal roster: " + personal);
            a.check(a.data().rosterEntry(boardHome.getUUID()).isEmpty() && a.data().rosterEntry(follower.getUUID()).isEmpty(),
                    "strays are on no roster");
            a.finish();
        });
    }

    /** A migrated guard keeps its version and kind through a save and load; it is not migrated again. */
    private static void runsOnceAfterSave(M3aArena a) {
        World w = world(a);
        GlobalPos inVillage = at(a, a.ground(2, 2));
        Guard guard = a.guard(a.ground(-4, 4), legacy(GuardDuty.UNASSIGNED.withRole(GuardRole.HOME).withHome(Optional.of(inVillage))), true);
        a.later(3, () -> {
            GuardDuty migrated = duty(guard);
            a.check(memberOf(guard, w.village()) && migrated.modelVersion() == GuardDuty.MODEL_VERSION, "migrated: " + migrated);
            CompoundTag tag = save(a, guard);
            CompoundTag saved = tag.getCompoundOrEmpty(AttachmentHolder.ATTACHMENTS_NBT_KEY).getCompoundOrEmpty(GarrisonMod.MOD_ID + ":guard_duty");
            a.check(saved.getIntOr("model_version", -1) == GuardDuty.MODEL_VERSION, "the version is saved: " + saved);
            guard.discard();
            Guard back = load(a, tag);
            a.check(duty(back).equals(migrated), "loaded as saved: " + duty(back));
            a.later(30, () -> {
                a.check(duty(back).equals(migrated), "not migrated again (member-since unchanged): " + duty(back) + " vs " + migrated);
                a.check(GuardKind.of(duty(back)) == GuardKind.VILLAGE, "still a village guard");
                a.finish();
            });
        });
    }

    /** The real attachment serializer: a saved duty without model_version (and without membership) is migrated on load. */
    private static void fromNbtWithoutVersion(M3aArena a) {
        World w = world(a);
        GlobalPos inVillage = at(a, a.ground(2, 2));
        UUID owner = UUID.randomUUID();
        // noAi guards; the duties are current here so nothing migrates before the tag is taken.
        Guard villager = a.guard(a.ground(-4, 4), GuardDuty.UNASSIGNED.withRole(GuardRole.HOME).withHome(Optional.of(inVillage)), true);
        Guard assigned = a.guard(a.ground(-4, 6), GuardDuty.UNASSIGNED.withCommander(Optional.of(owner)).withRole(GuardRole.AREA)
                .withTerritoryId(Optional.of(w.territory().id())).withHome(Optional.of(inVillage)), true);
        CompoundTag villagerTag = stripped(save(a, villager));
        CompoundTag assignedTag = stripped(save(a, assigned));
        villager.discard();
        assigned.discard();
        Guard villagerBack = load(a, villagerTag);
        Guard assignedBack = load(a, assignedTag);
        a.check(duty(villagerBack).modelVersion() == GuardDuty.LEGACY && duty(assignedBack).modelVersion() == GuardDuty.LEGACY,
                "loaded as legacy before the first tick: " + duty(villagerBack) + duty(assignedBack));
        a.later(3, () -> {
            a.check(GuardKind.of(duty(villagerBack)) == GuardKind.VILLAGE && memberOf(villagerBack, w.village()),
                    "R4 through the serializer: " + duty(villagerBack));
            a.check(GuardKind.of(duty(assignedBack)) == GuardKind.SETTLEMENT_OWNED && memberOf(assignedBack, w.board()),
                    "R2 through the serializer: " + duty(assignedBack));
            a.check(listed(a.data().members(w.village().id()), villagerBack) && listed(a.data().members(w.board().id()), assignedBack),
                    "both on their settlement's roster");
            a.finish();
        });
    }

    /**
     * N3: the gender attachment's own save format. A saved guard whose gender field is missing (an older world) or invalid loads with
     * the gender its name gives, not a crash, and is settled at once (onJoin) so a later rename cannot change it.
     */
    private static void genderFromSavedTag(M3aArena a) {
        var female = io.github.linusx1402.garrison.naming.GuardGender.FEMALE;
        var neutral = io.github.linusx1402.garrison.naming.GuardGender.NEUTRAL;
        String femaleName = io.github.linusx1402.garrison.naming.GuardNames.firstNames().stream()
                .filter(n -> io.github.linusx1402.garrison.naming.GuardNames.genderOf(n) == female).findFirst().orElseThrow();
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, true);
        guard.setCustomName(net.minecraft.network.chat.Component.literal(femaleName));
        io.github.linusx1402.garrison.naming.GuardGenders.set(guard, neutral);
        CompoundTag saved = save(a, guard);
        String key = GarrisonMod.MOD_ID + ":guard_gender";
        a.check(saved.getCompoundOrEmpty(AttachmentHolder.ATTACHMENTS_NBT_KEY).contains(key), "the chosen They is saved: " + saved.getCompoundOrEmpty(AttachmentHolder.ATTACHMENTS_NBT_KEY));
        CompoundTag missing = saved.copy();
        missing.getCompoundOrEmpty(AttachmentHolder.ATTACHMENTS_NBT_KEY).remove(key);
        CompoundTag invalid = saved.copy();
        CompoundTag bad = new CompoundTag();
        bad.putString("guard_gender", "banana");
        invalid.getCompoundOrEmpty(AttachmentHolder.ATTACHMENTS_NBT_KEY).put(key, bad);
        guard.discard();
        Guard withoutField = load(a, missing);
        Guard withBadField = load(a, invalid);
        Guard intact = load(a, saved);
        a.check(withoutField.hasCustomName() && withBadField.hasCustomName(), "the names survive the load");
        a.check(withoutField.getData(ModAttachments.GUARD_GENDER).equals(Optional.of(female)),
                "no gender field: the name decides and it is stored at once: " + withoutField.getData(ModAttachments.GUARD_GENDER));
        a.check(withBadField.getData(ModAttachments.GUARD_GENDER).equals(Optional.of(female)),
                "an invalid gender field is skipped, the name decides: " + withBadField.getData(ModAttachments.GUARD_GENDER));
        a.check(intact.getData(ModAttachments.GUARD_GENDER).equals(Optional.of(neutral)),
                "a saved They stays through a save and load: " + intact.getData(ModAttachments.GUARD_GENDER));
        a.finish();
    }

    private static CompoundTag save(M3aArena a, Guard guard) {
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, a.level.registryAccess());
        guard.saveWithoutId(out);
        return out.buildResult();
    }

    /** The duty as the M3a base saved it: no membership keys, no model_version. */
    private static CompoundTag stripped(CompoundTag tag) {
        CompoundTag copy = tag.copy();
        CompoundTag duty = copy.getCompoundOrEmpty(AttachmentHolder.ATTACHMENTS_NBT_KEY).getCompoundOrEmpty(GarrisonMod.MOD_ID + ":guard_duty");
        for (String k : List.of("settlement", "origin", "member_since", "pending_village", "model_version")) duty.remove(k);
        return copy;
    }

    /** A new guard entity from a saved tag, added to the level (a fresh UUID, so it never clashes with the original). */
    private static Guard load(M3aArena a, CompoundTag tag) {
        CompoundTag copy = tag.copy();
        copy.remove("UUID");
        Guard guard = GuardEntityType.GUARD.get().create(a.level, EntitySpawnReason.LOAD);
        guard.load(TagValueInput.create(ProblemReporter.DISCARDING, a.level.registryAccess(), copy));
        a.level.addFreshEntity(guard);
        a.track(guard);
        return guard;
    }
}
