package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.MainHandMeal;
import io.github.linusx1402.garrison.ai.RetreatState;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.rules.RetreatRules;
import io.github.linusx1402.garrison.store.GuardStore;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.minecraft.world.level.block.Blocks;
import tallestegg.guardvillagers.common.entities.Guard;

/** Potions, food and the shield during a retreat (feature/guard-retreat-recover). */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class RetreatRecoverGameTests {
    private static final int Z = -600_000;
    private static final int REST_AT = 150;

    private RetreatRecoverGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        reg(event, "retreat_recover_drinks_before_eating", 330, RetreatRecoverGameTests::drinksBeforeEating);
        reg(event, "retreat_recover_regeneration_potion_applies", 260, RetreatRecoverGameTests::regeneration);
        reg(event, "retreat_recover_hit_while_drinking_returns_potion", 330, RetreatRecoverGameTests::hitWhileDrinking);
        reg(event, "retreat_recover_not_retreating_never_drinks", 160, RetreatRecoverGameTests::notRetreating);
        reg(event, "retreat_recover_one_potion_at_a_time", 300, RetreatRecoverGameTests::onePotion);
        reg(event, "retreat_recover_shield_up_and_facing_while_close", 80, RetreatRecoverGameTests::shieldClose);
        reg(event, "retreat_recover_turns_and_runs_when_far", 80, RetreatRecoverGameTests::runsWhenFar);
        reg(event, "retreat_recover_shield_down_before_meal", 300, RetreatRecoverGameTests::shieldDownBeforeMeal);
        reg(event, "retreat_recover_offhand_food_is_eaten", 300, RetreatRecoverGameTests::offhandFood);
        reg(event, "retreat_recover_backs_off_to_water_not_into_enemy", 120, RetreatRecoverGameTests::waterBehind);
        reg(event, "retreat_recover_shield_guard_without_food_heals_by_rest", 420, RetreatRecoverGameTests::shieldHealsByRest);
    }

    private static int slot;

    private static void reg(RegisterGameTestsEvent event, String name, int ticks, Consumer<M3aArena> body) {
        M3aArena.register(event, name, ticks, -2_000 * slot++, Z, body);
    }

    private static Guard guard(M3aArena a, Settlement s, int x, float fraction, boolean shield) {
        Guard guard = a.guard(a.ground(x, 0), HelpingGameTests.duty(a, s, GuardRole.HOME), false);
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        if (shield) guard.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        guard.setHealth(guard.getMaxHealth() * fraction);
        return guard;
    }

    private static Zombie foe(M3aArena a, int x, Guard at) {
        Zombie zombie = HelpingGameTests.zombie(a, x, 0);
        zombie.setTarget(at);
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

    /** A hurt guard that rests at a cleric by tick {@link #REST_AT}; the foe stands clearly more than 16 blocks from there. */
    private static Guard resting(M3aArena a, boolean shield) {
        Settlement s = HelpingGameTests.settlement(a);
        cleric(a, -12);
        Guard guard = guard(a, s, 0, 0.2F, shield);
        Zombie zombie = foe(a, 11, guard);
        a.later(2, () -> guard.setTarget(zombie));
        return guard;
    }

    private static void requireRest(M3aArena a, Guard guard) {
        a.check(RetreatState.isRetreating(guard) && RetreatState.phase(guard) == RetreatRules.Phase.REST,
                "resting at the cleric, phase " + RetreatState.phase(guard));
    }

    private static ItemStack potion(boolean regeneration) {
        return PotionContents.createItemStack(Items.POTION, regeneration ? Potions.REGENERATION : Potions.HEALING);
    }

    private static int count(Guard guard, Item item) {
        GuardStore store = GuardStore.of(guard);
        int n = 0;
        for (int i = 0; i < GuardStore.SIZE; i++) if (store.getItem(i).is(item)) n += store.getItem(i).getCount();
        return n;
    }

    private static boolean shieldInUse(Guard guard) {
        return guard.isUsingItem() && guard.getUsedItemHand() == InteractionHand.OFF_HAND;
    }

    private static void drinksBeforeEating(M3aArena a) {
        Guard guard = resting(a, false);
        float[] before = new float[1];
        int[] goneAt = {-1};
        int[] beefAt = {-1};
        a.later(REST_AT, () -> {
            requireRest(a, guard);
            before[0] = guard.getHealth();
            GuardStore.of(guard).insert(potion(false));
            GuardStore.of(guard).insert(new ItemStack(Items.COOKED_BEEF, 6));
        });
        for (int t = REST_AT + 2; t < 300; t += 2) {
            int tick = t;
            a.later(t, () -> {
                if (goneAt[0] < 0 && count(guard, Items.POTION) == 0 && !guard.getMainHandItem().is(Items.POTION)) goneAt[0] = tick;
                if (beefAt[0] < 0 && (count(guard, Items.COOKED_BEEF) < 6 || guard.getMainHandItem().is(Items.COOKED_BEEF))) beefAt[0] = tick;
            });
        }
        a.later(310, () -> {
            a.check(goneAt[0] > 0, "the potion was drunk");
            a.check(beefAt[0] < 0 || beefAt[0] >= goneAt[0], "the potion came before the food (potion " + goneAt[0] + ", food " + beefAt[0] + ")");
            a.check(count(guard, Items.GLASS_BOTTLE) == 1, "one empty bottle is back in the pouch, has " + count(guard, Items.GLASS_BOTTLE));
            a.check(MainHandMeal.effectiveMainHand(guard).is(Items.IRON_SWORD), "the weapon is not lost");
            if (!MainHandMeal.isEating(guard)) a.check(guard.getMainHandItem().is(Items.IRON_SWORD), "weapon back in the hand");
            a.check(guard.getHealth() > before[0], "health rose, " + before[0] + " to " + guard.getHealth());
            a.finish();
        });
    }

    private static void regeneration(M3aArena a) {
        Guard guard = resting(a, false);
        a.later(REST_AT, () -> {
            requireRest(a, guard);
            GuardStore.of(guard).insert(potion(true));
        });
        a.later(REST_AT + 90, () -> {
            a.check(guard.hasEffect(MobEffects.REGENERATION), "the regeneration effect applies");
            a.check(count(guard, Items.POTION) == 0, "the potion is used up");
            a.check(count(guard, Items.GLASS_BOTTLE) == 1, "one bottle back in the pouch, has " + count(guard, Items.GLASS_BOTTLE));
            a.check(guard.getMainHandItem().is(Items.IRON_SWORD) && !MainHandMeal.isEating(guard), "weapon back, meal over");
            a.finish();
        });
    }

    private static void hitWhileDrinking(M3aArena a) {
        Guard guard = resting(a, false);
        boolean[] hit = {false};
        a.later(REST_AT, () -> {
            requireRest(a, guard);
            GuardStore.of(guard).insert(potion(true));
        });
        for (int t = REST_AT + 1; t < REST_AT + 120; t++) {
            a.later(t, () -> {
                if (hit[0] || !MainHandMeal.isEating(guard) || !guard.getMainHandItem().is(Items.POTION) || !guard.isUsingItem()) return;
                hit[0] = true;
                guard.hurtServer(a.level, a.level.damageSources().generic(), 1.0F);
                a.later(3, () -> {
                    a.check(!MainHandMeal.isEating(guard), "the drink was interrupted");
                    a.check(count(guard, Items.POTION) == 1, "the full potion is back in the pouch, has " + count(guard, Items.POTION));
                    a.check(count(guard, Items.GLASS_BOTTLE) == 0, "no bottle");
                    a.check(!guard.hasEffect(MobEffects.REGENERATION), "no effect from an unfinished drink");
                    a.check(guard.getMainHandItem().is(Items.IRON_SWORD), "weapon back in the hand");
                    a.finish();
                });
            });
        }
        a.later(REST_AT + 125, () -> a.check(hit[0], "the guard never started to drink"));
    }

    private static void notRetreating(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = guard(a, s, 0, 0.2F, false);
        a.later(5, () -> GuardStore.of(guard).insert(potion(false)));
        a.later(150, () -> {
            a.check(!RetreatState.isRetreating(guard), "not retreating without a fight");
            a.check(count(guard, Items.POTION) == 1, "the potion stays in the pouch");
            a.check(!MainHandMeal.isEating(guard) && count(guard, Items.GLASS_BOTTLE) == 0, "nothing was drunk");
            a.finish();
        });
    }

    private static void onePotion(M3aArena a) {
        Guard guard = resting(a, false);
        a.later(REST_AT, () -> {
            requireRest(a, guard);
            ItemStack two = potion(true);
            two.setCount(2);
            GuardStore.of(guard).insert(two);
        });
        a.later(REST_AT + 120, () -> {
            a.check(guard.hasEffect(MobEffects.REGENERATION), "the first potion works");
            a.check(count(guard, Items.POTION) == 1, "exactly one potion left, has " + count(guard, Items.POTION));
            a.check(count(guard, Items.GLASS_BOTTLE) == 1, "exactly one bottle, has " + count(guard, Items.GLASS_BOTTLE));
            a.finish();
        });
    }

    private static void shieldClose(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = guard(a, s, 0, 0.2F, true);
        Zombie zombie = foe(a, 4, guard);
        a.later(2, () -> guard.setTarget(zombie));
        int[] good = {0};
        double[] start = {0};
        a.later(3, () -> start[0] = guard.distanceTo(zombie));
        for (int t = 6; t < 60; t++) {
            a.later(t, () -> {
                double dist = guard.distanceTo(zombie);
                double yaw = Math.toRadians(guard.getYRot());
                double toX = zombie.getX() - guard.getX();
                double toZ = zombie.getZ() - guard.getZ();
                double dot = (-Math.sin(yaw) * toX + Math.cos(yaw) * toZ) / Math.max(dist, 0.01);
                if (RetreatState.isRetreating(guard) && shieldInUse(guard) && dist <= 7 && dot > 0.85) good[0]++;
            });
        }
        a.later(62, () -> {
            a.check(good[0] >= 10, "shield up and facing the threat within 7 blocks for " + good[0] + " ticks");
            a.check(guard.distanceTo(zombie) > start[0] + 1.5, "it still got away: " + start[0] + " to " + guard.distanceTo(zombie));
            a.finish();
        });
    }

    private static void runsWhenFar(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = guard(a, s, 0, 0.2F, true);
        Zombie zombie = foe(a, 10, guard);
        a.later(2, () -> guard.setTarget(zombie));
        int[] raisedFar = {0};
        for (int t = 6; t < 60; t++) {
            a.later(t, () -> {
                if (guard.distanceTo(zombie) > 7.5 && shieldInUse(guard)) raisedFar[0]++;
            });
        }
        a.later(62, () -> {
            a.check(RetreatState.isRetreating(guard), "retreating");
            a.check(raisedFar[0] == 0, "the shield was raised " + raisedFar[0] + " ticks while the threat was far");
            a.check(guard.distanceTo(zombie) > 13, "it ran away, distance " + guard.distanceTo(zombie));
            a.finish();
        });
    }

    private static void shieldDownBeforeMeal(M3aArena a) {
        Guard guard = resting(a, true);
        boolean[] ate = {false};
        boolean[] both = {false};
        a.later(REST_AT, () -> {
            requireRest(a, guard);
            guard.startUsingItem(InteractionHand.OFF_HAND);
            GuardStore.of(guard).insert(new ItemStack(Items.COOKED_BEEF, 6));
        });
        for (int t = REST_AT + 1; t < 260; t++) {
            a.later(t, () -> {
                if (MainHandMeal.isEating(guard)) {
                    ate[0] = true;
                    if (shieldInUse(guard)) both[0] = true;
                }
            });
        }
        a.later(270, () -> {
            a.check(ate[0], "the guard ate");
            a.check(!both[0], "the shield was never up during the meal");
            a.check(guard.getOffhandItem().is(Items.SHIELD), "the shield stays on the arm");
            a.finish();
        });
    }

    private static void offhandFood(M3aArena a) {
        Guard guard = resting(a, false);
        a.later(REST_AT, () -> {
            requireRest(a, guard);
            guard.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.COOKED_BEEF, 3));
        });
        a.later(REST_AT + 100, () -> {
            a.check(guard.getOffhandItem().getCount() < 3, "food in the off hand is eaten to the end, left " + guard.getOffhandItem());
            a.finish();
        });
    }

    private static void waterBehind(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        for (int x = -5; x <= -3; x++) {
            for (int z = -8; z <= 8; z++) {
                BlockPos p = a.ground(x, z).below();
                var old = a.level.getBlockState(p);
                a.level.setBlock(p, Blocks.WATER.defaultBlockState(), 2);
                a.onRelease(() -> a.level.setBlock(p, old, 2));
            }
        }
        Guard guard = guard(a, s, 0, 0.2F, true);
        Zombie zombie = foe(a, 4, guard);
        a.later(2, () -> guard.setTarget(zombie));
        double[] nearest = {100};
        for (int t = 4; t < 100; t++) a.later(t, () -> nearest[0] = Math.min(nearest[0], guard.distanceTo(zombie)));
        a.later(100, () -> {
            a.check(RetreatState.isRetreating(guard), "retreating");
            a.check(nearest[0] > 3, "it never walks up to the enemy, nearest " + nearest[0]);
            a.finish();
        });
    }

    private static void shieldHealsByRest(M3aArena a) {
        Guard guard = resting(a, true);
        float[] before = new float[1];
        a.later(REST_AT, () -> {
            requireRest(a, guard);
            before[0] = guard.getHealth();
        });
        a.later(REST_AT + 230, () -> {
            a.check(guard.getHealth() > before[0], "health rose by resting, " + before[0] + " to " + guard.getHealth());
            a.check(!shieldInUse(guard) && guard.getOffhandItem().is(Items.SHIELD), "shield on the arm, not raised");
            a.check(!MainHandMeal.isEating(guard), "no meal without food");
            a.finish();
        });
    }
}
