package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.MainHandMeal;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.rules.PotionKind;
import io.github.linusx1402.garrison.store.GuardStore;
import io.github.linusx1402.garrison.store.PotionKinds;
import java.util.function.Consumer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.Potions;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Combat potions: one drink before a serious fight, nothing lost or doubled, the guard fights again afterwards. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class CombatPotionGameTests {
    private static final int Z = -360_000;

    private CombatPotionGameTests() {}

    private record Case(String name, Consumer<M3aArena> body) {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        Case[] cases = {
                new Case("melee_drinks_strength_and_weapon_returns", CombatPotionGameTests::strength),
                new Case("four_zombies_no_drink", a -> none(a, 4, 15, potion(Potions.STRENGTH))),
                new Case("close_zombies_no_drink", a -> none(a, 5, 1.5, potion(Potions.STRENGTH))),
                new Case("five_zombies_drink", CombatPotionGameTests::fiveZombies),
                new Case("enemy_targeting_another_at_five_drinks", CombatPotionGameTests::otherTarget),
                new Case("bell_resistance_does_not_block", CombatPotionGameTests::bellResistance),
                new Case("interrupted_waits_before_redrink", CombatPotionGameTests::interruptedWaits),
                new Case("splash_never", a -> none(a, 5, 15, new ItemStack(Items.SPLASH_POTION))),
                new Case("ranged_drinks_swiftness_survives_target", CombatPotionGameTests::ranged),
                new Case("turtle_when_outnumbered", a -> turtle(a, 0, true)),
                new Case("no_turtle_when_covered", a -> turtle(a, 5, false)),
                new Case("effect_active_no_drink", CombatPotionGameTests::effectActive),
                new Case("second_drink_same_fight_none", CombatPotionGameTests::second),
                new Case("close_hit_returns_potion", CombatPotionGameTests::closeHit),
                new Case("config_off_no_drink", CombatPotionGameTests::configOff),
                new Case("retreating_no_drink", CombatPotionGameTests::retreating)};
        for (int i = 0; i < cases.length; i++) {
            M3aArena.register(event, "combat_potion_" + cases[i].name(), 300, -360_000 - 2_000 * i, Z, cases[i].body());
        }
    }

    private static ItemStack potion(net.minecraft.core.Holder<Potion> p) {
        return PotionContents.createItemStack(Items.POTION, p);
    }

    private static ItemStack sword() {
        return new ItemStack(Items.IRON_SWORD);
    }

    private static Guard guard(M3aArena a, ItemStack main, ItemStack... pouch) {
        Guard g = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        g.setItemSlot(EquipmentSlot.MAINHAND, main);
        for (int i = 0; i < pouch.length; i++) GuardStore.of(g).setItem(i, pouch[i]);
        return g;
    }

    private static Zombie zombie(M3aArena a, Guard g, double dx, double dz) {
        Zombie z = EntityTypes.ZOMBIE.create(a.level, EntitySpawnReason.COMMAND);
        z.setPos(g.getX() + dx, g.getY(), g.getZ() + dz);
        z.setNoAi(true);
        z.setPersistenceRequired();
        z.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(1000.0);
        z.setHealth(1000.0F); // the guard must not kill it before the check
        z.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        a.level.addFreshEntity(z);
        a.track(z);
        return z;
    }

    private static Zombie[] zombies(M3aArena a, Guard g, int n, double dist) {
        Zombie[] out = new Zombie[n];
        for (int i = 0; i < n; i++) out[i] = zombie(a, g, dist, i * 2 - (n - 1));
        return out;
    }

    private static boolean drinking(Guard g, PotionKind kind) {
        return MainHandMeal.isEating(g) && g.isUsingItem() && PotionKinds.of(g.getMainHandItem()) == kind;
    }

    private static int items(Guard g, java.util.function.Predicate<ItemStack> p) {
        int n = p.test(g.getMainHandItem()) ? g.getMainHandItem().getCount() : 0;
        for (int i = 0; i < GuardStore.SIZE; i++) if (p.test(GuardStore.of(g).getItem(i))) n += GuardStore.of(g).getItem(i).getCount();
        return n;
    }

    private static boolean kindOf(ItemStack s, PotionKind k) {
        return PotionKinds.of(s) == k;
    }

    private static void strength(M3aArena a) {
        Guard g = guard(a, sword(), potion(Potions.STRENGTH), potion(Potions.SWIFTNESS));
        zombies(a, g, 5, 15);
        a.later(30, () -> a.check(drinking(g, PotionKind.STRENGTH), "drinking strength, hand " + g.getMainHandItem() + " eating " + MainHandMeal.isEating(g)));
        a.later(120, () -> {
            a.check(!MainHandMeal.isEating(g) && g.getMainHandItem().is(Items.IRON_SWORD), "sword back, has " + g.getMainHandItem());
            a.check(g.hasEffect(MobEffects.STRENGTH), "strength active");
            a.check(items(g, s -> s.is(Items.GLASS_BOTTLE)) == 1, "one empty bottle in the pouch");
            a.check(items(g, s -> kindOf(s, PotionKind.STRENGTH)) == 0, "the strength potion is gone");
            a.check(items(g, s -> kindOf(s, PotionKind.SWIFTNESS)) == 1, "swiftness untouched");
            a.check(g.getTarget() != null, "takes a target again by itself");
            a.finish();
        });
    }

    private static void none(M3aArena a, int n, double dist, ItemStack p) {
        Guard g = guard(a, sword(), p.copy());
        if (dist < 3) g.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0.0); // stays next to them
        zombies(a, g, n, dist);
        a.later(60, () -> {
            a.check(!MainHandMeal.isEating(g) && g.getMainHandItem().is(Items.IRON_SWORD), "no drink");
            a.check(ItemStack.matches(GuardStore.of(g).getItem(0), p), "pouch untouched");
            a.finish();
        });
    }

    private static void ranged(M3aArena a) {
        Guard g = guard(a, new ItemStack(Items.BOW), potion(Potions.STRENGTH), potion(Potions.SWIFTNESS));
        g.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        Zombie[] zs = zombies(a, g, 5, 15);
        g.setTarget(zs[0]);
        a.later(30, () -> a.check(drinking(g, PotionKind.SWIFTNESS), "drinks swiftness although it had a bow target, hand " + g.getMainHandItem()));
        a.later(120, () -> {
            a.check(g.getMainHandItem().is(Items.BOW) && g.hasEffect(MobEffects.SPEED), "bow back, swiftness active (the drink was not cut short by the bow goal)");
            a.check(items(g, s -> kindOf(s, PotionKind.STRENGTH)) == 1, "strength never drunk");
            a.finish();
        });
    }

    private static void turtle(M3aArena a, int helpers, boolean drinks) {
        Guard g = guard(a, sword(), potion(Potions.TURTLE_MASTER));
        for (int i = 0; i < helpers; i++) a.guard(a.ground(2 + i, 3), GuardDuty.UNASSIGNED, true);
        zombies(a, g, 5, 15);
        a.later(30, () -> {
            a.check(drinking(g, PotionKind.TURTLE_MASTER) == drinks, "turtle master drunk: " + drinks + ", hand " + g.getMainHandItem());
            a.finish();
        });
    }

    private static void effectActive(M3aArena a) {
        Guard g = guard(a, sword(), potion(Potions.SWIFTNESS));
        g.addEffect(new net.minecraft.world.effect.MobEffectInstance(MobEffects.STRENGTH, 2400));
        zombies(a, g, 5, 15);
        a.later(60, () -> {
            a.check(!MainHandMeal.isEating(g) && items(g, s -> kindOf(s, PotionKind.SWIFTNESS)) == 1, "no drink while strength is active");
            a.finish();
        });
    }

    private static void second(M3aArena a) {
        Guard g = guard(a, sword(), potion(Potions.STRENGTH), potion(Potions.SWIFTNESS));
        zombies(a, g, 5, 15);
        a.later(30, () -> a.check(drinking(g, PotionKind.STRENGTH), "first drink"));
        a.later(100, () -> g.removeEffect(MobEffects.STRENGTH));
        a.later(160, () -> {
            a.check(!MainHandMeal.isEating(g) && items(g, s -> kindOf(s, PotionKind.SWIFTNESS)) == 1, "no second drink in the same fight");
            a.finish();
        });
    }

    private static void closeHit(M3aArena a) {
        Guard g = guard(a, sword(), potion(Potions.STRENGTH));
        zombies(a, g, 5, 15);
        whenDrinking(a, g, PotionKind.STRENGTH, 40, () -> {
            a.check(drinking(g, PotionKind.STRENGTH), "drinking before the hit");
            Zombie close = zombie(a, g, 2, 0);
            g.hurtServer(a.level, a.level.damageSources().mobAttack(close), 1.0F);
            a.later(4, () -> {
                a.check(!MainHandMeal.isEating(g) && !g.isUsingItem(), "the hit ended the drink");
                a.check(g.getMainHandItem().is(Items.IRON_SWORD), "weapon back, has " + g.getMainHandItem());
                a.check(items(g, s -> kindOf(s, PotionKind.STRENGTH)) == 1, "the full potion is back in the pouch");
                a.finish();
            });
        });
    }

    private static void configOff(M3aArena a) {
        boolean before = GarrisonConfig.COMBAT_POTIONS.get();
        GarrisonConfig.COMBAT_POTIONS.set(false);
        a.onRelease(() -> GarrisonConfig.COMBAT_POTIONS.set(before));
        none(a, 5, 15, potion(Potions.STRENGTH));
    }

    private static void retreating(M3aArena a) {
        Guard g = guard(a, sword(), potion(Potions.STRENGTH));
        g.setHealth(2.0F);
        zombies(a, g, 5, 15);
        // Every tick: whether the potion check or the start of the retreat comes first depends on the entity id.
        for (int t = 1; t <= 40; t++) a.later(t, () -> a.check(!drinking(g, PotionKind.STRENGTH), "a badly hurt guard drinks no combat potion"));
        a.later(41, a::finish);
    }

    private static void fiveZombies(M3aArena a) {
        Guard g = guard(a, sword(), potion(Potions.STRENGTH));
        zombies(a, g, 5, 15);
        whenDrinking(a, g, PotionKind.STRENGTH, 60, a::finish);
    }

    /** Five zombies about 5.5 blocks away that target something else (a third zombie) no longer keep a melee guard from drinking. */
    private static void otherTarget(M3aArena a) {
        Guard g = guard(a, sword(), potion(Potions.STRENGTH));
        Zombie[] zs = zombies(a, g, 5, 5.5);
        Zombie other = zombie(a, g, -10, 0);
        for (Zombie z : zs) z.setTarget(other);
        whenDrinking(a, g, PotionKind.STRENGTH, 60, a::finish);
    }

    /** The village bell's plain Resistance I is not Turtle Master: strength is still drunk. */
    private static void bellResistance(M3aArena a) {
        Guard g = guard(a, sword(), potion(Potions.STRENGTH));
        g.addEffect(new net.minecraft.world.effect.MobEffectInstance(MobEffects.RESISTANCE, 2400));
        zombies(a, g, 5, 15);
        whenDrinking(a, g, PotionKind.STRENGTH, 60, a::finish);
    }

    /** After an interrupted drink the guard does not start again for 100 ticks, then drinks the potion that came back. */
    private static void interruptedWaits(M3aArena a) {
        Guard g = guard(a, sword(), potion(Potions.STRENGTH));
        zombies(a, g, 5, 15);
        whenDrinking(a, g, PotionKind.STRENGTH, 40, () -> {
            Zombie close = zombie(a, g, 2, 0);
            g.hurtServer(a.level, a.level.damageSources().mobAttack(close), 1.0F);
            a.later(4, close::discard);
            a.later(70, () -> a.check(!MainHandMeal.isEating(g) && !g.hasEffect(MobEffects.STRENGTH), "no new drink 70 ticks after the interruption"));
            a.later(110, () -> whenDrinking(a, g, PotionKind.STRENGTH, 60, a::finish));
        });
    }

    /** Runs {@code then} in the first tick the guard drinks {@code kind}; fails after {@code limit} ticks. */
    private static void whenDrinking(M3aArena a, Guard g, PotionKind kind, int limit, Runnable then) {
        a.later(1, () -> {
            if (drinking(g, kind)) then.run();
            else {
                a.check(limit > 0, "the guard never started drinking " + kind);
                whenDrinking(a, g, kind, limit - 1, then);
            }
        });
    }
}
