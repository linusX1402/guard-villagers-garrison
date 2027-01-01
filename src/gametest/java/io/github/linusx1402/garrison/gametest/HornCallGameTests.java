package io.github.linusx1402.garrison.gametest;

import static io.github.linusx1402.garrison.gametest.HelpingGameTests.called;
import static io.github.linusx1402.garrison.gametest.HelpingGameTests.duty;
import static io.github.linusx1402.garrison.gametest.HelpingGameTests.settlement;
import static io.github.linusx1402.garrison.gametest.HelpingGameTests.wide;
import static io.github.linusx1402.garrison.gametest.HelpingGameTests.zombie;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.ai.GuardHorns;
import io.github.linusx1402.garrison.ai.HelpCall;
import io.github.linusx1402.garrison.ai.RetreatState;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.settlement.Memberships;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import io.github.linusx1402.garrison.ai.HornRules;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Settlement;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.illager.Evoker;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** The goat horn call: a guard with a horn blows before a serious fight and calls the free guards from far away. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class HornCallGameTests {
    private static final int Z = -220_000;

    private HornCallGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "horn_calls_far_guards", 600, 0, Z, a -> wide(a, HornCallGameTests::callsFar));
        M3aArena.register(event, "horn_not_for_one_zombie", 200, 2_000, Z, a -> wide(a, HornCallGameTests::oneZombie));
        M3aArena.register(event, "horn_strong_enemy_alone", 200, 4_000, Z, a -> wide(a, HornCallGameTests::strongAlone));
        M3aArena.register(event, "horn_cooldown_per_settlement", 300, 6_000, Z, a -> wide(a, HornCallGameTests::cooldown));
        M3aArena.register(event, "horn_post_guard_does_not_blow_for_a_target_it_may_not_fight", 100, 8_000, Z, a -> wide(a, HornCallGameTests::postRefuses));
        M3aArena.register(event, "horn_helpers_go_on_to_the_next_enemy_and_walk_back", 900, 10_000, Z, a -> wide(a, HornCallGameTests::goOnAndReturn));
        M3aArena.register(event, "horn_post_helper_far_from_post_retreats", 100, 12_000, Z, a -> wide(a, HornCallGameTests::postHelperRetreats));
        M3aArena.register(event, "horn_blows_in_a_running_fight", 200, 14_000, Z, a -> wide(a, x -> blowsInARunningFight(x, 0)));
        M3aArena.register(event, "horn_blows_in_a_running_fight_odd_id", 200, 15_000, Z, a -> wide(a, x -> blowsInARunningFight(x, 1)));
        M3aArena.register(event, "horn_falls_back_then_blows", 400, 16_000, Z, a -> wide(a, HornCallGameTests::fallsBackThenBlows));
        M3aArena.register(event, "horn_gives_its_effect_to_blower_near_and_called_guards", 100, 20_000, Z, a -> wide(a, HornCallGameTests::effects));
        M3aArena.register(event, "horn_post_does_not_blow_with_an_enemy_close", 200, 18_000, Z, a -> wide(a, HornCallGameTests::postDoesNotBlowWithAnEnemyClose));
    }

    private static Guard blower(M3aArena a, Settlement s, int x) {
        // Its home is where it stands, so the fight is inside its own leash.
        GuardDuty home = duty(a, s, GuardRole.HOME).withHome(java.util.Optional.of(net.minecraft.core.GlobalPos.of(a.level.dimension(), a.ground(x, 0))));
        Guard g = a.guard(a.ground(x, 0), home, false);
        a.check(GuardHorns.rollSpawn(g, a.level.registryAccess(), RandomSource.create(x), 1.0), "the horn was given");
        return g;
    }

    private static Guard idle(M3aArena a, int x, GuardDuty duty) {
        return a.guard(a.ground(x, 0), duty, false);
    }

    private static void callsFar(M3aArena a) {
        Settlement s = settlement(a);
        Guard blower = blower(a, s, 70);
        Zombie target = zombie(a, 80, 0);
        Zombie second = zombie(a, 80, 2);
        Zombie third = zombie(a, 82, 1);
        Guard post = idle(a, 0, duty(a, s, GuardRole.POST));
        Guard stay = idle(a, 2, duty(a, s, GuardRole.STAY));
        Guard stray = idle(a, 4, GuardDuty.UNASSIGNED);
        Guard follower = idle(a, 6, duty(a, s, GuardRole.HOME));
        follower.setFollowing(true);
        blower.setTarget(target);
        a.check(DutyState.of(blower).hornTarget() != null, "the blower holds its target and blows first");
        a.check(blower.getTarget() == null, "no target yet during the blow");
        a.later(10, () -> {
            a.check(called(post), "the post guard 70 blocks away came");
            a.check(called(stay), "the hold guard came");
            a.check(called(stray), "the stray came");
            a.check(!called(follower), "a following guard did not come");
            GuardDuty postDuty = post.getData(io.github.linusx1402.garrison.registry.ModAttachments.GUARD_DUTY);
            GuardDuty stayDuty = stay.getData(io.github.linusx1402.garrison.registry.ModAttachments.GUARD_DUTY);
            a.later(HornRules.BLOW_TICKS + 10, () -> {
                a.check(blower.getTarget() == target, "the blower charges after the horn");
                a.check(DutyState.of(blower).hornTarget() == null, "the blow is over");
                second.kill(a.level);
                third.kill(a.level);
                target.kill(a.level);
                a.later(20, () -> {
                    a.check(!called(post) && !called(stay) && !called(stray), "the calls end with the fight");
                    a.check(post.getData(io.github.linusx1402.garrison.registry.ModAttachments.GUARD_DUTY).equals(postDuty), "the post duty is unchanged");
                    a.check(stay.getData(io.github.linusx1402.garrison.registry.ModAttachments.GUARD_DUTY).equals(stayDuty), "the hold duty is unchanged");
                    a.finish();
                });
            });
        });
    }

    private static void effects(M3aArena a) {
        Settlement s = settlement(a);
        Guard blower = blower(a, s, 70);
        Guard follower = idle(a, 72, duty(a, s, GuardRole.HOME));
        follower.setFollowing(true);
        Guard foreign = idle(a, 74, Memberships.joined(GuardDuty.UNASSIGNED.withRole(GuardRole.HOME), UUID.randomUUID(), 0L));
        Guard far = idle(a, 0, duty(a, s, GuardRole.POST));
        Zombie target = zombie(a, 80, 0);
        zombie(a, 80, 2);
        zombie(a, 82, 1);
        var horn = GuardHorns.find(blower).get(net.minecraft.core.component.DataComponents.INSTRUMENT).instrument().unwrapKey().orElseThrow();
        var expected = io.github.linusx1402.garrison.ai.HornEffects.of(horn);
        blower.setTarget(target);
        a.later(10, () -> {
            for (Guard g : List.of(blower, follower, far)) {
                for (var buff : expected) {
                    var effect = net.minecraft.core.registries.BuiltInRegistries.MOB_EFFECT.get(net.minecraft.resources.Identifier.withDefaultNamespace(buff.id())).orElseThrow();
                    a.check(g.hasEffect(effect), "a guard got " + buff.id());
                }
            }
            a.check(foreign.getActiveEffects().isEmpty(), "a guard of another settlement got nothing");
            a.finish();
        });
    }

    private static void oneZombie(M3aArena a) {
        Settlement s = settlement(a);
        Guard blower = blower(a, s, 10);
        Zombie target = zombie(a, 30, 0);
        Guard post = idle(a, 0, duty(a, s, GuardRole.POST));
        blower.setTarget(target);
        a.check(DutyState.of(blower).hornTarget() == null, "one zombie does not make a horn");
        a.check(blower.getTarget() == target, "the blower fights right away");
        a.later(10, () -> {
            a.check(!called(post) || DutyState.of(post).help(post).range() == 0, "no horn call");
            a.finish();
        });
    }

    private static void strongAlone(M3aArena a) {
        Settlement s = settlement(a);
        Guard blower = blower(a, s, 10);
        Evoker evoker = EntityTypes.EVOKER.create(a.level, EntitySpawnReason.COMMAND);
        evoker.setPos(a.ground(30, 0).getX() + 0.5, a.ground(30, 0).getY(), a.ground(30, 0).getZ() + 0.5);
        evoker.setNoAi(true);
        evoker.setPersistenceRequired();
        a.level.addFreshEntity(evoker);
        a.track(evoker);
        blower.setTarget(evoker);
        a.check(DutyState.of(blower).hornTarget() != null, "an evoker alone makes a horn");
        a.finish();
    }

    private static void cooldown(M3aArena a) {
        Settlement s = settlement(a);
        Guard first = blower(a, s, 10);
        Guard second = blower(a, s, 12);
        Zombie[] zombies = {zombie(a, 30, 0), zombie(a, 30, 2), zombie(a, 32, 1)};
        first.setTarget(zombies[0]);
        a.check(DutyState.of(first).hornTarget() != null, "the first guard blows");
        second.setTarget(zombies[1]);
        a.check(DutyState.of(second).hornTarget() == null, "the same settlement blows once a minute");
        a.check(second.getTarget() == zombies[1], "the second guard fights right away");
        a.finish();
    }

    /** A guard on a real post at the origin with a horn, and a real territory; the duty zone is the post's reach. */
    private static GuardDuty postDuty(M3aArena a, Settlement s, int x) {
        Territory t = Territory.create(UUID.randomUUID(), "Test", s.id()).withPosts(List.of(new Post(UUID.randomUUID(), a.ground(x, 0))));
        a.data().putTerritory(t);
        a.onRelease(() -> a.data().removeTerritory(t.id()));
        return Memberships.joined(GuardDuty.UNASSIGNED.withRole(GuardRole.POST).withTerritoryId(Optional.of(t.id()))
                .withPostId(t.posts().stream().findFirst().map(Post::id)), s.id(), 0L);
    }

    private static void postRefuses(M3aArena a) {
        Settlement s = settlement(a);
        Guard post = a.guard(a.ground(0, 0), postDuty(a, s, 0), false);
        a.check(GuardHorns.rollSpawn(post, a.level.registryAccess(), RandomSource.create(3), 1.0), "the horn was given");
        Guard other = idle(a, 4, duty(a, s, GuardRole.STAY));
        Zombie target = zombie(a, 15, 0);
        zombie(a, 15, 2);
        zombie(a, 17, 1);
        post.setTarget(target);
        a.check(DutyState.of(post).hornTarget() == null, "no blow for a target outside the post's reach");
        a.check(post.getTarget() == null, "the target is refused");
        a.later(10, () -> {
            a.check(!called(other), "nobody was called");
            a.finish();
        });
    }

    private static void goOnAndReturn(M3aArena a) {
        Settlement s = settlement(a);
        Guard blower = blower(a, s, 40);
        Zombie first = zombie(a, 50, 0);
        Zombie second = zombie(a, 50, 2);
        Zombie third = zombie(a, 52, 1);
        Guard post = a.guard(a.ground(0, 0), postDuty(a, s, 0), false);
        Guard stay = idle(a, 2, duty(a, s, GuardRole.STAY));
        var postStart = post.position();
        var stayStart = stay.position();
        blower.setTarget(first);
        a.later(10, () -> {
            a.check(called(post) && called(stay), "both came");
            first.kill(a.level);
            a.later(5, () -> {
                a.check(called(post) && called(stay), "the call goes on to the next enemy of the fight");
                a.check(DutyState.of(post).help(post).threat().equals(second.getUUID()) || DutyState.of(post).help(post).threat().equals(third.getUUID()), "its threat is another enemy");
                second.kill(a.level);
                third.kill(a.level);
                a.later(5, () -> {
                    a.check(!called(post) && !called(stay), "the call ends with the last enemy");
                    a.later(500, () -> {
                        a.check(post.position().distanceTo(postStart) <= 4, "the post guard walked back to its post, " + post.position().distanceTo(postStart) + " away");
                        a.check(stay.position().distanceTo(stayStart) <= 4, "the hold guard walked back to its spot, " + stay.position().distanceTo(stayStart) + " away");
                        a.finish();
                    });
                });
            });
        });
    }

    private static void postHelperRetreats(M3aArena a) {
        Settlement s = settlement(a);
        Guard post = a.guard(a.ground(30, 0), postDuty(a, s, 0), false);
        post.setHealth(post.getMaxHealth() * 0.2F);
        Zombie zombie = zombie(a, 45, 0);
        zombie.setTarget(post);
        DutyState.of(post).answer(new HelpCall(zombie.getUUID(), zombie.blockPosition(), a.level.getGameTime() + 1200, 96), post.blockPosition());
        a.later(2, () -> post.setTarget(zombie));
        a.later(30, () -> {
            a.check(RetreatState.isRetreating(post), "a posted guard away from its post on a horn call retreats");
            a.finish();
        });
    }

    /** A fight that is already running: a guard with one enemy sees two more come into view and blows within a second. */
    private static void blowsInARunningFight(M3aArena a, int parity) {
        Settlement s = settlement(a);
        Guard blower = blower(a, s, 70);
        // Goals start only on every second tick, which one depends on the entity id.
        for (int i = 0; i < 50 && blower.getId() % 2 != parity; i++) {
            blower.discard();
            blower = blower(a, s, 70);
        }
        a.check(blower.getId() % 2 == parity, "a guard with the wanted id");
        runningFight(a, s, blower);
    }

    private static void runningFight(M3aArena a, Settlement s, Guard blower) {
        Guard post = idle(a, 0, duty(a, s, GuardRole.POST));
        Zombie first = zombie(a, 85, 0);
        blower.setTarget(first);
        a.check(DutyState.of(blower).hornTarget() == null && blower.getTarget() == first, "one enemy is no serious fight");
        zombie(a, 86, 2);
        zombie(a, 88, 1);
        a.later(45, () -> {
            a.check(called(post), "the horn was blown in the running fight and the post guard came");
            a.check(blower.getTarget() == first, "the blower still has its target");
            a.finish();
        });
    }

    /** Enemies close by: the guard first falls back away from them, blows there, and charges the same target. */
    private static void fallsBackThenBlows(M3aArena a) {
        Settlement s = settlement(a);
        Guard blower = blower(a, s, 70);
        Guard post = idle(a, 0, duty(a, s, GuardRole.POST));
        // Let the guard land first: a guard in the air has no path. The enemies come after that, or it would be in a fight already.
        a.later(10, () -> {
            Zombie target = zombie(a, 73, 0);
            zombie(a, 73, 2);
            zombie(a, 74, 1);
            double start = blower.distanceTo(target);
            blower.setTarget(target);
            a.check(DutyState.of(blower).hornTarget() != null, "the blower holds its target");
            a.later(12, () -> {
                a.check(blower.distanceTo(target) >= start + 1.5, "the guard falls back, " + start + " to " + blower.distanceTo(target));
                a.check(!called(post), "nothing was blown while the enemies were close");
                a.later(110, () -> {
                    a.check(called(post), "the guard blew after falling back");
                    a.check(blower.getTarget() == target, "the guard charges the same target again");
                    a.finish();
                });
            });
        });
    }

    /** A guard that may not leave its post does not blow with an enemy next to it, and tries again later. */
    private static void postDoesNotBlowWithAnEnemyClose(M3aArena a) {
        Settlement s = settlement(a);
        Guard post = a.guard(a.ground(70, 0), postDuty(a, s, 70), false);
        a.check(GuardHorns.rollSpawn(post, a.level.registryAccess(), RandomSource.create(5), 1.0), "the horn was given");
        Guard other = idle(a, 72, duty(a, s, GuardRole.STAY));
        Zombie target = zombie(a, 72, 1);
        Zombie second = zombie(a, 73, 3);
        zombie(a, 74, 2);
        post.setTarget(target);
        a.later(6, () -> {
            a.check(DutyState.of(post).hornTarget() == null, "given up at once, nothing can be blown here");
            post.setTarget(null);
            post.setTarget(second);
            a.check(DutyState.of(post).hornTarget() == null, "no new try right away because of another target");
            post.setTarget(target);
        });
        a.later(HornRules.BLOW_TICKS + 20, () -> {
            a.check(!called(other), "no blow with an enemy within 3 blocks");
            a.check(post.getTarget() == target, "the guard fights on");
            a.check(DutyState.of(post).hornTarget() == null, "the blow was given up");
            a.finish();
        });
    }
}
