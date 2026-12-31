package io.github.linusx1402.garrison.gametest;

import static io.github.linusx1402.garrison.gametest.HelpingGameTests.called;
import static io.github.linusx1402.garrison.gametest.HelpingGameTests.duty;
import static io.github.linusx1402.garrison.gametest.HelpingGameTests.settlement;
import static io.github.linusx1402.garrison.gametest.HelpingGameTests.wide;
import static io.github.linusx1402.garrison.gametest.HelpingGameTests.zombie;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.ai.GuardHorns;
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
}
