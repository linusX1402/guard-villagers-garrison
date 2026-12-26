package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.registry.ModAttachments;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** A guard with an empty off hand gets food from a farmer or fisherman nearby, once a day, and only when it needs it. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class GuardFoodGameTests {
    private static final int Z = -150_000;
    private static final int WAIT = 260;

    private GuardFoodGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "food_farmer_gives_bread", 400, -90_000, Z, a -> gives(a, VillagerProfession.FARMER, true));
        M3aArena.register(event, "food_fisherman_gives_fish", 400, -92_000, Z, a -> gives(a, VillagerProfession.FISHERMAN, false));
        M3aArena.register(event, "food_guard_with_food_stays", 400, -94_000, Z, GuardFoodGameTests::hasFood);
        M3aArena.register(event, "food_cooldown_holds", 400, -96_000, Z, GuardFoodGameTests::cooldown);
    }

    private static Villager villager(M3aArena a, BlockPos pos, ResourceKey<VillagerProfession> profession) {
        Villager villager = EntityTypes.VILLAGER.create(a.level, EntitySpawnReason.COMMAND);
        villager.setPos(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
        villager.setVillagerData(villager.getVillagerData().withProfession(a.level.registryAccess(), profession));
        villager.setNoAi(true);
        villager.setPersistenceRequired();
        a.level.addFreshEntity(villager);
        a.track(villager);
        return villager;
    }

    private static void gives(M3aArena a, ResourceKey<VillagerProfession> profession, boolean bread) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        villager(a, a.ground(6, 0), profession);
        a.check(guard.getOffhandItem().isEmpty(), "starts with an empty off hand");
        a.later(WAIT, () -> {
            ItemStack off = guard.getOffhandItem();
            boolean ok = bread ? off.is(Items.BREAD) : off.is(Items.COOKED_COD) || off.is(Items.COOKED_SALMON);
            a.check(ok && off.getCount() == 3, "the guard holds 3 " + (bread ? "bread" : "cooked fish") + ", has " + off);
            a.check(guard.getData(ModAttachments.FOOD_READY_AT) > 0L, "the cooldown is set");
            a.finish();
        });
    }

    private static void hasFood(M3aArena a) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        guard.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.COOKED_BEEF));
        // Only the food goal may move it: an idle stroll could end next to the farmer.
        guard.goalSelector.removeAllGoals(goal -> !goal.getClass().getSimpleName().equals("GuardFoodGoal"));
        a.check(guard.goalSelector.getAvailableGoals().size() == 1, "the guard has the food goal");
        Villager farmer = villager(a, a.ground(6, 0), VillagerProfession.FARMER);
        a.later(WAIT, () -> {
            a.check(guard.getOffhandItem().is(Items.COOKED_BEEF) && guard.getOffhandItem().getCount() == 1, "the food stays as it was");
            a.check(guard.distanceToSqr(farmer) > 16, "the guard did not walk to the farmer");
            a.finish();
        });
    }

    private static void cooldown(M3aArena a) {
        Guard guard = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        guard.setData(ModAttachments.FOOD_READY_AT, a.level.getGameTime() + 24_000L);
        villager(a, a.ground(6, 0), VillagerProfession.FARMER);
        a.later(WAIT, () -> {
            a.check(guard.getOffhandItem().isEmpty(), "no food during the cooldown, has " + guard.getOffhandItem());
            a.finish();
        });
    }
}
