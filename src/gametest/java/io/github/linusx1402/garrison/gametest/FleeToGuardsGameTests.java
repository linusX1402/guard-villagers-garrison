package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.RetreatState;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.rules.RetreatRules;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Hurt guards flee to healthy guards, fighting ones too, and never through enemies (feature/guard-ai-s6c-flee-help). */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class FleeToGuardsGameTests {
    private static final int Z = -950_000;

    private FleeToGuardsGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        reg(event, "flee_runs_to_healthy_guard_before_cleric", 100, FleeToGuardsGameTests::beforeCleric);
        reg(event, "flee_ends_up_behind_a_fighting_guard", 140, FleeToGuardsGameTests::behindFighter);
        reg(event, "flee_free_helper_preferred_never_through_enemy", 140, FleeToGuardsGameTests::freeHelper);
        reg(event, "flee_never_within_3_blocks_of_enemy_it_did_not_start_next_to", 120, FleeToGuardsGameTests::keepsAway);
        reg(event, "flee_works_without_settlement_same_leader", 100, FleeToGuardsGameTests::sameLeader);
        reg(event, "flee_hurt_guard_is_no_helper", 100, FleeToGuardsGameTests::hurtIsNoHelper);
        reg(event, "flee_idle_helper_attacks_the_chaser", 160, FleeToGuardsGameTests::helperAttacks);
        reg(event, "flee_once_safe_goes_on_to_cleric", 420, FleeToGuardsGameTests::goesOnToCleric);
        reg(event, "flee_follower_with_reachable_player_hides_behind_player", 120, FleeToGuardsGameTests::followerKeepsPlayer);
    }

    private static int slot;

    private static void reg(RegisterGameTestsEvent event, String name, int ticks, Consumer<M3aArena> body) {
        M3aArena.register(event, name, ticks, -2_000 * slot++, Z, body);
    }

    private static Guard hurt(M3aArena a, Settlement s, int x) {
        Guard guard = a.guard(a.ground(x, 0), HelpingGameTests.duty(a, s, GuardRole.HOME), false);
        guard.setHealth(guard.getMaxHealth() * 0.2F);
        return guard;
    }

    /** A healthy guard with AI (a guard without AI is no helper). */
    private static Guard helper(M3aArena a, Settlement s, int x, int z) {
        return a.guard(a.ground(x, z), HelpingGameTests.duty(a, s, GuardRole.HOME), false);
    }

    /** A zombie that stands still, is hard to kill and targets {@code at}; it also hurt the guard, which starts the retreat. */
    private static Zombie foe(M3aArena a, int x, int z, Guard at) {
        Zombie zombie = HelpingGameTests.zombie(a, x, z);
        zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        zombie.setHealth(1000);
        zombie.setTarget(at);
        at.setLastHurtByMob(zombie);
        return zombie;
    }

    private static void cleric(M3aArena a, int x) {
        Villager v = EntityTypes.VILLAGER.create(a.level, EntitySpawnReason.COMMAND);
        BlockPos p = a.ground(x, 0);
        v.setPos(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
        v.setVillagerData(v.getVillagerData().withProfession(a.level.registryAccess(), VillagerProfession.CLERIC));
        v.setNoAi(true);
        v.setPersistenceRequired();
        a.level.addFreshEntity(v);
        a.track(v);
    }

    /** The smallest distance between {@code guard} and {@code enemy} over the ticks from..to, in {@code min[0]}. */
    private static void sample(M3aArena a, Guard guard, Zombie enemy, double[] min, int from, int to) {
        for (int t = from; t <= to; t += 4) a.later(t, () -> min[0] = Math.min(min[0], guard.distanceTo(enemy)));
    }

    private static void beforeCleric(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = hurt(a, s, 0);
        helper(a, s, -10, 0);
        cleric(a, -22);
        foe(a, 6, 0, guard);
        a.later(60, () -> {
            a.check(RetreatState.isRetreating(guard), "retreating");
            a.check(RetreatState.of(guard).refugeGroup() == RetreatRules.GUARD, "it runs to the guard, group " + RetreatState.of(guard).refugeGroup());
            a.finish();
        });
    }

    private static void behindFighter(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = hurt(a, s, 0);
        Guard helper = helper(a, s, 12, 0);
        Zombie zombie = foe(a, -8, 0, guard);
        helper.setTarget(zombie);
        a.later(120, () -> {
            a.check(RetreatState.isRetreating(guard) || guard.getHealth() > 0, "alive");
            a.check(guard.distanceTo(zombie) > helper.distanceTo(zombie), "it stands behind the fighting guard: "
                    + guard.distanceTo(zombie) + " vs " + helper.distanceTo(zombie));
            a.finish();
        });
    }

    private static void freeHelper(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = hurt(a, s, 0);
        helper(a, s, 16, 0); // behind the enemy
        helper(a, s, -14, 0); // free
        Zombie zombie = foe(a, 7, 0, guard);
        double[] min = {Double.MAX_VALUE};
        sample(a, guard, zombie, min, 8, 120);
        a.later(120, () -> {
            a.check(RetreatState.of(guard).refugeGroup() == RetreatRules.GUARD, "it has a helper as refuge");
            double x = guard.getX() - a.ground(0, 0).getX();
            a.check(x < 3, "it is on the free side, x " + x);
            a.check(min[0] >= 3, "never within 3 blocks of the enemy, closest " + min[0]);
            a.finish();
        });
    }

    private static void keepsAway(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = hurt(a, s, 0);
        helper(a, s, 16, 0); // only a helper behind the enemy
        Zombie zombie = foe(a, 7, 0, guard);
        double[] min = {Double.MAX_VALUE};
        sample(a, guard, zombie, min, 4, 100);
        a.later(100, () -> {
            a.check(min[0] >= 3, "never within 3 blocks of the enemy, closest " + min[0]);
            a.finish();
        });
    }

    private static void sameLeader(M3aArena a) {
        UUID leader = UUID.randomUUID();
        var duty = io.github.linusx1402.garrison.model.GuardDuty.UNASSIGNED.withRole(GuardRole.HOME).withLeader(Optional.of(leader));
        Guard guard = a.guard(a.ground(0, 0), duty, false);
        guard.setHealth(guard.getMaxHealth() * 0.2F);
        a.guard(a.ground(-10, 0), duty, false);
        foe(a, 6, 0, guard);
        a.later(60, () -> {
            a.check(RetreatState.isRetreating(guard), "retreating");
            a.check(RetreatState.of(guard).refugeGroup() == RetreatRules.GUARD, "it runs to the guard of its leader without a settlement");
            a.finish();
        });
    }

    private static void hurtIsNoHelper(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = hurt(a, s, 0);
        hurt(a, s, -10);
        foe(a, 6, 0, guard);
        a.later(60, () -> {
            a.check(RetreatState.of(guard).refugeGroup() != RetreatRules.GUARD, "a hurt guard is no refuge");
            a.finish();
        });
    }

    private static void helperAttacks(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = hurt(a, s, 0);
        Guard helper = helper(a, s, -12, 0);
        Zombie zombie = EntityTypes.ZOMBIE.create(a.level, EntitySpawnReason.COMMAND);
        BlockPos p = a.ground(9, 0);
        zombie.setPos(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
        zombie.setPersistenceRequired();
        zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        zombie.setHealth(1000);
        a.level.addFreshEntity(zombie);
        a.track(zombie);
        zombie.setTarget(guard);
        guard.setLastHurtByMob(zombie);
        boolean[] attacked = {false};
        for (int t = 10; t <= 150; t += 5) a.later(t, () -> attacked[0] |= helper.getTarget() == zombie || zombie.getHealth() < 1000);
        a.later(150, () -> {
            a.check(attacked[0], "the idle guard it fled to attacks the chaser");
            a.finish();
        });
    }

    private static void goesOnToCleric(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = hurt(a, s, 0);
        helper(a, s, -10, 0);
        cleric(a, -24);
        Zombie zombie = foe(a, 6, 0, guard);
        a.later(60, () -> {
            a.check(RetreatState.of(guard).refugeGroup() == RetreatRules.GUARD, "first the guard, group " + RetreatState.of(guard).refugeGroup());
            zombie.discard();
            guard.setLastHurtByMob(null);
        });
        a.later(400, () -> {
            a.check(RetreatState.isRetreating(guard), "still healing");
            a.check(RetreatState.of(guard).refugeGroup() == RetreatRules.CLERIC, "once safe it goes on to the cleric, group " + RetreatState.of(guard).refugeGroup() + ", phase " + RetreatState.phase(guard) + ", x " + guard.getX() + ", health " + guard.getHealth());
            a.finish();
        });
    }

    private static void followerKeepsPlayer(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        ServerPlayer player = a.player(a.ground(0, 0), false);
        Guard guard = a.guard(a.ground(3, 0), HelpingGameTests.duty(a, s, GuardRole.HOME)
                .withCommander(Optional.of(player.getUUID())).withLeader(Optional.of(player.getUUID())), false);
        guard.setFollowing(true);
        guard.setHealth(guard.getMaxHealth() * 0.2F);
        helper(a, s, -14, 0);
        Zombie zombie = foe(a, 11, 0, guard);
        a.later(100, () -> {
            a.check(RetreatState.isRetreating(guard), "the follower retreats");
            a.check(RetreatState.of(guard).escortSpot() != null, "it holds a spot behind the player");
            a.check(RetreatState.of(guard).refugeGroup() == -1, "no helper refuge while the player is reachable");
            a.check(guard.distanceTo(player) <= 8, "it stays with the player");
            a.check(guard.distanceTo(zombie) > 8, "away from the enemy");
            a.finish();
        });
    }
}
