package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.DutyZone;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.network.GuardAssignment;
import io.github.linusx1402.garrison.network.HomeMode;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** "Roam settlement": a member drops its own home and roams the claim; setting a home switches back; non-members are refused. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class RoamSettlementGameTests {
    private static final int Z = -176_000;

    private RoamSettlementGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "roam_member_with_own_home", 100, 400_000, Z, RoamSettlementGameTests::member);
        M3aArena.register(event, "roam_refused_for_a_non_member", 100, 402_000, Z, RoamSettlementGameTests::nonMember);
        M3aArena.register(event, "roam_set_home_switches_back", 100, 404_000, Z, RoamSettlementGameTests::switchBack);
        M3aArena.register(event, "roam_refused_for_a_stranger", 100, 406_000, Z, RoamSettlementGameTests::stranger);
    }

    private static Settlement settlement(M3aArena a) {
        Settlement s = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.ground(0, 0));
        a.onRelease(() -> a.data().removeSettlement(s.id()));
        return s;
    }

    private static Guard guard(M3aArena a, GuardDuty duty, BlockPos at) {
        Guard g = a.guard(at, duty, true);
        Rosters.update(g);
        a.onRelease(() -> a.data().removeRoster(g.getUUID()));
        return g;
    }

    private static GuardDuty memberDuty(M3aArena a, Settlement s, BlockPos home) {
        return GuardDuty.UNASSIGNED.withRole(GuardRole.HOME).withHome(Optional.of(GlobalPos.of(a.level.dimension(), home)))
                .withMembership(Membership.NONE.joined(s.id(), 1L));
    }

    private static GuardAssignment assignment(M3aArena a, Guard g) {
        GuardDuty duty = M3aArena.duty(g);
        GarrisonData data = a.data();
        return GuardAssignment.of(duty.postId(), duty.routeId(), 0, duty.home(), "", duty.role(),
                io.github.linusx1402.garrison.command.Homes.centre(data, duty.membership().settlement()));
    }

    private static void member(M3aArena a) {
        Settlement s = settlement(a);
        ServerPlayer owner = a.player(a.ground(0, 0), true);
        Guard g = guard(a, memberDuty(a, s, a.ground(6, 6)), a.ground(6, 6));
        a.check(assignment(a, g).mode() == HomeMode.CIRCLE && assignment(a, g).mayRoam(), "a member with its own home is offered the order");
        a.check(GuardOrders.roamSettlement(owner, g).success(), "the order is accepted");
        GuardDuty after = M3aArena.duty(g);
        a.check(after.role() == GuardRole.HOME, "still a home guard: " + after);
        a.check(after.home().equals(Optional.of(GlobalPos.of(s.dimension(), s.center()))), "the home is the settlement centre: " + after.home());
        a.check(DutyZone.isAutomaticHome(after, s), "that is the automatic home");
        a.check(assignment(a, g).mode() == HomeMode.SETTLEMENT && !assignment(a, g).mayRoam(), "the panel says it roams the settlement");
        a.finish();
    }

    private static void nonMember(M3aArena a) {
        ServerPlayer owner = a.player(a.ground(0, 0), true);
        GuardDuty duty = GuardDuty.UNASSIGNED.withRole(GuardRole.HOME)
                .withHome(Optional.of(GlobalPos.of(a.level.dimension(), a.ground(5, 5))));
        Guard g = guard(a, duty, a.ground(5, 5));
        GuardOrders.Result result = GuardOrders.roamSettlement(owner, g);
        a.check(!result.success(), "no settlement: refused");
        a.check(M3aArena.duty(g).home().equals(duty.home()), "nothing changed");
        a.check(!assignment(a, g).mayRoam() && assignment(a, g).mode() == HomeMode.CIRCLE, "no offer without a settlement");
        a.finish();
    }

    private static void switchBack(M3aArena a) {
        Settlement s = settlement(a);
        ServerPlayer owner = a.player(a.ground(0, 0), true);
        BlockPos spot = a.ground(7, 7);
        Guard g = guard(a, memberDuty(a, s, a.ground(6, 6)), a.ground(6, 6));
        a.check(GuardOrders.roamSettlement(owner, g).success(), "roam");
        a.check(GuardOrders.setHome(owner, g, spot).success(), "set a home again");
        GuardDuty after = M3aArena.duty(g);
        a.check(after.home().equals(Optional.of(GlobalPos.of(s.dimension(), spot))), "the home is the new spot: " + after.home());
        a.check(!DutyZone.isAutomaticHome(after, s), "no longer automatic");
        a.check(assignment(a, g).mode() == HomeMode.CIRCLE && assignment(a, g).mayRoam(), "back to a home circle");
        a.finish();
    }

    private static void stranger(M3aArena a) {
        Settlement s = settlement(a);
        ServerPlayer stranger = a.player(a.ground(0, 0), false);
        Guard g = guard(a, memberDuty(a, s, a.ground(6, 6)), a.ground(6, 6));
        GuardDuty before = M3aArena.duty(g);
        a.check(!GuardOrders.roamSettlement(stranger, g).success(), "a player without the home permission is refused");
        a.check(M3aArena.duty(g).equals(before), "nothing changed");
        a.finish();
    }
}
