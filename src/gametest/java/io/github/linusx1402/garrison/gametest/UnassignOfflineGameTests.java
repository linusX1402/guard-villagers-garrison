package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.command.OfflineUnassign;
import io.github.linusx1402.garrison.command.PersonalService;
import io.github.linusx1402.garrison.command.PostHolders;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Unassigning a guard that is not loaded: the roster entry goes back to HOME at once and frees the post, a pending record
 * makes the guard follow when it loads, a player without rights is refused, and the personal screen's action works too.
 */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class UnassignOfflineGameTests {
    private static final int Z = -150_000;

    private UnassignOfflineGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "unassign_offline_post_then_load", 400, -90_000, Z, UnassignOfflineGameTests::postThenLoad);
        M3aArena.register(event, "unassign_offline_denied", 400, -92_000, Z, UnassignOfflineGameTests::denied);
        M3aArena.register(event, "unassign_offline_personal_action", 400, -94_000, Z, UnassignOfflineGameTests::personalAction);
    }

    private static Settlement settlement(M3aArena a) {
        Settlement s = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.ground(0, 0));
        a.onRelease(() -> a.data().removeSettlement(s.id()));
        return s;
    }

    private static GuardDuty postDuty(Settlement s, UUID owner, UUID territory, UUID post) {
        return GuardDuty.UNASSIGNED.withRole(GuardRole.POST).withHome(Optional.of(GlobalPos.of(s.dimension(), s.center())))
                .withCommander(Optional.of(owner)).withMembership(Membership.NONE.joined(s.id(), 10))
                .withTerritoryId(Optional.of(territory)).withPostId(Optional.of(post));
    }

    /** A roster entry of a guard that is not in the world (post duty, member of {@code s}). */
    private static RosterEntry postEntry(M3aArena a, Settlement s, UUID id, UUID owner, UUID territory, UUID post) {
        RosterEntry e = new RosterEntry(id, "", Optional.of(owner), Optional.of(s.id()), GuardRole.POST, Optional.of(territory),
                GlobalPos.of(a.level.dimension(), a.ground(4, 4)), 0L, 10L, false, false, Optional.empty(), Optional.of(post),
                Optional.empty(), Optional.of(GlobalPos.of(s.dimension(), s.center())));
        a.data().putRoster(e);
        a.onRelease(() -> a.data().removeRoster(id));
        return e;
    }

    private static Guard guardWithId(M3aArena a, UUID id, BlockPos pos, GuardDuty duty) {
        Guard guard = GuardEntityType.GUARD.get().create(a.level, EntitySpawnReason.COMMAND);
        guard.setUUID(id);
        guard.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        guard.setPersistenceRequired();
        guard.setNoAi(true);
        guard.setData(ModAttachments.GUARD_DUTY, duty);
        a.level.addFreshEntity(guard);
        a.track(guard);
        return guard;
    }

    private static void poll(M3aArena a, int ticksLeft, BooleanSupplier done, Supplier<String> why, Runnable then) {
        a.later(1, () -> {
            if (done.getAsBoolean()) then.run();
            else if (ticksLeft <= 0) a.check(false, why.get());
            else poll(a, ticksLeft - 1, done, why, then);
        });
    }

    private static String key(GuardOrders.Result r) {
        return r.refusal() != null && r.refusal().getContents() instanceof TranslatableContents t ? t.getKey() : "";
    }

    /** (a) The unloaded post guard is HOME at once with its post free and a record; (b) loading applies it and drops the record. */
    private static void postThenLoad(M3aArena a) {
        Settlement s = settlement(a);
        ServerPlayer owner = a.player(a.ground(0, 0), false);
        UUID id = UUID.randomUUID();
        UUID territory = UUID.randomUUID();
        UUID post = UUID.randomUUID();
        RosterEntry before = postEntry(a, s, id, owner.getUUID(), territory, post);
        a.onRelease(() -> a.data().removePendingUnassign(id));
        a.check(PostHolders.claims(a.level.getServer(), java.util.List.of(before)).get(0).post().equals(Optional.of(post)), "the post is held before");

        GuardOrders.Result result = OfflineUnassign.apply(owner, id);
        a.check(result.success(), "the owner may unassign it: " + key(result));
        RosterEntry after = a.data().rosterEntry(id).orElse(null);
        a.check(after != null && after.role() == GuardRole.HOME && after.territory().isEmpty() && after.post().isEmpty()
                && after.route().isEmpty() && !after.following() && after.owner().equals(before.owner())
                && after.settlement().equals(before.settlement()) && after.home().equals(before.home()),
                "the roster entry is HOME without a post at once, owner and settlement stay: " + after);
        a.check(PostHolders.claims(a.level.getServer(), java.util.List.of(after)).get(0).post().isEmpty(), "the post is free for others");
        a.check(a.data().pendingUnassign(id).isPresent(), "a record is pending");

        // It loads later with the duty it was saved with.
        Guard guard = guardWithId(a, id, a.ground(2, 2), postDuty(s, owner.getUUID(), territory, post));
        poll(a, 200, () -> a.data().pendingUnassign(id).isEmpty(),
                () -> "the record was not applied: " + M3aArena.duty(guard), () -> {
                    GuardDuty d = M3aArena.duty(guard);
                    a.check(d.role() == GuardRole.HOME && d.territoryId().isEmpty() && d.postId().isEmpty(), "the guard is HOME: " + d);
                    a.check(a.data().rosterEntry(id).map(e -> e.role() == GuardRole.HOME && e.post().isEmpty()).orElse(false),
                            "the roster still says HOME: " + a.data().rosterEntry(id));
                    a.finish();
                });
    }

    /** (c) A player who may give no orders is refused with the loaded path's message key; nothing changes. */
    private static void denied(M3aArena a) {
        Settlement s = settlement(a);
        UUID id = UUID.randomUUID();
        UUID someoneElse = UUID.randomUUID();
        RosterEntry before = postEntry(a, s, id, someoneElse, UUID.randomUUID(), UUID.randomUUID());
        ServerPlayer stranger = a.player(a.ground(0, 0), false);
        GuardOrders.Result result = OfflineUnassign.apply(stranger, id);
        a.check(!result.success() && key(result).equals("message.guardvillagersgarrison.order.denied"), "refused as denied: " + key(result));
        a.check(a.data().rosterEntry(id).equals(Optional.of(before)) && a.data().pendingUnassign(id).isEmpty(), "nothing changed");
        a.finish();
    }

    /** (d) A settlement guard owned by the player, through the personal screen's action. */
    private static void personalAction(M3aArena a) {
        Settlement s = settlement(a);
        ServerPlayer owner = a.player(a.ground(0, 0), false);
        UUID id = UUID.randomUUID();
        postEntry(a, s, id, owner.getUUID(), UUID.randomUUID(), UUID.randomUUID());
        a.onRelease(() -> a.data().removePendingUnassign(id));
        PersonalService.Done done = PersonalService.unassign(owner, id);
        a.check(done.result().success(), "unassigned while unloaded: " + key(done.result()));
        a.check(a.data().rosterEntry(id).map(e -> e.role() == GuardRole.HOME && e.post().isEmpty()).orElse(false)
                && a.data().pendingUnassign(id).isPresent(), "roster HOME and a record: " + a.data().rosterEntry(id));
        a.finish();
    }
}
