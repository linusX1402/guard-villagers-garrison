package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.support.SmithRepair;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;
import tallestegg.guardvillagers.common.entities.ai.tasks.RepairGuardEquipment;

/** Smiths repairing guard gear by their level share, at most a set number of guards a day. The base task is driven step by step. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class SmithRepairGameTests {
    private static final int Z = -230_000;

    private SmithRepairGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "smith_armourer_repairs_armour_by_level_share", 100, 0, Z, SmithRepairGameTests::armourer);
        M3aArena.register(event, "smith_weaponsmith_repairs_the_weapon", 100, 2_000, Z, SmithRepairGameTests::weaponsmith);
        M3aArena.register(event, "smith_repairs_after_an_interrupted_visit", 100, 6_000, Z, SmithRepairGameTests::interrupted);
        M3aArena.register(event, "smith_takes_turns_between_two_guards", 100, 8_000, Z, SmithRepairGameTests::takesTurns);
        M3aArena.register(event, "horn_effect_waits_behind_a_stronger_one", 100, 10_000, Z, SmithRepairGameTests::strongerEffect);
        M3aArena.register(event, "smith_helps_three_guards_a_day", 200, 4_000, Z, SmithRepairGameTests::perDay);
    }

    private static Villager smith(M3aArena a, ResourceKey<VillagerProfession> profession, int level) {
        Villager v = EntityTypes.VILLAGER.create(a.level, EntitySpawnReason.COMMAND);
        BlockPos p = a.ground(0, 0);
        v.setPos(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
        v.setVillagerData(v.getVillagerData().withProfession(a.level.registryAccess(), profession).withLevel(level));
        v.setNoAi(true);
        v.setPersistenceRequired();
        a.level.addFreshEntity(v);
        a.track(v);
        return v;
    }

    private static ItemStack damaged(net.minecraft.world.item.Item item, int damage) {
        ItemStack s = new ItemStack(item);
        s.setDamageValue(damage);
        return s;
    }

    private static Guard guard(M3aArena a, ItemStack chest, ItemStack sword) {
        Guard g = a.guard(a.ground(1, 0), GuardDuty.UNASSIGNED, true);
        g.guardInventory.setItem(1, chest);
        g.guardInventory.setItem(4, sword);
        return g;
    }

    /** A whole visit: the task starts (or not) for the smith, ticks three times and stops. True if it started. */
    private static boolean visit(M3aArena a, RepairGuardEquipment task, Villager smith, Guard guard) {
        smith.getBrain().setMemory(MemoryModuleType.NEAREST_LIVING_ENTITIES, List.of(guard));
        long now = a.level.getGameTime();
        if (!task.tryStart(a.level, smith, now)) return false;
        for (int i = 0; i < 3; i++) task.tickOrStop(a.level, smith, now);
        task.doStop(a.level, smith, now);
        return true;
    }

    private static void armourer(M3aArena a) {
        Villager smith = smith(a, VillagerProfession.ARMORER, 3);
        Guard guard = guard(a, damaged(Items.IRON_CHESTPLATE, 200), damaged(Items.IRON_SWORD, 200));
        a.check(visit(a, new RepairGuardEquipment(), smith, guard), "the armourer starts for a worn chestplate");
        // Iron chestplate 240, journeyman 30%: 72 points back. The sword is not the armourer's.
        a.check(guard.guardInventory.getItem(1).getDamageValue() == 128, "chestplate damage " + guard.guardInventory.getItem(1).getDamageValue() + " is 128");
        a.check(guard.guardInventory.getItem(4).getDamageValue() == 200, "the sword is untouched");
        a.finish();
    }

    private static void weaponsmith(M3aArena a) {
        Villager smith = smith(a, VillagerProfession.WEAPONSMITH, 3);
        Guard guard = guard(a, damaged(Items.IRON_CHESTPLATE, 200), damaged(Items.IRON_SWORD, 200));
        a.check(visit(a, new RepairGuardEquipment(), smith, guard), "the weaponsmith starts for a worn sword");
        // Iron sword 250, journeyman 30%: 75 points back.
        a.check(guard.guardInventory.getItem(4).getDamageValue() == 125, "sword damage " + guard.guardInventory.getItem(4).getDamageValue() + " is 125");
        a.check(guard.guardInventory.getItem(1).getDamageValue() == 200, "the armour is untouched");
        a.finish();
    }

    private static void interrupted(M3aArena a) {
        Villager smith = smith(a, VillagerProfession.WEAPONSMITH, 1);
        smith.setData(tallestegg.guardvillagers.GuardDataAttachments.TIMES_REPAIRED_GUARD.get(), 1);
        Guard guard = guard(a, ItemStack.EMPTY, damaged(Items.IRON_SWORD, 200));
        a.check(visit(a, new RepairGuardEquipment(), smith, guard), "the smith starts");
        a.check(guard.guardInventory.getItem(4).getDamageValue() == 150, "repaired although the last visit was cut short");
        a.finish();
    }

    /** Both guards still need help after one repair; the smith goes to the other one next. */
    private static void takesTurns(M3aArena a) {
        Villager smith = smith(a, VillagerProfession.WEAPONSMITH, 1);
        RepairGuardEquipment task = new RepairGuardEquipment();
        Guard first = guard(a, ItemStack.EMPTY, damaged(Items.IRON_SWORD, 240));
        Guard second = guard(a, ItemStack.EMPTY, damaged(Items.IRON_SWORD, 240));
        for (int i = 0; i < 2; i++) {
            smith.getBrain().setMemory(MemoryModuleType.NEAREST_LIVING_ENTITIES, List.of(first, second));
            long now = a.level.getGameTime();
            a.check(task.tryStart(a.level, smith, now), "visit " + i + " starts");
            for (int t = 0; t < 3; t++) task.tickOrStop(a.level, smith, now);
            task.doStop(a.level, smith, now);
        }
        a.check(first.guardInventory.getItem(4).getDamageValue() == 190, "the first guard was helped once");
        a.check(second.guardInventory.getItem(4).getDamageValue() == 190, "the second guard was helped once");
        a.finish();
    }

    /** A stronger effect that ends soon does not swallow the horn's: the horn's effect is there once it is over. */
    private static void strongerEffect(M3aArena a) {
        Guard guard = guard(a, ItemStack.EMPTY, ItemStack.EMPTY);
        var speed = net.minecraft.world.effect.MobEffects.SPEED;
        guard.addEffect(new net.minecraft.world.effect.MobEffectInstance(speed, 10, 1));
        io.github.linusx1402.garrison.ai.HornEffects.give(guard, List.of(new io.github.linusx1402.garrison.ai.HornEffects.Buff("speed", 0)), 600);
        a.check(guard.getEffect(speed).getAmplifier() == 1, "the stronger effect stays");
        a.later(30, () -> {
            a.check(guard.hasEffect(speed) && guard.getEffect(speed).getAmplifier() == 0, "then the horn's effect runs");
            a.finish();
        });
    }

    private static void perDay(M3aArena a) {
        Villager smith = smith(a, VillagerProfession.WEAPONSMITH, 1);
        RepairGuardEquipment task = new RepairGuardEquipment();
        Guard above = guard(a, ItemStack.EMPTY, damaged(Items.IRON_SWORD, 100));
        a.check(!visit(a, task, smith, above), "an item above half durability does not bring the smith");
        a.check(above.guardInventory.getItem(4).getDamageValue() == 100, "it stays as it was");
        for (int i = 1; i <= 3; i++) {
            Guard g = guard(a, ItemStack.EMPTY, damaged(Items.IRON_SWORD, 200));
            a.check(visit(a, task, smith, g), "guard " + i + " of the day is repaired");
            a.check(g.guardInventory.getItem(4).getDamageValue() == 150, "novice 20% of 250 is 50 back");
        }
        Guard fourth = guard(a, ItemStack.EMPTY, damaged(Items.IRON_SWORD, 200));
        a.check(!visit(a, task, smith, fourth), "the fourth guard on the same day is not repaired");
        a.check(fourth.guardInventory.getItem(4).getDamageValue() == 200, "it keeps its damage");
        // The next day: the count of yesterday is gone.
        long today = SmithRepair.dayOf(a.level.getOverworldClockTime());
        smith.setData(ModAttachments.SMITH_DAY.get(), new SmithRepair.Day(today - 1, 3));
        a.check(visit(a, task, smith, fourth), "on the next day the guard is repaired");
        a.check(fourth.guardInventory.getItem(4).getDamageValue() == 150, "50 points back");
        a.finish();
    }
}
