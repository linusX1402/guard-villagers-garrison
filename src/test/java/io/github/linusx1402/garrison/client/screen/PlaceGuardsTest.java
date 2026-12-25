package io.github.linusx1402.garrison.client.screen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.linusx1402.garrison.client.screen.PlaceGuards.Kind;
import io.github.linusx1402.garrison.client.screen.PlaceGuards.Member;
import io.github.linusx1402.garrison.client.screen.PlaceGuards.Target;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.network.GuardAssignment;
import io.github.linusx1402.garrison.network.GuardEntry;
import io.github.linusx1402.garrison.network.GuardEquipment;
import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.network.GuardStatus;
import io.github.linusx1402.garrison.network.RosterRow;
import io.github.linusx1402.garrison.rules.CommandPolicy.Order;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class PlaceGuardsTest {
    private static final UUID T = new UUID(1, 1);
    private static final UUID POST1 = new UUID(2, 1);
    private static final UUID POST2 = new UUID(2, 2);
    private static final UUID ROUTE1 = new UUID(3, 1);
    private static final UUID ROUTE2 = new UUID(3, 2);
    private static final UUID SHORT = new UUID(3, 3);

    private static Territory territory() {
        return new Territory(T, "North", new UUID(9, 9), new UUID(9, 8), List.of(),
                List.of(new Post(POST1, BlockPos.ZERO, "Gate"), new Post(POST2, BlockPos.ZERO, "Tower")),
                List.of(new PatrolRoute(SHORT, "Stub", List.of(BlockPos.ZERO), Optional.empty()),
                        new PatrolRoute(ROUTE1, "Wall", List.of(BlockPos.ZERO, new BlockPos(5, 0, 0)), Optional.empty()),
                        new PatrolRoute(ROUTE2, "Ring", List.of(BlockPos.ZERO, new BlockPos(5, 0, 0)), Optional.empty())));
    }

    private static Member m(int id, String name, int number, GuardRole role, Optional<UUID> post, Optional<UUID> route) {
        return new Member(new UUID(5, id), id, name, number, role, Optional.of(T), post, route, true);
    }

    private static GuardEntry entry(int id, String name, GuardRole role, String settlement, int orders, int number, Optional<UUID> post) {
        GuardStatus status = new GuardStatus(false, GuardKind.SETTLEMENT_OWNED, orders, GuardStatus.RecruitOffer.NONE, GuardStatus.MoveOffer.NONE,
                new GuardStatus.Ownership("Alex", true, settlement, ""), GuardStatus.Follow.NONE, new UUID(5, id),
                new GuardAssignment(post, Optional.empty(), number, Optional.empty()));
        return new GuardEntry(id, name, role, Optional.of(T), "Alex", 20, 20, GuardEntry.Relation.OWN, true, true, false,
                GuardEquipment.EMPTY, Optional.empty(), status);
    }

    @Test
    void postHoldersAreFoundByPostAndRole() {
        Territory t = territory();
        List<Member> all = List.of(m(1, "Ulf", 0, GuardRole.POST, Optional.of(POST1), Optional.empty()),
                m(2, "Ann", 0, GuardRole.POST, Optional.of(POST2), Optional.empty()),
                m(3, "Bob", 0, GuardRole.AREA, Optional.empty(), Optional.empty()));
        List<Member> at = PlaceGuards.at(all, t, new Target(T, Kind.POST, POST1));
        assertEquals(List.of("Ulf"), at.stream().map(Member::name).toList());
    }

    @Test
    void aPatrolWithoutARouteCountsForTheFirstUsableOne() {
        Territory t = territory();
        Member own = m(1, "Ulf", 0, GuardRole.PATROL, Optional.empty(), Optional.of(ROUTE2));
        Member blank = m(2, "Ann", 0, GuardRole.PATROL, Optional.empty(), Optional.empty());
        Member onShort = m(3, "Bob", 0, GuardRole.PATROL, Optional.empty(), Optional.of(SHORT));
        List<Member> all = List.of(own, blank, onShort);
        assertEquals(List.of("Ann", "Bob"), PlaceGuards.at(all, t, new Target(T, Kind.ROUTE, ROUTE1)).stream().map(Member::name).toList());
        assertEquals(List.of("Ulf"), PlaceGuards.at(all, t, new Target(T, Kind.ROUTE, ROUTE2)).stream().map(Member::name).toList());
    }

    @Test
    void areaGuardsAreTheTerritoryWide() {
        Territory t = territory();
        Member elsewhere = new Member(new UUID(5, 7), 7, "Zed", 0, GuardRole.AREA, Optional.of(new UUID(8, 8)), Optional.empty(), Optional.empty(), true);
        List<Member> all = List.of(m(1, "Ulf", 0, GuardRole.AREA, Optional.empty(), Optional.empty()), elsewhere);
        assertEquals(List.of("Ulf"), PlaceGuards.at(all, t, new Target(T, Kind.AREAS, T)).stream().map(Member::name).toList());
    }

    @Test
    void membersAreOnlyThisSettlementsAndAssignNeedsTheBit() {
        int assign = Order.ASSIGN.bit();
        List<GuardEntry> guards = List.of(
                entry(1, "Ulf", GuardRole.AREA, "Hold", assign, 1, Optional.empty()),
                entry(2, "Ann", GuardRole.HOME, "Other", assign, 0, Optional.empty()),
                entry(3, "Bob", GuardRole.HOME, "", assign, 0, Optional.empty()),
                entry(4, "Cat", GuardRole.HOME, "Hold", 0, 0, Optional.empty()));
        RosterRow far = new RosterRow(new UUID(6, 1), "Dan", "Alex", GuardKind.SETTLEMENT_OWNED, GuardRole.POST, Optional.of(T),
                GlobalPos.of(Level.OVERWORLD, BlockPos.ZERO), false, true, new GuardAssignment(Optional.of(POST1), Optional.empty(), 2, Optional.empty()));
        List<Member> all = PlaceGuards.members(guards, List.of(far), "Hold");
        assertEquals(List.of("Ulf", "Cat", "Dan"), all.stream().map(Member::name).toList());
        assertTrue(all.get(0).mayAssign());
        assertFalse(all.get(1).mayAssign());
        assertFalse(all.get(2).loaded());
        assertEquals(2, all.get(2).number());
        // The picker drops the loaded guard without the bit; the unloaded one stays, after the loaded ones.
        List<Member> picker = PlaceGuards.candidates(all, territory(), new Target(T, Kind.POST, POST2));
        assertEquals(List.of("Ulf", "Dan"), picker.stream().map(Member::name).toList());
        // A guard already at the post is left out.
        assertEquals(List.of("Ulf"), PlaceGuards.candidates(all, territory(), new Target(T, Kind.POST, POST1)).stream().map(Member::name).toList());
    }

    @Test
    void namesSortCaseBlindThenByNumber() {
        List<Member> all = List.of(m(1, "ulf", 2, GuardRole.HOME, Optional.empty(), Optional.empty()),
                m(2, "Ulf", 1, GuardRole.HOME, Optional.empty(), Optional.empty()),
                m(3, "", 1, GuardRole.HOME, Optional.empty(), Optional.empty()),
                m(4, "Abe", 0, GuardRole.HOME, Optional.empty(), Optional.empty()));
        List<Member> picker = PlaceGuards.candidates(all, territory(), new Target(T, Kind.POST, POST1));
        assertEquals(List.of(4, 3, 2, 1), picker.stream().map(Member::entityId).toList());
    }

    @Test
    void aTargetThatIsGoneDoesNotExist() {
        Territory t = territory();
        assertTrue(PlaceGuards.exists(t, new Target(T, Kind.POST, POST1)));
        assertFalse(PlaceGuards.exists(t, new Target(T, Kind.POST, new UUID(0, 5))));
        assertFalse(PlaceGuards.exists(t, new Target(new UUID(0, 6), Kind.ROUTE, ROUTE1)));
        assertFalse(PlaceGuards.exists(t, new Target(T, Kind.AREAS, T)), "no areas left");
    }

    @Test
    void settlementsWithTheSameNameAreToldApartById() {
        UUID a = new UUID(7, 1);
        UUID b = new UUID(7, 2);
        GuardEntry inA = withSettlement(entry(1, "Ulf", GuardRole.POST, "Eastbrook", 0, 0, Optional.empty()), a);
        GuardEntry inB = withSettlement(entry(2, "Bo", GuardRole.POST, "Eastbrook", 0, 0, Optional.empty()), b);
        List<Member> got = PlaceGuards.members(List.of(inA, inB), List.of(), a);
        assertEquals(1, got.size());
        assertEquals("Ulf", got.get(0).name());
        assertEquals(2, PlaceGuards.members(List.of(inA, inB), List.of(), "Eastbrook").size(), "the old name overload cannot tell them apart");
        assertEquals(0, PlaceGuards.members(List.of(entry(3, "Cy", GuardRole.POST, "Eastbrook", 0, 0, Optional.empty())), List.of(), a).size(),
                "no id, no member");
    }

    private static GuardEntry withSettlement(GuardEntry e, UUID id) {
        GuardStatus s = e.status();
        GuardStatus.Ownership o = s.ownership();
        GuardStatus status = new GuardStatus(s.stuck(), s.kind(), s.orders(), s.recruit(), s.move(),
                new GuardStatus.Ownership(o.ownerName(), o.ownerIsViewer(), o.settlementName(), o.originName(), Optional.of(id)), s.follow(), s.guard(), s.assignment());
        return new GuardEntry(e.entityId(), e.name(), e.role(), e.territoryId(), e.commanderName(), e.health(), e.maxHealth(), e.relation(), e.maySimple(),
                e.mayFull(), e.away(), e.equipment(), e.routeId(), status);
    }
}
