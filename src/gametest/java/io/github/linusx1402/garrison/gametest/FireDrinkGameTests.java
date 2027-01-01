package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.MainHandMeal;
import io.github.linusx1402.garrison.ai.PotionDrinks;
import io.github.linusx1402.garrison.ai.RetreatState;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.rules.PotionKind;
import io.github.linusx1402.garrison.store.GuardStore;
import io.github.linusx1402.garrison.store.PotionKinds;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.core.Holder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** The fire resistance drink: when it starts, when it does not, and that nothing (damage, fight, retreat) cuts it short. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class FireDrinkGameTests {
    private static final int Z = -900_000;

    private FireDrinkGameTests() {}

    private record Case(String name, Consumer<M3aArena> body) {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        Case[] cases = {
                new Case("lava_drinks_and_gets_effect", FireDrinkGameTests::lava),
                new Case("burning_5s_drinks_bottle_returns", FireDrinkGameTests::burning),
                new Case("burning_1_5s_no_drink", a -> none(a, 30, 1.0F, false)),
                new Case("burning_in_water_no_drink", a -> none(a, 100, 1.0F, true)),
                new Case("low_health_short_fire_no_drink", a -> none(a, 35, 0.3F, false)),
                new Case("mid_fight_completes", FireDrinkGameTests::midFight),
                new Case("retreating_keeps_drink_while_fleeing", FireDrinkGameTests::retreating),
                new Case("no_bottle_nothing", FireDrinkGameTests::noBottle),
                new Case("effect_active_nothing", FireDrinkGameTests::effectActive),
                new Case("works_with_combat_potions_off", FireDrinkGameTests::combatOff),
                new Case("replaces_combat_drink", FireDrinkGameTests::replacesCombat),
                new Case("raised_shield_does_not_block_it", FireDrinkGameTests::shieldUp),
                new Case("burning_guard_no_target_no_retreat", FireDrinkGameTests::noRetreat)};
        for (int i = 0; i < cases.length; i++) {
            M3aArena.register(event, "fire_drink_" + cases[i].name(), 300, -900_000 - 2_000 * i, Z, cases[i].body());
        }
    }

    private static ItemStack potion(Holder<Potion> p) {
        return PotionContents.createItemStack(Items.POTION, p);
    }

    private static ItemStack fire() {
        return potion(Potions.FIRE_RESISTANCE);
    }

    /** A guard with a sword and {@code pouch}; 200 health so fire and lava never kill it during a test. */
    private static Guard guard(M3aArena a, ItemStack... pouch) {
        Guard g = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        g.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200.0);
        g.setHealth(200.0F);
        g.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        for (int i = 0; i < pouch.length; i++) GuardStore.of(g).setItem(i, pouch[i]);
        return g;
    }

    private static Zombie zombie(M3aArena a, Guard g, double dx, double dz) {
        Zombie z = EntityTypes.ZOMBIE.create(a.level, EntitySpawnReason.COMMAND);
        z.setPos(g.getX() + dx, g.getY(), g.getZ() + dz);
        z.setNoAi(true);
        z.setPersistenceRequired();
        z.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        a.level.addFreshEntity(z);
        a.track(z);
        return z;
    }

    private static boolean drinking(Guard g) {
        return MainHandMeal.isEating(g) && g.isUsingItem() && PotionKinds.of(g.getMainHandItem()) == PotionKind.FIRE_RESISTANCE;
    }

    private static int items(Guard g, Predicate<ItemStack> p) {
        int n = p.test(g.getMainHandItem()) ? g.getMainHandItem().getCount() : 0;
        for (int i = 0; i < GuardStore.SIZE; i++) if (p.test(GuardStore.of(g).getItem(i))) n += GuardStore.of(g).getItem(i).getCount();
        return n;
    }

    private static void block(M3aArena a, BlockPos p, net.minecraft.world.level.block.Block b) {
        a.level.setBlock(p, b.defaultBlockState(), 3);
        a.onRelease(() -> a.level.setBlock(p, Blocks.AIR.defaultBlockState(), 3));
    }

    /** Sets the guard on fire again every tick for {@code ticks} ticks. */
    private static void keepBurning(M3aArena a, Guard g, int fireTicks, int ticks) {
        if (ticks <= 0) return;
        g.setRemainingFireTicks(fireTicks);
        a.later(1, () -> keepBurning(a, g, fireTicks, ticks - 1));
    }

    private static void finishedChecks(M3aArena a, Guard g, String what) {
        a.check(!MainHandMeal.isEating(g) && g.getMainHandItem().is(Items.IRON_SWORD), what + ": sword back, has " + g.getMainHandItem());
        a.check(g.hasEffect(MobEffects.FIRE_RESISTANCE), what + ": fire resistance active");
        a.check(items(g, s -> PotionKinds.of(s) == PotionKind.FIRE_RESISTANCE) == 0, what + ": the potion is gone");
        a.check(items(g, s -> s.is(Items.GLASS_BOTTLE)) == 1, what + ": the empty bottle is in the pouch");
    }

    private static void lava(M3aArena a) {
        Guard g = guard(a, fire());
        block(a, g.blockPosition(), Blocks.LAVA);
        a.later(25, () -> a.check(drinking(g), "drinks in lava, hand " + g.getMainHandItem()));
        a.later(90, () -> {
            finishedChecks(a, g, "lava");
            a.finish();
        });
    }

    private static void burning(M3aArena a) {
        Guard g = guard(a, fire());
        a.later(2, () -> g.setRemainingFireTicks(100));
        a.later(25, () -> a.check(drinking(g), "drinks while burning 5 s, hand " + g.getMainHandItem()));
        a.later(90, () -> {
            finishedChecks(a, g, "burning");
            a.finish();
        });
    }

    private static void none(M3aArena a, int fireTicks, float health, boolean water) {
        Guard g = guard(a, fire());
        g.setHealth(g.getMaxHealth() * health);
        if (water) {
            // Walled in under water: neither its steps, the current nor bobbing up may take it out, where it would burn on.
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                block(a, g.blockPosition().relative(d), Blocks.GLASS);
                block(a, g.blockPosition().relative(d).above(), Blocks.GLASS);
            }
            block(a, g.blockPosition().above(2), Blocks.GLASS);
            block(a, g.blockPosition().above(), Blocks.WATER);
            block(a, g.blockPosition(), Blocks.WATER);
            keepBurning(a, g, fireTicks, 45);
        } else {
            a.later(2, () -> g.setRemainingFireTicks(fireTicks));
        }
        a.later(45, () -> {
            a.check(!MainHandMeal.isEating(g) && g.getMainHandItem().is(Items.IRON_SWORD), "no drink");
            a.check(items(g, s -> PotionKinds.of(s) == PotionKind.FIRE_RESISTANCE) == 1, "pouch untouched");
            a.finish();
        });
    }

    private static void midFight(M3aArena a) {
        Guard g = guard(a, fire());
        Zombie z = zombie(a, g, 6, 0);
        g.setTarget(z);
        a.later(2, () -> g.setRemainingFireTicks(100));
        a.later(25, () -> a.check(drinking(g), "drinks mid-fight, hand " + g.getMainHandItem()));
        a.later(100, () -> {
            finishedChecks(a, g, "mid-fight");
            a.check(g.getTarget() == z, "the target is back, has " + g.getTarget());
            a.finish();
        });
    }

    private static void retreating(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard g = a.guard(a.ground(0, 0), HelpingGameTests.duty(a, s, GuardRole.HOME), false);
        g.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200.0);
        g.setHealth(40.0F); // 20%: retreats
        g.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        GuardStore.of(g).setItem(0, fire());
        Zombie z = HelpingGameTests.zombie(a, 6, 0);
        z.setTarget(g);
        a.later(2, () -> g.setTarget(z));
        a.later(20, () -> {
            a.check(RetreatState.isRetreating(g), "the guard retreats");
            g.setRemainingFireTicks(200);
        });
        a.later(40, () -> {
            a.check(RetreatState.isRetreating(g), "still retreating");
            a.check(drinking(g), "drinks while fleeing, hand " + g.getMainHandItem());
        });
        a.later(60, () -> a.check(drinking(g) || g.hasEffect(MobEffects.FIRE_RESISTANCE), "keeps drinking while fleeing"));
        a.later(110, () -> {
            a.check(g.hasEffect(MobEffects.FIRE_RESISTANCE), "fire resistance active after fleeing, hand " + g.getMainHandItem());
            a.check(items(g, it -> it.is(Items.GLASS_BOTTLE)) == 1, "the empty bottle is in the pouch");
            a.finish();
        });
    }

    /** Using an item while another is in use does nothing: the shield has to come down first. */
    private static void shieldUp(M3aArena a) {
        Guard g = guard(a, fire());
        g.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        for (int t = 2; t <= 8; t++) {
            a.later(t, () -> {
                g.setRemainingFireTicks(200);
                if (!g.isUsingItem() && !PotionDrinks.isFireDrink(g)) g.startUsingItem(InteractionHand.OFF_HAND);
            });
        }
        a.later(20, () -> a.check(drinking(g) && g.getUsedItemHand() == InteractionHand.MAIN_HAND, "drinks, using " + g.getUseItem()));
        a.later(80, () -> {
            a.check(g.hasEffect(MobEffects.FIRE_RESISTANCE), "fire resistance active, hand " + g.getMainHandItem());
            a.check(g.getMainHandItem().is(Items.IRON_SWORD) && g.getOffhandItem().is(Items.SHIELD), "sword and shield are back");
            a.finish();
        });
    }

    private static void noBottle(M3aArena a) {
        Guard g = guard(a);
        a.later(2, () -> g.setRemainingFireTicks(100));
        a.later(45, () -> {
            a.check(!MainHandMeal.isEating(g) && g.getMainHandItem().is(Items.IRON_SWORD), "nothing without a bottle");
            a.finish();
        });
    }

    private static void effectActive(M3aArena a) {
        Guard g = guard(a, fire());
        g.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 2400));
        a.later(2, () -> g.setRemainingFireTicks(100));
        a.later(45, () -> {
            a.check(!MainHandMeal.isEating(g) && items(g, s -> PotionKinds.of(s) == PotionKind.FIRE_RESISTANCE) == 1, "no drink while resistant");
            a.finish();
        });
    }

    private static void combatOff(M3aArena a) {
        boolean before = GarrisonConfig.COMBAT_POTIONS.get();
        GarrisonConfig.COMBAT_POTIONS.set(false);
        a.onRelease(() -> GarrisonConfig.COMBAT_POTIONS.set(before));
        burning(a);
    }

    private static void replacesCombat(M3aArena a) {
        Guard g = guard(a, potion(Potions.STRENGTH), fire());
        for (int i = 0; i < 5; i++) zombie(a, g, 15, i * 2 - 4);
        a.later(30, () -> {
            a.check(MainHandMeal.isEating(g) && PotionKinds.of(g.getMainHandItem()) == PotionKind.STRENGTH, "first it drinks strength, hand " + g.getMainHandItem());
            g.setRemainingFireTicks(100);
        });
        a.later(45, () -> {
            a.check(drinking(g), "then fire resistance, hand " + g.getMainHandItem());
            a.check(items(g, it -> PotionKinds.of(it) == PotionKind.STRENGTH) == 1, "the strength potion is back in the pouch");
        });
        a.later(120, () -> {
            a.check(g.hasEffect(MobEffects.FIRE_RESISTANCE), "fire resistance active (the strength drink may be retried afterwards)");
            boolean strengthAgain = MainHandMeal.isEating(g) && PotionKinds.of(g.getMainHandItem()) == PotionKind.STRENGTH;
            a.check(strengthAgain || !MainHandMeal.isEating(g) && g.getMainHandItem().is(Items.IRON_SWORD), "sword back or strength retried, has " + g.getMainHandItem());
            a.finish();
        });
    }

    /** Finding for the report: a burning guard with no target and no bottle starts no retreat. */
    private static void noRetreat(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard g = a.guard(a.ground(0, 0), HelpingGameTests.duty(a, s, GuardRole.HOME), false);
        g.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200.0);
        g.setHealth(100.0F);
        keepBurning(a, g, 100, 60);
        a.later(60, () -> {
            a.check(!RetreatState.isRetreating(g), "a burning guard without a target does not retreat");
            a.finish();
        });
    }
}
