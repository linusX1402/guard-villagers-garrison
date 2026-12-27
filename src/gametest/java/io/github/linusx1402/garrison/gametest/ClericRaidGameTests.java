package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.support.ClericRaid;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/**
 * Clerics in raids (m1-gh). A started raid is costly to build here, so only the out-of-raid side is checked: nothing
 * changes outside raids. The in-raid path is listed under Client checks in the milestone report.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class ClericRaidGameTests {
    private static final int Z = -172_000;

    private ClericRaidGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "cleric_limit_unchanged_outside_raid", 100, 0, Z, ClericRaidGameTests::outsideRaid);
    }

    private static void outsideRaid(M3aArena a) {
        Villager cleric = EntityTypes.VILLAGER.create(a.level, EntitySpawnReason.COMMAND);
        cleric.setPos(a.ground(0, 0).getX() + 0.5, a.ground(0, 0).getY(), a.ground(0, 0).getZ() + 0.5);
        a.level.addFreshEntity(cleric);
        a.track(cleric);
        a.check(!ClericRaid.active(cleric), "no raid here, so the raid rules are not active");
        a.check(ClericRaid.limit(cleric, 3) == 3, "the base limit of 3 is returned outside a raid");
        a.finish();
    }
}
