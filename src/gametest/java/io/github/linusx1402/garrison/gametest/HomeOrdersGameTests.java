package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Set home only moves the home (duty, follow stay); hold position stores the home it ends at, Cancel stay goes back to it. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class HomeOrdersGameTests {
    private static final int Z = -190_000;

    private HomeOrdersGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "set_home_keeps_area_and_post", 100, 410_000, Z, HomeOrdersGameTests::keepsTerritoryDuty);
        M3aArena.register(event, "set_home_keeps_follow", 100, 412_000, Z, HomeOrdersGameTests::keepsFollow);
        M3aArena.register(event, "hold_cancel_restores_personal_home", 100, 414_000, Z, HomeOrdersGameTests::personalHold);
        M3aArena.register(event, "hold_cancel_restores_member_home", 100, 416_000, Z, HomeOrdersGameTests::memberHold);
    }

    private static GlobalPos at(M3aArena a, BlockPos pos) {
        return GlobalPos.of(a.level.dimension(), pos);
    }

    private static GuardDuty owned(ServerPlayer owner, GuardRole role, BlockPos home, M3aArena a) {
        return GuardDuty.UNASSIGNED.withCommander(Optional.of(owner.getUUID())).withRole(role).withHome(Optional.of(at(a, home)));
    }

    private static Guard guard(M3aArena a, GuardDuty duty, BlockPos pos) {
        Guard g = a.guard(pos, duty, true);
        Rosters.update(g);
        a.onRelease(() -> a.data().removeRoster(g.getUUID()));
        return g;
    }

    private static void keepsTerritoryDuty(M3aArena a) {
        ServerPlayer owner = a.player(a.ground(0, 0), true);
        UUID territory = UUID.randomUUID();
        UUID post = UUID.randomUUID();
        BlockPos first = a.ground(4, 4);
        BlockPos spot = a.ground(6, 6);
        Guard area = guard(a, owned(owner, GuardRole.AREA, first, a).withTerritoryId(Optional.of(territory)), first);
        a.check(GuardOrders.setHome(owner, area, spot).success(), "set home during AREA");
        GuardDuty d = M3aArena.duty(area);
        a.check(d.role() == GuardRole.AREA && d.territoryId().equals(Optional.of(territory)), "the area duty stays: " + d);
        a.check(d.home().equals(Optional.of(at(a, spot))), "the home moved: " + d.home());
        Guard posted = guard(a, owned(owner, GuardRole.POST, first, a).withTerritoryId(Optional.of(territory)).withPostId(Optional.of(post)), first);
        a.check(GuardOrders.setHome(owner, posted, spot).success(), "set home during POST");
        d = M3aArena.duty(posted);
        a.check(d.role() == GuardRole.POST && d.postId().equals(Optional.of(post)) && d.territoryId().equals(Optional.of(territory)),
                "the post duty stays: " + d);
        a.check(d.home().equals(Optional.of(at(a, spot))), "the home moved: " + d.home());
        Guard free = guard(a, GuardDuty.UNASSIGNED.withCommander(Optional.of(owner.getUUID())), first);
        a.check(GuardOrders.setHome(owner, free, spot).success() && M3aArena.duty(free).role() == GuardRole.HOME, "no duty: it gets HOME");
        a.finish();
    }

    private static void keepsFollow(M3aArena a) {
        ServerPlayer owner = a.player(a.ground(0, 0), true);
        BlockPos first = a.ground(4, 4);
        Guard g = guard(a, owned(owner, GuardRole.HOME, first, a), first);
        a.check(GuardOrders.follow(owner, g).success() && g.isFollowing(), "follows");
        a.check(GuardOrders.setHome(owner, g, a.ground(6, 6)).success(), "set home while following");
        GuardDuty d = M3aArena.duty(g);
        a.check(g.isFollowing() && d.leader().equals(Optional.of(owner.getUUID())), "still following: " + d);
        a.check(d.home().equals(Optional.of(at(a, a.ground(6, 6)))), "the home moved: " + d.home());
        a.finish();
    }

    private static void personalHold(M3aArena a) {
        ServerPlayer owner = a.player(a.ground(0, 0), true);
        BlockPos home = a.ground(4, 4);
        BlockPos held = a.ground(5, 5);
        BlockPos moved = a.ground(6, 6);
        Guard g = guard(a, owned(owner, GuardRole.HOME, home, a), home);
        a.check(!GuardOrders.cancelStay(owner, g).success(), "no cancel without a hold");
        a.check(GuardOrders.stay(owner, g, held).success(), "stay");
        GuardDuty d = M3aArena.duty(g);
        a.check(d.role() == GuardRole.STAY && d.home().equals(Optional.of(at(a, held))) && d.heldHome().equals(Optional.of(at(a, home))),
                "the hold keeps the old home: " + d);
        a.check(GuardOrders.stay(owner, g, moved).success() && M3aArena.duty(g).heldHome().equals(Optional.of(at(a, home))),
                "a second Stay keeps the first held home");
        a.check(GuardOrders.cancelStay(owner, g).success(), "cancel");
        d = M3aArena.duty(g);
        a.check(d.role() == GuardRole.HOME && d.home().equals(Optional.of(at(a, home))) && d.heldHome().isEmpty(), "back at the old home: " + d);
        // Set home during a hold changes the home the cancel goes back to; the hold goes on.
        a.check(GuardOrders.stay(owner, g, held).success(), "stay again");
        a.check(GuardOrders.setHome(owner, g, moved).success(), "set home during the hold");
        d = M3aArena.duty(g);
        a.check(d.role() == GuardRole.STAY && d.home().equals(Optional.of(at(a, held))) && d.heldHome().equals(Optional.of(at(a, moved))),
                "the hold goes on, the held home moved: " + d);
        a.check(GuardOrders.cancelStay(owner, g).success() && M3aArena.duty(g).home().equals(Optional.of(at(a, moved))), "cancel goes to the new home");
        a.finish();
    }

    private static void memberHold(M3aArena a) {
        Settlement s = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.ground(0, 0));
        a.onRelease(() -> a.data().removeSettlement(s.id()));
        ServerPlayer owner = a.player(a.ground(0, 0), true);
        BlockPos home = a.ground(4, 4);
        GuardDuty member = GuardDuty.UNASSIGNED.withCommander(Optional.of(owner.getUUID())).withRole(GuardRole.HOME)
                .withHome(Optional.of(at(a, home))).withMembership(Membership.NONE.joined(s.id(), 1L));
        Guard g = guard(a, member, home);
        a.check(GuardOrders.stay(owner, g, a.ground(5, 5)).success(), "member stays");
        a.check(GuardOrders.cancelStay(owner, g).success(), "member cancels");
        GuardDuty d = M3aArena.duty(g);
        a.check(d.role() == GuardRole.HOME && d.home().equals(Optional.of(at(a, home))), "member back at its home: " + d);
        // Without a home before the hold, a member goes to the settlement centre.
        Guard homeless = guard(a, member.withHome(Optional.empty()), home);
        a.check(GuardOrders.stay(owner, homeless, a.ground(5, 5)).success(), "homeless member stays");
        a.check(GuardOrders.cancelStay(owner, homeless).success(), "and cancels");
        a.check(M3aArena.duty(homeless).home().equals(Optional.of(GlobalPos.of(s.dimension(), s.center()))), "the centre is the home: " + M3aArena.duty(homeless).home());
        a.finish();
    }
}
