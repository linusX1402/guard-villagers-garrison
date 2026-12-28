package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.command.SettlementService;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.network.ActionResultPayload;
import io.github.linusx1402.garrison.network.BoardAction;
import io.github.linusx1402.garrison.network.BoardActionPayload;
import io.github.linusx1402.garrison.network.GarrisonNetwork;
import io.github.linusx1402.garrison.network.ServerHandlers;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.registry.ModBlocks;
import io.github.linusx1402.garrison.rules.DissolveRule;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Phase 3 "Dissolve" (M3c-S3): village guards become strays; owned members go back to their owners while they have
 * free personal slots (oldest membership first), the rest become strays; unloaded members through the roster and a
 * saved outcome, applied when they load; the fallback for a guard without a saved outcome; the counts in the result.
 */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class DissolveRulesGameTests {
    private static final int Z = -140_000;

    private DissolveRulesGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "dissolve_village_guards_stray", 400, -90_000, Z, DissolveRulesGameTests::villageGuardsStray);
        M3aArena.register(event, "dissolve_owned_by_slots", 400, -92_000, Z, DissolveRulesGameTests::ownedBySlots);
        M3aArena.register(event, "dissolve_unloaded_outcomes", 400, -94_000, Z, DissolveRulesGameTests::unloadedOutcomes);
        M3aArena.register(event, "dissolve_fallback_without_record", 400, -96_000, Z, DissolveRulesGameTests::fallbackWithoutRecord);
        M3aArena.register(event, "dissolve_counts_message", 400, -98_000, Z, DissolveRulesGameTests::countsMessage);
    }

    // ---- helpers --------------------------------------------------------------------------------------------

    private static Settlement settlement(M3aArena a, SettlementKind kind) {
        Settlement s = a.data().registerSettlement(kind, a.level.dimension(), a.ground(0, 0));
        a.onRelease(() -> {
            a.data().removeSettlement(s.id());
            a.data().clearDissolved(s.dimension(), s.center(), 1);
        });
        return s;
    }

    private static GlobalPos centre(Settlement s) {
        return GlobalPos.of(s.dimension(), s.center());
    }

    /** A member of {@code s} since {@code since}, HOME at the centre (as adoption would make it). */
    private static GuardDuty member(Settlement s, Optional<UUID> owner, long since) {
        return GuardDuty.UNASSIGNED.withRole(GuardRole.HOME).withHome(Optional.of(centre(s))).withCommander(owner)
                .withMembership(Membership.NONE.joined(s.id(), since));
    }

    private static GuardDuty personal(UUID owner, GlobalPos spot) {
        return GuardDuty.UNASSIGNED.withRole(GuardRole.STAY).withHome(Optional.of(spot)).withCommander(Optional.of(owner));
    }

    /** A guard with a fixed UUID (an unloaded guard that loads now with its saved duty). */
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

    private static RosterEntry rosterOnly(M3aArena a, UUID id, Optional<UUID> owner, Settlement s, long since) {
        RosterEntry e = new RosterEntry(id, "", owner, Optional.of(s.id()), GuardRole.HOME, Optional.empty(),
                GlobalPos.of(a.level.dimension(), a.ground(4, 4)), 0L, since, false, false);
        a.data().putRoster(e);
        a.onRelease(() -> {
            a.data().removeRoster(id);
            a.data().removeDissolveOutcome(id);
        });
        return e;
    }

    /** True for a stray as a dissolve leaves it: no owner, leader, membership, role or home. */
    private static boolean stray(GuardDuty d) {
        return d.owner().isEmpty() && d.leader().isEmpty() && !d.membership().isMember() && d.role() == GuardRole.UNASSIGNED
                && d.home().isEmpty() && d.territoryId().isEmpty() && d.postId().isEmpty() && d.routeId().isEmpty();
    }

    /** True for a guard that went back to {@code owner}: owner kept, no membership, HOME at the old centre. */
    private static boolean returned(GuardDuty d, UUID owner, GlobalPos centre) {
        return d.owner().equals(Optional.of(owner)) && !d.membership().isMember() && d.role() == GuardRole.HOME
                && d.home().equals(Optional.of(centre)) && d.territoryId().isEmpty();
    }

    private static void withPersonalCap(M3aArena a, int cap) {
        int before = GarrisonConfig.PERSONAL_GUARD_CAP.get();
        a.onRelease(() -> GarrisonConfig.PERSONAL_GUARD_CAP.set(before));
        GarrisonConfig.PERSONAL_GUARD_CAP.set(cap);
    }

    /** Polls every tick until {@code done}, then runs {@code then}; at the deadline fails with {@code why} (cleanup runs either way). */
    private static void poll(M3aArena a, int ticksLeft, BooleanSupplier done, Supplier<String> why, Runnable then) {
        a.later(1, () -> {
            if (done.getAsBoolean()) then.run();
            else if (ticksLeft <= 0) a.check(false, why.get());
            else poll(a, ticksLeft - 1, done, why, then);
        });
    }

    // ---- tests ----------------------------------------------------------------------------------------------

    /** Loaded village members become strays: no owner, not on any roster, UNASSIGNED. */
    private static void villageGuardsStray(M3aArena a) {
        Settlement s = settlement(a, SettlementKind.VILLAGE);
        Guard v1 = a.guard(a.ground(2, 2), member(s, Optional.empty(), 10), true);
        Guard v2 = a.guard(a.ground(3, 2), member(s, Optional.empty(), 0).withLeader(Optional.of(UUID.randomUUID())), true);
        a.later(2, () -> {
            a.check(a.data().members(s.id()).size() == 2, "both are listed as members: " + a.data().members(s.id()));
            SettlementService.Dissolved done = SettlementService.dissolve(a.level.getServer(), s);
            a.check(done.returned() == 0 && done.strays() == 2, "counts: " + done);
            for (Guard g : List.of(v1, v2)) {
                a.check(stray(M3aArena.duty(g)), "a village guard becomes a stray: " + M3aArena.duty(g));
                a.check(a.data().rosterEntry(g.getUUID()).isEmpty(), "a stray is on no roster");
                a.check(!g.isFollowing(), "not following");
            }
            a.check(a.data().dissolveOutcome(v1.getUUID()).isEmpty(), "loaded guards need no saved outcome");
            // Stays a stray on the next ticks (repair and adoption leave it alone).
            a.later(25, () -> {
                a.check(stray(M3aArena.duty(v1)) && stray(M3aArena.duty(v2)), "still strays: " + M3aArena.duty(v1) + M3aArena.duty(v2));
                a.finish();
            });
        });
    }

    /** Owner A (cap 2, 1 personal already): the oldest of three members returns, the other two stray; B's one returns. */
    private static void ownedBySlots(M3aArena a) {
        withPersonalCap(a, 2);
        Settlement s = settlement(a, SettlementKind.BOARD);
        UUID ownerA = UUID.randomUUID();
        UUID ownerB = UUID.randomUUID();
        Guard already = a.guard(a.ground(-4, 0), personal(ownerA, GlobalPos.of(a.level.dimension(), a.ground(-4, 0))), true);
        Guard g30 = a.guard(a.ground(2, 2), member(s, Optional.of(ownerA), 30), true);
        Guard g10 = a.guard(a.ground(3, 2), member(s, Optional.of(ownerA), 10), true);
        Guard g20 = a.guard(a.ground(4, 2), member(s, Optional.of(ownerA), 20), true);
        Guard gB = a.guard(a.ground(5, 2), member(s, Optional.of(ownerB), 40), true);
        Guard village = a.guard(a.ground(6, 2), member(s, Optional.empty(), 5), true);
        a.later(2, () -> {
            a.check(a.data().personalGuards(ownerA).size() == 1 && a.data().members(s.id()).size() == 5,
                    "before: A has 1 personal guard, S has 5 members");
            SettlementService.Dissolved done = SettlementService.dissolve(a.level.getServer(), s);
            a.check(done.returned() == 2 && done.strays() == 3, "counts: " + done);
            a.check(returned(M3aArena.duty(g10), ownerA, centre(s)), "the guard from 10 goes back to A, HOME at the old centre: " + M3aArena.duty(g10));
            a.check(stray(M3aArena.duty(g20)) && stray(M3aArena.duty(g30)), "20 and 30 become strays: " + M3aArena.duty(g20) + M3aArena.duty(g30));
            a.check(returned(M3aArena.duty(gB), ownerB, centre(s)), "B's member goes back to B: " + M3aArena.duty(gB));
            a.check(stray(M3aArena.duty(village)), "the village guard becomes a stray");
            a.check(M3aArena.duty(already).role() == GuardRole.STAY, "A's personal guard is untouched");
            List<UUID> personalA = a.data().personalGuards(ownerA).stream().map(RosterEntry::guard).toList();
            a.check(personalA.size() == 2 && personalA.contains(g10.getUUID()) && personalA.contains(already.getUUID()), "A's roster: " + personalA);
            a.check(a.data().personalGuards(ownerB).size() == 1, "B's roster");
            for (Guard g : List.of(g20, g30, village)) a.check(a.data().rosterEntry(g.getUUID()).isEmpty(), "strays leave the roster");
            a.finish();
        });
    }

    /** Members known only from the roster: the roster is right at once; when they load, repair applies the saved outcome. */
    private static void unloadedOutcomes(M3aArena a) {
        withPersonalCap(a, 1);
        Settlement s = settlement(a, SettlementKind.BOARD);
        UUID owner = UUID.randomUUID();
        UUID older = UUID.randomUUID();
        UUID newer = UUID.randomUUID();
        UUID village = UUID.randomUUID();
        rosterOnly(a, older, Optional.of(owner), s, 10);
        rosterOnly(a, newer, Optional.of(owner), s, 20);
        rosterOnly(a, village, Optional.empty(), s, 5);

        SettlementService.Dissolved done = SettlementService.dissolve(a.level.getServer(), s);
        a.check(done.returned() == 1 && done.strays() == 2, "unloaded members are counted: " + done);
        RosterEntry back = a.data().rosterEntry(older).orElse(null);
        a.check(back != null && back.owner().equals(Optional.of(owner)) && back.settlement().isEmpty() && back.role() == GuardRole.HOME,
                "the returned one is a personal entry at once: " + back);
        a.check(a.data().personalGuards(owner).size() == 1, "and counts against the owner's cap");
        a.check(a.data().rosterEntry(newer).isEmpty() && a.data().rosterEntry(village).isEmpty(), "strays have no entry");
        a.check(a.data().dissolveOutcome(older).map(o -> o.outcome() == DissolveRule.Outcome.PERSONAL && o.centre().equals(centre(s))).orElse(false)
                && a.data().dissolveOutcome(newer).map(o -> o.outcome() == DissolveRule.Outcome.STRAY).orElse(false)
                && a.data().dissolveOutcome(village).map(o -> o.outcome() == DissolveRule.Outcome.STRAY).orElse(false),
                "outcomes are saved for all three");

        // They load later with the duty they were saved with (still members of the gone settlement).
        Guard gOlder = guardWithId(a, older, a.ground(2, 2), member(s, Optional.of(owner), 10));
        Guard gNewer = guardWithId(a, newer, a.ground(3, 2), member(s, Optional.of(owner), 20));
        Guard gVillage = guardWithId(a, village, a.ground(4, 2), member(s, Optional.empty(), 5));
        poll(a, 200, () -> !M3aArena.duty(gOlder).membership().isMember() && !M3aArena.duty(gNewer).membership().isMember()
                        && !M3aArena.duty(gVillage).membership().isMember(),
                () -> "not repaired: " + M3aArena.duty(gOlder) + M3aArena.duty(gNewer) + M3aArena.duty(gVillage) + " ticks " + gOlder.tickCount,
                () -> {
                    a.check(returned(M3aArena.duty(gOlder), owner, centre(s)), "the saved PERSONAL outcome: " + M3aArena.duty(gOlder));
                    a.check(stray(M3aArena.duty(gNewer)), "the saved STRAY outcome clears the owner: " + M3aArena.duty(gNewer));
                    a.check(stray(M3aArena.duty(gVillage)), "the village guard is a stray: " + M3aArena.duty(gVillage));
                    for (UUID id : List.of(older, newer, village)) a.check(a.data().dissolveOutcome(id).isEmpty(), "the record is removed once applied");
                    a.check(a.data().personalGuards(owner).stream().map(RosterEntry::guard).toList().equals(List.of(older)), "the roster still has one personal entry");
                    a.check(a.data().rosterEntry(newer).isEmpty() && a.data().rosterEntry(village).isEmpty(), "and none for the strays");
                    a.finish();
                });
    }

    /** No saved outcome (its settlement just vanished): owner with a free slot → personal, else stray; unowned → stray. */
    private static void fallbackWithoutRecord(M3aArena a) {
        withPersonalCap(a, 1);
        Settlement s = settlement(a, SettlementKind.BOARD);
        a.data().removeSettlement(s.id());
        UUID free = UUID.randomUUID();
        UUID full = UUID.randomUUID();
        Guard fullOnes = a.guard(a.ground(-4, 0), personal(full, GlobalPos.of(a.level.dimension(), a.ground(-4, 0))), true);
        Guard withSlot = a.guard(a.ground(2, 2), member(s, Optional.of(free), 10), true);
        Guard noSlot = a.guard(a.ground(3, 2), member(s, Optional.of(full), 10), true);
        Guard village = a.guard(a.ground(4, 2), member(s, Optional.empty(), 10), true);
        poll(a, 200, () -> !M3aArena.duty(withSlot).membership().isMember() && !M3aArena.duty(noSlot).membership().isMember()
                        && !M3aArena.duty(village).membership().isMember(),
                () -> "not repaired: " + M3aArena.duty(withSlot) + M3aArena.duty(noSlot) + M3aArena.duty(village),
                () -> {
                    GuardDuty d = M3aArena.duty(withSlot);
                    a.check(d.owner().equals(Optional.of(free)) && !d.membership().isMember(), "an owner with a free slot keeps it: " + d);
                    a.check(a.data().personalGuards(free).size() == 1, "as a personal guard on the roster");
                    a.check(stray(M3aArena.duty(noSlot)), "an owner at the cap loses it: " + M3aArena.duty(noSlot));
                    a.check(stray(M3aArena.duty(village)), "an unowned one is a stray: " + M3aArena.duty(village));
                    a.check(a.data().personalGuards(full).stream().map(RosterEntry::guard).toList().equals(List.of(fullOnes.getUUID())), "the full owner keeps only its own");
                    a.check(a.data().rosterEntry(noSlot.getUUID()).isEmpty() && a.data().rosterEntry(village.getUUID()).isEmpty(), "strays leave the roster");
                    a.finish();
                });
    }

    /** The board action's result names the outcome counts (loaded and unloaded members). */
    private static void countsMessage(M3aArena a) {
        BlockPos board = a.ground(4, 0);
        a.level.setBlock(board.below(), Blocks.STONE.defaultBlockState(), 3);
        a.level.setBlock(board, ModBlocks.GARRISON_BOARD.get().defaultBlockState(), 3);
        a.onRelease(() -> a.level.setBlock(board, Blocks.AIR.defaultBlockState(), 3));
        Settlement s = settlement(a, SettlementKind.BOARD);
        a.data().setCustomName(s.id(), "Brückenau");
        ServerPlayer player = a.player(board, true);
        List<CustomPacketPayload> inbox = new ArrayList<>();
        a.data().setAccess(s.id(), io.github.linusx1402.garrison.model.SettlementAccess.NONE.withOwner(Optional.of(player.getUUID())));
        GarrisonNetwork.intercept(player.getUUID(), inbox::add);
        a.guard(a.ground(2, 2), member(s, Optional.of(player.getUUID()), 10), true);
        a.guard(a.ground(3, 2), member(s, Optional.empty(), 10), true);
        rosterOnly(a, UUID.randomUUID(), Optional.empty(), s, 10);
        a.later(2, () -> {
            ServerHandlers.onBoardAction(player, new BoardActionPayload(board, new BoardAction.DissolveSettlement(s.id())));
            ActionResultPayload result = null;
            for (CustomPacketPayload p : inbox) if (p instanceof ActionResultPayload r) result = r;
            a.check(result != null && result.success(), "accepted: " + result);
            a.check(result.message().getContents() instanceof TranslatableContents t
                    && t.getKey().equals("message.guardvillagersgarrison.settlement.dissolve_done"), "the dissolve line: " + result.message());
            Object[] args = ((TranslatableContents) result.message().getContents()).getArgs();
            List<String> shown = Arrays.stream(args).map(String::valueOf).toList();
            a.check(shown.equals(List.of("Brückenau", "0", "1", "2")), "name, territories, returned, strays: " + shown);
            a.check(a.data().settlement(s.id()).isEmpty(), "dissolved");
            a.finish();
        });
    }
}
