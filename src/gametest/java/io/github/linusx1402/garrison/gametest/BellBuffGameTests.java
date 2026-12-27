package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.support.BellBuff;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffects;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** The bell buff (m1-gh): called through BellBuff.onRing, the single method the BellBlockEntity mixin hooks. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class BellBuffGameTests {
    private static final int Z = -171_000;

    private BellBuffGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "bell_buff_hostile_radius", 200, 0, Z, a -> HelpingGameTests.wide(a, BellBuffGameTests::radius));
        M3aArena.register(event, "bell_buff_needs_raid_or_hostile", 200, 2_000, Z, a -> HelpingGameTests.wide(a, BellBuffGameTests::needsReason));
        M3aArena.register(event, "bell_buff_cooldown", 200, 4_000, Z, a -> HelpingGameTests.wide(a, BellBuffGameTests::cooldown));
        M3aArena.register(event, "bell_buff_raid_without_hostile", 200, 6_000, Z, a -> HelpingGameTests.wide(a, BellBuffGameTests::raidNoHostile));
    }

    private static boolean buffed(Guard g) {
        return g.hasEffect(MobEffects.RESISTANCE);
    }

    private static void radius(M3aArena a) {
        BellBuff.clear();
        Settlement s = HelpingGameTests.settlement(a);
        Guard near = HelpingGameTests.guard(a, s, 10, GuardRole.HOME);
        Guard far = HelpingGameTests.guard(a, s, 60, GuardRole.HOME);
        HelpingGameTests.zombie(a, 4, 4);
        BlockPos bell = a.ground(0, 0);
        BellBuff.onRing(a.level, bell);
        a.check(buffed(near), "a guard 10 blocks from the bell got Resistance");
        a.check(!buffed(far), "a guard 60 blocks away got nothing");
        a.finish();
    }

    private static void needsReason(M3aArena a) {
        BellBuff.clear();
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = HelpingGameTests.guard(a, s, 10, GuardRole.HOME);
        HelpingGameTests.zombie(a, 40, 0); // 40 blocks from the bell, outside the 32 block hostile radius
        BlockPos bell = a.ground(0, 0);
        BellBuff.onRing(a.level, bell);
        a.check(!buffed(guard), "no raid and no hostile mob within 32 blocks: no effect");
        a.finish();
    }

    private static void raidNoHostile(M3aArena a) {
        BellBuff.clear();
        a.onRelease(() -> ClericRaidGameTests.removeRaid(a));
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = HelpingGameTests.guard(a, s, 10, GuardRole.HOME);
        BlockPos bell = a.ground(0, 0);
        BellBuff.onRing(a.level, bell);
        a.check(!buffed(guard), "no raid and no hostile: no effect");
        ClericRaidGameTests.putRaid(a, bell);
        BellBuff.onRing(a.level, bell);
        a.check(buffed(guard), "a raid at the bell buffs with no hostile mob near");
        // A won raid stays in the map for its celebration and must not count.
        guard.removeEffect(MobEffects.RESISTANCE);
        BellBuff.clear();
        ClericRaidGameTests.finishRaid(a);
        BellBuff.onRing(a.level, bell);
        a.check(!buffed(guard), "a raid that is already over does not buff");
        a.finish();
    }

    private static void cooldown(M3aArena a) {
        BellBuff.clear();
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = HelpingGameTests.guard(a, s, 10, GuardRole.HOME);
        HelpingGameTests.zombie(a, 4, 4);
        BlockPos bell = a.ground(0, 0);
        BellBuff.onRing(a.level, bell);
        a.check(buffed(guard), "the first ring buffs");
        guard.removeEffect(MobEffects.RESISTANCE);
        BellBuff.onRing(a.level, bell);
        a.check(!buffed(guard), "the same bell, rung again within its cooldown, does not buff");
        BellBuff.onRing(a.level, a.ground(5, 0));
        a.check(buffed(guard), "another bell has its own cooldown");
        a.finish();
    }
}
