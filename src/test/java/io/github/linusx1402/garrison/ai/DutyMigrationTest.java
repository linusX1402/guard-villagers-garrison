package io.github.linusx1402.garrison.ai;

import static org.junit.jupiter.api.Assertions.*;

import io.github.linusx1402.garrison.ai.DutyMigration.Found;
import io.github.linusx1402.garrison.ai.DutyMigration.Rule;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.model.SettlementKind;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class DutyMigrationTest {
    private static final long NOW = 12_345L;
    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
    private static final UUID LEADER = UUID.fromString("00000000-0000-0000-0000-0000000000a2");
    private static final UUID VILLAGE = UUID.fromString("00000000-0000-0000-0000-0000000000b1");
    private static final UUID BOARD = UUID.fromString("00000000-0000-0000-0000-0000000000b2");
    private static final UUID TERRITORY = UUID.fromString("00000000-0000-0000-0000-0000000000c1");
    private static final UUID ORPHAN_TERRITORY = UUID.fromString("00000000-0000-0000-0000-0000000000c2");
    private static final UUID POST = UUID.fromString("00000000-0000-0000-0000-0000000000d1");
    private static final GlobalPos IN_VILLAGE = GlobalPos.of(Level.OVERWORLD, new BlockPos(10, 64, 10));
    private static final GlobalPos IN_BOARD = GlobalPos.of(Level.OVERWORLD, new BlockPos(1000, 64, 0));
    private static final GlobalPos NOWHERE = GlobalPos.of(Level.OVERWORLD, new BlockPos(5000, 64, 5000));

    /** TERRITORY belongs to BOARD (exists); ORPHAN_TERRITORY's settlement is gone. */
    private static final DutyMigration.Lookups LOOKUPS = new DutyMigration.Lookups() {
        private final Map<GlobalPos, Found> at = new HashMap<>(Map.of(
                IN_VILLAGE, new Found(VILLAGE, SettlementKind.VILLAGE), IN_BOARD, new Found(BOARD, SettlementKind.BOARD)));

        @Override
        public Optional<UUID> territorySettlement(UUID territory) {
            return territory.equals(TERRITORY) ? Optional.of(BOARD) : Optional.empty();
        }

        @Override
        public Optional<Found> settlementAt(GlobalPos pos) {
            return Optional.ofNullable(at.get(pos));
        }
    };

    private static GuardDuty legacy(GuardDuty duty) {
        return duty.withModelVersion(GuardDuty.LEGACY);
    }

    private static GuardDuty claimed() {
        return GuardDuty.UNASSIGNED.withCommander(Optional.of(PLAYER));
    }

    private static DutyMigration.Result migrate(GuardDuty duty) {
        return DutyMigration.migrate(duty, LOOKUPS, NOW);
    }

    @Test
    void claimedWithTerritoryBecomesOwnedMember() {
        GuardDuty before = legacy(claimed().withRole(GuardRole.POST).withTerritoryId(Optional.of(TERRITORY))
                .withPostId(Optional.of(POST)).withHome(Optional.of(NOWHERE)));
        DutyMigration.Result r = migrate(before);
        assertEquals(Rule.R2_OWNED_MEMBER, r.rule());
        assertEquals(Optional.of(PLAYER), r.duty().commander(), "R1: the commander is kept");
        assertEquals(Optional.of(BOARD), r.duty().membership().settlement());
        assertEquals(NOW, r.duty().membership().memberSince());
        assertEquals(GuardKind.SETTLEMENT_OWNED, GuardKind.of(r.duty()));
        assertEquals(GuardRole.POST, r.duty().role());
        assertEquals(Optional.of(POST), r.duty().postId());
        assertEquals(Optional.of(NOWHERE), r.duty().home(), "R2 does not depend on where the guard or its home is");
    }

    @Test
    void claimedWithTerritoryOfGoneSettlementBecomesPersonal() {
        GuardDuty before = legacy(claimed().withRole(GuardRole.AREA).withTerritoryId(Optional.of(ORPHAN_TERRITORY)));
        DutyMigration.Result r = migrate(before);
        assertEquals(Rule.R3_PERSONAL, r.rule());
        assertEquals(GuardKind.PERSONAL, GuardKind.of(r.duty()));
        assertEquals(GuardRole.AREA, r.duty().role(), "role kept; DutyState.repair handles the missing territory");
        assertEquals(Optional.of(ORPHAN_TERRITORY), r.duty().territoryId());
    }

    @Test
    void otherClaimedGuardsBecomePersonal() {
        List<GuardDuty> cases = List.of(
                claimed().withRole(GuardRole.HOME).withHome(Optional.of(IN_VILLAGE)),
                claimed().withRole(GuardRole.STAY).withHome(Optional.of(NOWHERE)),
                claimed(),
                claimed().withRole(GuardRole.HOME).withHome(Optional.of(IN_BOARD)).withLeader(Optional.of(LEADER)));
        for (GuardDuty duty : cases) {
            DutyMigration.Result r = migrate(legacy(duty));
            assertEquals(Rule.R3_PERSONAL, r.rule(), "personal: " + duty);
            assertEquals(GuardKind.PERSONAL, GuardKind.of(r.duty()));
            assertEquals(duty.role(), r.duty().role(), "role kept");
            assertEquals(duty.home(), r.duty().home(), "home kept");
            assertEquals(duty.leader(), r.duty().leader(), "leader kept");
            assertEquals(Optional.of(PLAYER), r.duty().commander(), "commander kept");
        }
    }

    @Test
    void unclaimedHomeAtVillageBecomesVillageMember() {
        GuardDuty before = legacy(GuardDuty.UNASSIGNED.withRole(GuardRole.HOME).withHome(Optional.of(IN_VILLAGE)));
        DutyMigration.Result r = migrate(before);
        assertEquals(Rule.R4_VILLAGE_MEMBER, r.rule());
        assertEquals(GuardKind.VILLAGE, GuardKind.of(r.duty()));
        assertEquals(Optional.of(VILLAGE), r.duty().membership().settlement());
        assertEquals(NOW, r.duty().membership().memberSince());
        assertEquals(GuardRole.HOME, r.duty().role());
        assertEquals(Optional.of(IN_VILLAGE), r.duty().home());
    }

    @Test
    void unclaimedHomeAtBoardSettlementBecomesStray() {
        DutyMigration.Result r = migrate(legacy(GuardDuty.UNASSIGNED.withRole(GuardRole.HOME).withHome(Optional.of(IN_BOARD))));
        assertStray(r, Optional.empty());
    }

    @Test
    void unclaimedHomeOutsideEverySettlementBecomesStray() {
        DutyMigration.Result r = migrate(legacy(GuardDuty.UNASSIGNED.withRole(GuardRole.HOME).withHome(Optional.of(NOWHERE))));
        assertStray(r, Optional.empty());
    }

    @Test
    void unclaimedWithTerritoryBecomesMember() {
        GuardDuty before = legacy(GuardDuty.UNASSIGNED.withRole(GuardRole.PATROL).withTerritoryId(Optional.of(TERRITORY))
                .withHome(Optional.of(NOWHERE)));
        DutyMigration.Result r = migrate(before);
        assertEquals(Rule.R5_ASSIGNED_MEMBER, r.rule());
        assertEquals(GuardKind.VILLAGE, GuardKind.of(r.duty()), "an unowned member");
        assertEquals(Optional.of(BOARD), r.duty().membership().settlement());
        assertEquals(GuardRole.PATROL, r.duty().role());
        assertEquals(Optional.of(TERRITORY), r.duty().territoryId());
    }

    @Test
    void unclaimedWithTerritoryOfGoneSettlementBecomesStray() {
        DutyMigration.Result r = migrate(legacy(GuardDuty.UNASSIGNED.withRole(GuardRole.AREA)
                .withTerritoryId(Optional.of(ORPHAN_TERRITORY)).withHome(Optional.of(IN_VILLAGE))));
        assertStray(r, Optional.empty());
    }

    @Test
    void unclaimedFollowingBecomesStrayAndKeepsLeader() {
        DutyMigration.Result r = migrate(legacy(GuardDuty.UNASSIGNED.withRole(GuardRole.STAY)
                .withHome(Optional.of(NOWHERE)).withLeader(Optional.of(LEADER))));
        assertStray(r, Optional.of(LEADER));
    }

    @Test
    void emptyLegacyDutyStaysAStray() {
        // A garbage duty tag decodes to an empty legacy duty (M3a-S1): the migration only stamps the version.
        DutyMigration.Result r = migrate(legacy(GuardDuty.UNASSIGNED));
        assertStray(r, Optional.empty());
        assertEquals(GuardDuty.UNASSIGNED, r.duty());
    }

    @Test
    void resultAlwaysHasTheCurrentVersion() {
        List<GuardDuty> cases = List.of(
                claimed().withRole(GuardRole.AREA).withTerritoryId(Optional.of(TERRITORY)),
                claimed(),
                GuardDuty.UNASSIGNED.withRole(GuardRole.HOME).withHome(Optional.of(IN_VILLAGE)),
                GuardDuty.UNASSIGNED.withRole(GuardRole.AREA).withTerritoryId(Optional.of(TERRITORY)),
                GuardDuty.UNASSIGNED.withRole(GuardRole.HOME).withHome(Optional.of(NOWHERE)));
        for (GuardDuty duty : cases) {
            GuardDuty once = migrate(legacy(duty)).duty();
            assertEquals(GuardDuty.MODEL_VERSION, once.modelVersion(), "current version: " + duty);
            DutyMigration.Result twice = migrate(once);
            assertEquals(Rule.CURRENT, twice.rule(), "a migrated duty is not migrated again");
            assertEquals(once, twice.duty(), "migrating twice equals migrating once");
        }
    }

    @Test
    void currentDutyIsTheIdentity() {
        List<GuardDuty> cases = List.of(GuardDuty.UNASSIGNED,
                GuardDuty.UNASSIGNED.withRole(GuardRole.HOME).withHome(Optional.of(IN_BOARD)),
                claimed().withRole(GuardRole.AREA).withTerritoryId(Optional.of(ORPHAN_TERRITORY)),
                GuardDuty.UNASSIGNED.withMembership(Membership.PENDING_VILLAGE));
        for (GuardDuty duty : cases) {
            DutyMigration.Result r = migrate(duty);
            assertEquals(Rule.CURRENT, r.rule());
            assertSame(duty, r.duty());
        }
    }

    @Test
    void originIsKept() {
        UUID origin = UUID.fromString("00000000-0000-0000-0000-0000000000e1");
        GuardDuty before = legacy(claimed().withMembership(Membership.NONE.withOrigin(Optional.of(origin))));
        assertEquals(Optional.of(origin), migrate(before).duty().membership().origin());
    }

    private static void assertStray(DutyMigration.Result r, Optional<UUID> leader) {
        assertEquals(Rule.R6_STRAY, r.rule());
        GuardDuty d = r.duty();
        assertEquals(GuardKind.STRAY, GuardKind.of(d));
        assertEquals(GuardRole.UNASSIGNED, d.role());
        assertTrue(d.home().isEmpty() && d.territoryId().isEmpty() && d.postId().isEmpty() && d.routeId().isEmpty(),
                "home, territory, post and route cleared: " + d);
        assertEquals(leader, d.leader(), "leader kept");
        assertTrue(d.commander().isEmpty());
        assertEquals(GuardDuty.MODEL_VERSION, d.modelVersion());
    }
}
