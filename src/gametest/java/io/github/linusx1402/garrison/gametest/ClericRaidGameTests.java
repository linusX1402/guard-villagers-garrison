package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.support.ClericRaid;
import java.lang.reflect.Field;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.raid.Raid;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardDataAttachments;
import tallestegg.guardvillagers.common.entities.Guard;
import tallestegg.guardvillagers.common.entities.ai.tasks.HealGuardAndHero;

/**
 * Clerics in raids (m1-gh). A raid is put straight into the level's raid map by reflection. Vanilla stops a raid whose
 * centre is no village, so the tests put a fresh one back every tick and remove it on release.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class ClericRaidGameTests {
    private static final int Z = -172_000;
    private static final int RAID_ID = 880_001;

    private ClericRaidGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "cleric_limit_unchanged_outside_raid", 100, 0, Z, ClericRaidGameTests::outsideRaid);
        M3aArena.register(event, "cleric_heals_in_raid_after_daily_limit", 800, 2_000, Z, ClericRaidGameTests::raidHeals);
    }

    /** Puts (or replaces) an active raid at {@code center}; removed again when the arena is released. */
    @SuppressWarnings("unchecked")
    static void putRaid(M3aArena a, BlockPos center) {
        try {
            Field f = net.minecraft.world.entity.raid.Raids.class.getDeclaredField("raidMap");
            f.setAccessible(true);
            ((it.unimi.dsi.fastutil.ints.Int2ObjectMap<Raid>) f.get(a.level.getRaids())).put(RAID_ID, new Raid(center, Difficulty.NORMAL));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot reach the raid map", e);
        }
    }

    static void removeRaid(M3aArena a) {
        try {
            Field f = net.minecraft.world.entity.raid.Raids.class.getDeclaredField("raidMap");
            f.setAccessible(true);
            ((it.unimi.dsi.fastutil.ints.Int2ObjectMap<Raid>) f.get(a.level.getRaids())).remove(RAID_ID);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot reach the raid map", e);
        }
    }

    /** Sets the raid put by putRaid to VICTORY, as it stays for the celebration after a win. */
    @SuppressWarnings("unchecked")
    static void finishRaid(M3aArena a) {
        try {
            Field f = net.minecraft.world.entity.raid.Raids.class.getDeclaredField("raidMap");
            f.setAccessible(true);
            Raid raid = ((it.unimi.dsi.fastutil.ints.Int2ObjectMap<Raid>) f.get(a.level.getRaids())).get(RAID_ID);
            Field status = Raid.class.getDeclaredField("status");
            status.setAccessible(true);
            status.set(raid, Enum.valueOf((Class<Enum>) status.getType(), "VICTORY"));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot reach the raid status", e);
        }
    }

    private static Villager cleric(M3aArena a) {
        Villager cleric = EntityTypes.VILLAGER.create(a.level, EntitySpawnReason.COMMAND);
        BlockPos p = a.ground(0, 0);
        cleric.setPos(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
        cleric.setVillagerData(cleric.getVillagerData().withProfession(a.level.registryAccess(), VillagerProfession.CLERIC));
        cleric.setNoAi(true);
        cleric.setPersistenceRequired();
        a.level.addFreshEntity(cleric);
        a.track(cleric);
        return cleric;
    }

    private static void outsideRaid(M3aArena a) {
        Villager cleric = cleric(a);
        a.check(!ClericRaid.active(cleric), "no raid here, so the raid rules are not active");
        a.check(ClericRaid.limit(cleric, 3) == 3, "the base limit of 3 is returned outside a raid");
        // A raid that is won or lost stays in the map for its celebration: it must not count.
        a.onRelease(() -> removeRaid(a));
        putRaid(a, cleric.blockPosition());
        a.check(ClericRaid.active(cleric), "a running raid counts");
        finishRaid(a);
        a.check(!ClericRaid.active(cleric) && ClericRaid.limit(cleric, 3) == 3, "a raid that is already over does not count");
        a.finish();
    }

    private static void raidHeals(M3aArena a) {
        a.onRelease(() -> removeRaid(a));
        Villager cleric = cleric(a);
        Guard guard = a.guard(a.ground(1, 0), io.github.linusx1402.garrison.model.GuardDuty.UNASSIGNED, true);
        guard.setHealth(5.0F);
        cleric.getBrain().setMemory(MemoryModuleType.NEAREST_LIVING_ENTITIES, List.of(guard));
        // The cleric has used its 3 for today: count at the limit, time stamp now.
        long stamp = a.level.getOverworldClockTime();
        cleric.setData(GuardDataAttachments.TIMES_THROWN_POTION.get(), 3);
        cleric.setData(GuardDataAttachments.LAST_THROWN_POTION.get(), stamp);

        HealGuardAndHero heal = new HealGuardAndHero();
        long now = a.level.getGameTime();
        a.check(!heal.tryStart(a.level, cleric, now), "outside a raid the daily limit refuses the cleric");

        putRaid(a, cleric.blockPosition());
        a.check(ClericRaid.active(cleric), "the raid is active at the cleric");
        a.check(heal.tryStart(a.level, cleric, now), "in a raid a cleric that used its 3 starts to heal");
        heal.throwPotion(a.level, cleric);
        heal.tickOrStop(a.level, cleric, now);
        a.check(cleric.getData(GuardDataAttachments.TIMES_THROWN_POTION.get()) == 3, "the daily count is unchanged");
        a.check(cleric.getData(GuardDataAttachments.LAST_THROWN_POTION.get()) == stamp, "the daily time stamp is unchanged");
        heal.doStop(a.level, cleric, now);
        a.check(cleric.getData(GuardDataAttachments.TIMES_THROWN_POTION.get()) == 3
                && cleric.getData(GuardDataAttachments.LAST_THROWN_POTION.get()) == stamp, "stopping a raid heal does not reset the day");
        a.check(!heal.tryStart(a.level, cleric, now), "a second heal right away is refused");

        long target = now + GarrisonConfig.CLERIC_RAID_HEAL_SECONDS.get() * 20L + 2;
        a.helper.startSequence().thenWaitUntil(() -> {
            putRaid(a, cleric.blockPosition());
            a.helper.assertTrue(a.level.getGameTime() >= target, "waiting for the raid heal gate");
        }).thenExecute(() -> a.guarded(() -> {
            putRaid(a, cleric.blockPosition());
            long later = a.level.getGameTime();
            // The first raid heal threw a healing potion at the guard (hp 5 to full): hurt it again, or no heal has a target.
            guard.setHealth(5.0F);
            a.check(heal.tryStart(a.level, cleric, later), "after the gate a second raid heal is allowed");
            heal.doStop(a.level, cleric, later);
            removeRaid(a);
            a.check(!ClericRaid.active(cleric), "the raid is gone");
            a.check(!heal.tryStart(a.level, cleric, later), "without the raid the daily limit refuses again");
            a.check(cleric.getData(GuardDataAttachments.TIMES_THROWN_POTION.get()) == 3, "the count is still 3 at the end");
            a.finish();
        }));
    }
}
