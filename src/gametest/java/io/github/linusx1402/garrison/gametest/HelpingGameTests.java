package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.ai.HelpCall;
import io.github.linusx1402.garrison.ai.Helping;
import io.github.linusx1402.garrison.ai.LeashGoal;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.settlement.Memberships;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.Villager;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Help calls (feature/guard-helping, m2-s2): who is called, the per-fight cap and cooldown, and the mayTarget bypass. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class HelpingGameTests {
    private static final int Z = -170_000;

    private HelpingGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "help_calls_same_settlement_only", 200, 0, Z, a -> wide(a, HelpingGameTests::sameSettlement));
        M3aArena.register(event, "help_cap_per_fight", 200, 2_000, Z, a -> wide(a, HelpingGameTests::capPerFight));
        M3aArena.register(event, "help_cooldown", 200, 4_000, Z, a -> wide(a, HelpingGameTests::cooldown));
        M3aArena.register(event, "help_may_target_called_threat", 200, 6_000, Z, a -> wide(a, HelpingGameTests::mayTarget));
        M3aArena.register(event, "help_busy_guards_never_answer", 200, 8_000, Z, a -> wide(a, HelpingGameTests::busyGuards));
        M3aArena.register(event, "help_call_expires", 900, 10_000, Z, a -> wide(a, HelpingGameTests::expires));
        M3aArena.register(event, "help_villager_hurt_calls_guards", 200, 12_000, Z, a -> wide(a, HelpingGameTests::villagerHurt));
        M3aArena.register(event, "help_unsettled_guard_does_not_block", 200, 14_000, Z, a -> wide(a, HelpingGameTests::unsettledFirst));
        M3aArena.register(event, "help_other_settlement_does_not_block", 200, 16_000, Z, a -> wide(a, HelpingGameTests::otherSettlementFirst));
    }

    /** Forces chunks 30 and 80 blocks out as well, so guards and threats can stand there. */
    static void wide(M3aArena a, java.util.function.Consumer<M3aArena> body) {
        a.force(a.corner.offset(30, 0, 0));
        a.forceThen(a.corner.offset(80, 0, 0), () -> body.accept(a));
    }

    static Settlement settlement(M3aArena a) {
        Settlement s = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.ground(0, 0), 1);
        a.onRelease(() -> a.data().removeSettlement(s.id()));
        return s;
    }

    static GuardDuty duty(M3aArena a, Settlement s, GuardRole role) {
        GuardDuty duty = GuardDuty.UNASSIGNED.withRole(role)
                .withHome(Optional.of(GlobalPos.of(a.level.dimension(), s.center())));
        return Memberships.joined(duty, s.id(), 0L);
    }

    static Guard guard(M3aArena a, Settlement s, int x, GuardRole role) {
        return a.guard(a.ground(x, 0), duty(a, s, role), true);
    }

    static Zombie zombie(M3aArena a, int x, int z) {
        Zombie zombie = EntityTypes.ZOMBIE.create(a.level, EntitySpawnReason.COMMAND);
        BlockPos p = a.ground(x, z);
        zombie.setPos(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
        zombie.setNoAi(true);
        zombie.setPersistenceRequired();
        a.level.addFreshEntity(zombie);
        a.track(zombie);
        return zombie;
    }

    static boolean called(Guard g) {
        return DutyState.of(g).help(g) != null;
    }

    private static int calls(List<Guard> guards) {
        return (int) guards.stream().filter(HelpingGameTests::called).count();
    }

    private static void sameSettlement(M3aArena a) {
        Settlement mine = settlement(a);
        Guard victim = guard(a, mine, 0, GuardRole.HOME);
        Guard far = guard(a, mine, 30, GuardRole.HOME);
        Settlement other = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.ground(200, 0), 1);
        a.onRelease(() -> a.data().removeSettlement(other.id()));
        Guard stranger = a.guard(a.ground(10, 0), duty(a, other, GuardRole.HOME), true);
        Zombie zombie = zombie(a, 2, 2);
        Helping.onThreat(a.level, victim, zombie);
        a.check(called(far), "the guard 30 blocks away (same settlement) was called");
        a.check(!called(stranger), "a guard of another settlement was not called");
        a.check(!called(victim), "the victim is never a candidate");
        a.finish();
    }

    private static void capPerFight(M3aArena a) {
        Settlement s = settlement(a);
        Guard victim = guard(a, s, 0, GuardRole.HOME);
        List<Guard> guards = new ArrayList<>();
        for (int i = 0; i < 10; i++) guards.add(guard(a, s, 3 + i, GuardRole.HOME));
        List<Zombie> zombies = new ArrayList<>();
        for (int i = 0; i < 8; i++) zombies.add(zombie(a, 2 + i % 4, 2 + i / 4));
        Helping.onThreat(a.level, victim, zombies.get(0));
        a.check(calls(guards) == GarrisonConfig.HELP_MAX_HELPERS.get(), "8 enemies, 10 guards: exactly the cap, was " + calls(guards));
        // Every other zombie of the same fight: no further calls (per-fight cooldown and per-fight count).
        for (Zombie z : zombies) Helping.onThreat(a.level, victim, z);
        a.check(calls(guards) <= GarrisonConfig.HELP_MAX_HELPERS.get(), "all zombies of one fight: still at most the cap, was " + calls(guards));
        a.finish();
    }

    private static void cooldown(M3aArena a) {
        Settlement s = settlement(a);
        Guard victim = guard(a, s, 0, GuardRole.HOME);
        Guard g1 = guard(a, s, 4, GuardRole.HOME);
        Guard g2 = guard(a, s, 5, GuardRole.HOME);
        Guard g3 = guard(a, s, 6, GuardRole.HOME);
        Zombie zombie = zombie(a, 2, 2);
        Helping.onThreat(a.level, victim, zombie);
        a.check(called(g1) && called(g2) && !called(g3), "one enemy: two helpers");
        DutyState.of(g1).endHelp();
        DutyState.of(g2).endHelp();
        Helping.onThreat(a.level, victim, zombie);
        a.check(calls(List.of(g1, g2, g3)) == 0, "a second trigger inside the cooldown makes no call");
        a.finish();
    }

    private static void mayTarget(M3aArena a) {
        Settlement s = settlement(a);
        Guard g = guard(a, s, 2, GuardRole.HOME);
        Zombie called = zombie(a, 80, 0);
        Zombie other = zombie(a, 81, 0);
        DutyState state = DutyState.of(g);
        var zone = state.activeZone(g);
        a.check(zone != null, "the home guard has a zone");
        a.check(!state.mayTarget(g, zone, called), "without a call a far threat is not allowed");
        state.answer(new HelpCall(called.getUUID(), called.blockPosition(), a.level.getGameTime() + 600));
        a.check(state.mayTarget(g, zone, called), "the called threat is allowed beyond the chase limit");
        a.check(!state.mayTarget(g, zone, other), "any other mob at the same place is not");
        g.setTarget(called);
        a.check(!new LeashGoal(g).canUse(), "LeashGoal does not drop the called threat");
        a.finish();
    }

    private static void busyGuards(M3aArena a) {
        Settlement s = settlement(a);
        Guard victim = guard(a, s, 0, GuardRole.HOME);
        Guard post = guard(a, s, 4, GuardRole.POST);
        Guard patrol = guard(a, s, 5, GuardRole.PATROL);
        Guard stay = guard(a, s, 6, GuardRole.STAY);
        Guard following = guard(a, s, 7, GuardRole.HOME);
        following.setFollowing(true);
        Guard fighting = guard(a, s, 8, GuardRole.HOME);
        fighting.setTarget(zombie(a, 20, 20));
        Zombie zombie = zombie(a, 2, 2);
        Helping.onThreat(a.level, victim, zombie);
        a.check(calls(List.of(post, patrol, stay, following, fighting)) == 0, "no post, patrol, stay, following or fighting guard answers");
        a.finish();
    }

    private static void expires(M3aArena a) {
        Settlement s = settlement(a);
        Guard g = guard(a, s, 2, GuardRole.HOME);
        Zombie zombie = zombie(a, 80, 0);
        DutyState state = DutyState.of(g);
        var zone = state.activeZone(g);
        a.check(zone != null, "the home guard has a zone");
        state.answer(new HelpCall(zombie.getUUID(), zombie.blockPosition(), a.level.getGameTime() + GarrisonConfig.HELP_DURATION_TICKS.get()));
        a.check(state.mayTarget(g, zone, zombie), "allowed while the call lives");
        a.later(GarrisonConfig.HELP_DURATION_TICKS.get() + 5, () -> {
            a.check(state.help(g) == null, "the call has expired");
            a.check(!state.mayTarget(g, zone, zombie), "the old rule is back");
            a.finish();
        });
    }

    private static void villagerHurt(M3aArena a) {
        Settlement s = settlement(a);
        // The base mod sends guards at whoever hurts a villager, up to their chase limit. This guard's home is too far for
        // that, so only the call for help can reach it.
        GuardDuty farHome = duty(a, s, GuardRole.HOME).withHome(Optional.of(GlobalPos.of(a.level.dimension(), a.ground(70, 0))));
        Guard g = a.guard(a.ground(40, 0), farHome, true);
        Villager villager = EntityTypes.VILLAGER.create(a.level, EntitySpawnReason.COMMAND);
        BlockPos p = a.ground(1, 1);
        villager.setPos(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
        villager.setNoAi(true);
        a.level.addFreshEntity(villager);
        a.track(villager);
        Zombie zombie = zombie(a, 2, 2);
        villager.hurtServer(a.level, a.level.damageSources().mobAttack((LivingEntity) zombie), 1.0F);
        a.check(called(g), "a villager hurt by a zombie calls a guard of its settlement");
        a.check(g.getTarget() == null, "the base mod does not send this guard");
        a.finish();
    }

    /** A guard without a settlement that fights a zombie first must not use up the cooldown of the village guards. */
    private static void unsettledFirst(M3aArena a) {
        Settlement s = settlement(a);
        Guard victim = guard(a, s, 0, GuardRole.HOME);
        Guard helper = guard(a, s, 4, GuardRole.HOME);
        Guard loner = a.guard(a.ground(1, 0), GuardDuty.UNASSIGNED, true);
        Zombie zombie = zombie(a, 2, 2);
        Helping.onThreat(a.level, loner, zombie);
        a.check(!called(helper), "a guard without a settlement calls nobody");
        Helping.onThreat(a.level, victim, zombie);
        a.check(called(helper), "the village guard's call still goes out for the same zombie");
        a.finish();
    }

    /** The same with a guard of another settlement: cooldowns are per settlement. */
    private static void otherSettlementFirst(M3aArena a) {
        Settlement mine = settlement(a);
        Settlement other = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.ground(200, 0), 1);
        a.onRelease(() -> a.data().removeSettlement(other.id()));
        Guard victim = guard(a, mine, 0, GuardRole.HOME);
        Guard helper = guard(a, mine, 4, GuardRole.HOME);
        Guard stranger = a.guard(a.ground(1, 0), duty(a, other, GuardRole.HOME), true);
        Zombie zombie = zombie(a, 2, 2);
        Helping.onThreat(a.level, stranger, zombie);
        a.check(!called(helper), "a guard of another settlement does not call our guards");
        Helping.onThreat(a.level, victim, zombie);
        a.check(called(helper), "our guard's call still goes out for the same zombie");
        a.finish();
    }
}
