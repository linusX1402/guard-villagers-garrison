package io.github.linusx1402.garrison.gametest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.enchant.BraceEvents;
import io.github.linusx1402.garrison.enchant.ConcussiveGuardEvents;
import io.github.linusx1402.garrison.enchant.CrossbowEnchantEvents;
import io.github.linusx1402.garrison.enchant.EnchantConfig;
import io.github.linusx1402.garrison.registry.ModEnchantments;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/** Combat enchantments: Forceful, Heavy Draw, Armour Piercing, Concussive Guard (and the Stunned effect), Brace. */
// Dedicated-server dist only, like the other game tests.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class EnchantCombatGameTests {
    private static final double EPS = 1.0E-3;

    private EnchantCombatGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "enchant_forceful_velocity", 40, EnchantCombatGameTests::forcefulVelocity);
        register(event, "enchant_heavy_draw_damage_and_reload", 40, EnchantCombatGameTests::heavyDraw);
        register(event, "enchant_heavy_draw_removes_crit", 40, EnchantCombatGameTests::heavyDrawRemovesCrit);
        register(event, "enchant_heavy_draw_forceful_kills_pillager", 7000, helper -> inArena(helper, area -> heavyDrawForcefulKillsPillager(helper, area)));
        register(event, "enchant_armour_piercing", 7000, helper -> inArena(helper, area -> armourPiercing(helper, area)));
        register(event, "enchant_concussive_triggers", 7000, helper -> inArena(helper, area -> concussiveTriggers(helper, area)));
        register(event, "enchant_concussive_ignores_projectiles", 7000, helper -> inArena(helper, area -> concussiveIgnoresProjectiles(helper, area)));
        register(event, "enchant_stunned_blocks_melee", 40, EnchantCombatGameTests::stunnedBlocksMelee);
        register(event, "enchant_brace_bonus", 7000, helper -> inArena(helper, area -> braceBonus(helper, area)));
    }

    private static void register(RegisterGameTestsEvent event, String name, int ticks,
            java.util.function.Consumer<GameTestHelper> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(event.registerEnvironment(id), Identifier.withDefaultNamespace("empty"), ticks, 1, true), body));
    }

    // ---- helpers ----

    private static ItemStack enchanted(GameTestHelper helper, Item item, ResourceKey<Enchantment> key, int level) {
        ItemStack stack = new ItemStack(item);
        stack.enchant(ModEnchantments.holder(helper.getLevel().registryAccess(), key).orElseThrow(), level);
        return stack;
    }

    /** A husk (never burns) without random gear, at a position relative to the test. */
    private static Husk husk(GameTestHelper helper, Vec3 pos, boolean noAi) {
        Husk husk = EntityTypes.HUSK.create(helper.getLevel(), EntitySpawnReason.COMMAND);
        helper.assertTrue(husk != null, "husk did not spawn");
        husk.snapTo(pos);
        husk.setNoAi(noAi);
        husk.setSilent(true);
        husk.setPersistenceRequired();
        helper.getLevel().addFreshEntity(husk);
        return husk;
    }

    private static Husk husk(GameTestHelper helper, double x, double y, double z, boolean noAi) {
        return husk(helper, helper.absoluteVec(new Vec3(x, y, z)), noAi);
    }

    private static Husk husk(GameTestHelper helper, TickingArea area, double x, double z, boolean noAi) {
        return husk(helper, arenaPos(area, x, 0, z), noAi);
    }

    private static Arrow arrowFrom(GameTestHelper helper, LivingEntity owner, ItemStack weapon) {
        return new Arrow(helper.getLevel(), owner, new ItemStack(Items.ARROW), weapon);
    }

    /**
     * Pending jobs of each arena test; a job returns true when it is done. They run from one per-tick hook registered at the
     * test's start: scheduling with runAfterDelay from inside a scheduled callback can corrupt the map the game is iterating.
     */
    private static final Map<GameTestHelper, List<BooleanSupplier>> JOBS = new IdentityHashMap<>();

    /**
     * Runs the test in its own force-loaded 9x9 arena. The normal test spot isn't reliably in an entity-ticking chunk, and
     * these tests need their entities to tick.
     */
    static void inArena(GameTestHelper helper, Consumer<TickingArea> body) {
        List<BooleanSupplier> jobs = new ArrayList<>();
        JOBS.put(helper, jobs);
        helper.onEachTick(() -> {
            for (BooleanSupplier job : List.copyOf(jobs)) if (job.getAsBoolean()) jobs.remove(job);
        });
        TickingArea area = new TickingArea(helper);
        when(helper, 6000, area::ready, () -> "arena chunks do not tick", () -> {
            area.floor();
            for (int x = -4; x <= 4; x++)
                for (int z = -4; z <= 4; z++)
                    for (int y = 0; y <= 3; y++) area.level.removeBlock(area.at(x, z).above(y), false);
            body.accept(area);
        });
    }

    /** Arena position; x and z run from 0 to 9, y 0 is the floor. */
    static Vec3 arenaPos(TickingArea area, double x, double y, double z) {
        return Vec3.atLowerCornerOf(area.centre).add(x - 4, y, z - 4);
    }

    /**
     * Runs the body on the first tick the condition holds. Test entities can start ticking several ticks after they
     * spawn, so anything that depends on them ticking must wait for the state instead of a fixed tick.
     */
    static void when(GameTestHelper helper, int maxTicks, BooleanSupplier ready, Supplier<String> state, Runnable body) {
        long deadline = helper.getTick() + maxTicks;
        JOBS.get(helper).add(() -> {
            if (ready.getAsBoolean()) {
                body.run();
                return true;
            }
            helper.assertTrue(helper.getTick() < deadline, "setup never became ready: " + state.get());
            return false;
        });
    }

    /** Runs the body the given number of ticks from now. */
    static void after(GameTestHelper helper, int ticks, Runnable body) {
        long due = helper.getTick() + ticks;
        when(helper, ticks + 1, () -> helper.getTick() >= due, () -> "tick " + helper.getTick(), body);
    }

    /** Runs the body once every given entity has ticked that many more times. */
    static void afterTicks(GameTestHelper helper, int ticks, Runnable body, Entity... entities) {
        int[] start = Arrays.stream(entities).mapToInt(e -> e.tickCount).toArray();
        when(helper, 100, () -> IntStream.range(0, entities.length).allMatch(i -> entities[i].tickCount >= start[i] + ticks),
                () -> "entities ticked " + Arrays.stream(entities).map(e -> String.valueOf(e.tickCount)).toList(), body);
    }

    private static void near(GameTestHelper helper, double actual, double expected, double tol, String what) {
        helper.assertTrue(Math.abs(actual - expected) <= tol, what + ": expected " + expected + " but was " + actual);
    }

    private static double horizontalDistance(LivingEntity a, LivingEntity b) {
        return Math.hypot(a.getX() - b.getX(), a.getZ() - b.getZ());
    }

    // ---- crossbow ----

    private static void forcefulVelocity(GameTestHelper helper) {
        Husk owner = husk(helper, 1.5, 2, 1.5, true);
        double base = 3.0;
        ItemStack forceful = enchanted(helper, Items.CROSSBOW, ModEnchantments.FORCEFUL, 3);

        Arrow boosted = arrowFrom(helper, owner, forceful);
        boosted.snapTo(helper.absoluteVec(new Vec3(1.5, 3, 1.5)));
        boosted.setDeltaMovement(base, 0, 0);
        helper.assertTrue(helper.getLevel().addFreshEntity(boosted), "arrow was not added");
        near(helper, boosted.getDeltaMovement().length(), base * CrossbowEnchantEvents.forcefulFactor(3), EPS,
                "Forceful III arrow speed");

        // Joining the level a second time with the same saved tags must not boost again.
        double once = boosted.getDeltaMovement().length();
        boosted.setDeltaMovement(base, 0, 0);
        NeoForge.EVENT_BUS.post(new EntityJoinLevelEvent(boosted, helper.getLevel()));
        near(helper, boosted.getDeltaMovement().length(), base, EPS, "re-joined arrow speed (no second boost)");
        helper.assertTrue(once > base, "first join did not boost the arrow");

        Arrow plain = arrowFrom(helper, owner, new ItemStack(Items.CROSSBOW));
        plain.snapTo(helper.absoluteVec(new Vec3(1.5, 3, 1.5)));
        plain.setDeltaMovement(base, 0, 0);
        helper.getLevel().addFreshEntity(plain);
        near(helper, plain.getDeltaMovement().length(), base, EPS, "plain crossbow arrow speed");
        helper.succeed();
    }

    private static void heavyDraw(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Husk owner = husk(helper, 1.5, 2, 1.5, true);
        Husk target = husk(helper, 3.5, 2, 1.5, true);
        ItemStack hd3 = enchanted(helper, Items.CROSSBOW, ModEnchantments.HEAVY_DRAW, 3);
        ItemStack hd1 = enchanted(helper, Items.CROSSBOW, ModEnchantments.HEAVY_DRAW, 1);
        ItemStack plain = new ItemStack(Items.CROSSBOW);

        DamageSource src3 = level.damageSources().arrow(arrowFrom(helper, owner, hd3), owner);
        DamageSource src1 = level.damageSources().arrow(arrowFrom(helper, owner, hd1), owner);
        near(helper, EnchantmentHelper.modifyDamage(level, hd3, target, src3, 10f), 25, 0.01, "Heavy Draw III damage");
        near(helper, EnchantmentHelper.modifyDamage(level, hd1, target, src1, 10f), 15, 0.01, "Heavy Draw I damage");

        int plainTicks = CrossbowItem.getChargeDuration(plain, owner);
        int hdTicks = CrossbowItem.getChargeDuration(hd3, owner);
        helper.assertTrue(Math.abs(hdTicks - 1.3 * plainTicks) <= 1.0,
                "Heavy Draw III charge duration " + hdTicks + " should be 1.3 x " + plainTicks);
        helper.succeed();
    }

    /** Player crossbow arrows carry the crit flag before they join the level; only Heavy Draw takes it away. */
    private static void heavyDrawRemovesCrit(GameTestHelper helper) {
        Husk owner = husk(helper, 1.5, 2, 1.5, true);
        ItemStack both = enchanted(helper, Items.CROSSBOW, ModEnchantments.HEAVY_DRAW, 3);
        both.enchant(ModEnchantments.holder(helper.getLevel().registryAccess(), ModEnchantments.FORCEFUL).orElseThrow(), 3);

        critAfterJoin(helper, owner, enchanted(helper, Items.CROSSBOW, ModEnchantments.HEAVY_DRAW, 1), false, "Heavy Draw I");
        critAfterJoin(helper, owner, both, false, "Heavy Draw III + Forceful III");
        critAfterJoin(helper, owner, new ItemStack(Items.CROSSBOW), true, "plain");
        critAfterJoin(helper, owner, enchanted(helper, Items.CROSSBOW, ModEnchantments.FORCEFUL, 3), true, "Forceful III");
        helper.succeed();
    }

    private static void critAfterJoin(GameTestHelper helper, LivingEntity owner, ItemStack weapon, boolean expected, String what) {
        Arrow arrow = arrowFrom(helper, owner, weapon);
        arrow.snapTo(helper.absoluteVec(new Vec3(1.5, 3, 1.5)));
        arrow.setDeltaMovement(3, 0, 0);
        arrow.setCritArrow(true);
        helper.assertTrue(helper.getLevel().addFreshEntity(arrow), what + " arrow was not added");
        helper.assertTrue(arrow.isCritArrow() == expected, what + " crossbow arrow: crit flag should be " + expected);
    }

    /** The full build must kill a pillager with one player shot: 3.15 speed x 1.6 x 2 base damage x 2.5 = 25.2, rounded up. */
    private static void heavyDrawForcefulKillsPillager(GameTestHelper helper, TickingArea area) {
        ItemStack weapon = enchanted(helper, Items.CROSSBOW, ModEnchantments.HEAVY_DRAW, 3);
        weapon.enchant(ModEnchantments.holder(helper.getLevel().registryAccess(), ModEnchantments.FORCEFUL).orElseThrow(), 3);
        Husk owner = husk(helper, area, 1.5, 0.5, true);
        Pillager pillager = EntityTypes.PILLAGER.create(helper.getLevel(), EntitySpawnReason.COMMAND);
        helper.assertTrue(pillager != null, "pillager did not spawn");
        pillager.snapTo(arenaPos(area, 1.5, 0, 5.5));
        pillager.setNoAi(true);
        pillager.setSilent(true);
        pillager.setPersistenceRequired();
        helper.getLevel().addFreshEntity(pillager);

        afterTicks(helper, 2, () -> {
            near(helper, pillager.getHealth(), 24, EPS, "pillager health before the shot");
            Arrow arrow = arrowFrom(helper, owner, weapon);
            arrow.snapTo(arenaPos(area, 1.5, 1.2, 2.5));
            arrow.setDeltaMovement(0, 0, 3.15);
            arrow.setCritArrow(true);
            helper.assertTrue(helper.getLevel().addFreshEntity(arrow), "arrow was not added");
            double speed = arrow.getDeltaMovement().length();
            when(helper, 100, () -> pillager.getHealth() < 24, () -> "the arrow never hit, it is at " + arrow.position(), () -> {
                helper.assertTrue(pillager.isDeadOrDying(), "pillager survived with " + pillager.getHealth()
                        + " health, arrow speed was " + speed);
                area.release();
                helper.succeed();
            });
        }, pillager);
    }

    private static Husk armoured(GameTestHelper helper, TickingArea area, double x) {
        Husk husk = husk(helper, area, x, 1.5, true);
        husk.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        husk.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        husk.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
        husk.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
        return husk;
    }

    private static void armourPiercing(GameTestHelper helper, TickingArea area) {
        ServerLevel level = helper.getLevel();
        double per = EnchantConfig.ARMOUR_PIERCING_PER_LEVEL.get();
        near(helper, CrossbowEnchantEvents.armourAfterPiercing(10, 3), Math.max(0, 10 - 3 * per), EPS, "10 armour vs AP III");
        near(helper, CrossbowEnchantEvents.armourAfterPiercing(4, 3), Math.max(0, 4 - 3 * per), EPS, "4 armour vs AP III");
        near(helper, CrossbowEnchantEvents.armourAfterPiercing(4, 0), 4, EPS, "4 armour vs no AP");

        Husk owner = husk(helper, area, 1.5, 4.5, true);
        Husk apVictim = armoured(helper, area, 1.5);
        Husk plainVictim = armoured(helper, area, 3.5);
        // Armour from equipment only counts once the victims have ticked.
        afterTicks(helper, 2, () -> {
            float armour = apVictim.getArmorValue();
            float toughness = (float) apVictim.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
            helper.assertTrue(armour > 3 * per, "victim armour too low for the test: " + armour);

            ItemStack ap3 = enchanted(helper, Items.CROSSBOW, ModEnchantments.ARMOUR_PIERCING, 3);
            DamageSource apSource = level.damageSources().arrow(arrowFrom(helper, owner, ap3), owner);
            DamageSource plainSource = level.damageSources().arrow(arrowFrom(helper, owner, new ItemStack(Items.CROSSBOW)), owner);
            float dmg = 10f;

            float apBefore = apVictim.getHealth();
            float plainBefore = plainVictim.getHealth();
            apVictim.hurtServer(level, apSource, dmg);
            plainVictim.hurtServer(level, plainSource, dmg);
            float apLoss = apBefore - apVictim.getHealth();
            float plainLoss = plainBefore - plainVictim.getHealth();

            float expectedPlain = CombatRules.getDamageAfterAbsorb(plainVictim, dmg, plainSource, armour, toughness);
            float expectedAp = CombatRules.getDamageAfterAbsorb(apVictim, dmg, apSource,
                    CrossbowEnchantEvents.armourAfterPiercing(armour, 3), toughness);
            helper.assertTrue(apLoss > plainLoss, "AP victim lost " + apLoss + ", plain victim " + plainLoss);
            near(helper, plainLoss, expectedPlain, 0.01, "plain victim health loss");
            near(helper, apLoss, expectedAp, 0.01, "Armour Piercing III victim health loss");
            area.release();
            helper.succeed();
        }, apVictim, plainVictim);
    }

    // ---- shield and stun ----

    private static Husk blockerWith(GameTestHelper helper, TickingArea area, double x, double z, ItemStack shield) {
        Husk blocker = husk(helper, area, x, z, true);
        blocker.setItemInHand(InteractionHand.OFF_HAND, shield);
        blocker.startUsingItem(InteractionHand.OFF_HAND);
        return blocker;
    }

    private static int blockDelay(ItemStack shield) {
        BlocksAttacks ba = shield.get(net.minecraft.core.component.DataComponents.BLOCKS_ATTACKS);
        return ba == null ? 0 : ba.blockDelayTicks();
    }

    private static void concussiveTriggers(GameTestHelper helper, TickingArea area) {
        ServerLevel level = helper.getLevel();
        ItemStack shield = enchanted(helper, Items.SHIELD, ModEnchantments.CONCUSSIVE_GUARD, 3);
        Husk blocker = blockerWith(helper, area, 1.5, 1.5, shield);
        Husk blocker2 = blockerWith(helper, area, 5.5, 1.5, enchanted(helper, Items.SHIELD, ModEnchantments.CONCUSSIVE_GUARD, 3));
        Husk attacker = husk(helper, area, 1.5, 3.5, false);
        Husk attacker2 = husk(helper, area, 5.5, 3.5, false);
        int stunTicks = EnchantConfig.CONCUSSIVE_STUN_TICKS_BASE.get() + 2 * EnchantConfig.CONCUSSIVE_STUN_TICKS_PER_LEVEL.get();

        afterTicks(helper, blockDelay(shield) + 2, () -> {
            helper.assertTrue(blocker.isUsingItem(), "blocker is not using the shield");
            // Roll too high and an unenchanted shield never fire.
            helper.assertTrue(!ConcussiveGuardEvents.trigger(level, blocker, attacker, shield, 0.999f), "roll 0.999 fired");
            helper.assertTrue(!ConcussiveGuardEvents.trigger(level, blocker, attacker, new ItemStack(Items.SHIELD), 0f),
                    "plain shield fired");
            helper.assertTrue(!attacker.hasEffect(ModEnchantments.STUNNED), "attacker stunned without a trigger");

            double distance = horizontalDistance(blocker, attacker);
            helper.assertTrue(ConcussiveGuardEvents.trigger(level, blocker, attacker, shield, 0f), "trigger did not fire");
            MobEffectInstance stun = attacker.getEffect(ModEnchantments.STUNNED);
            helper.assertTrue(stun != null, "attacker has no STUNNED effect");
            helper.assertTrue(stun.getDuration() == stunTicks, "stun duration " + stun.getDuration() + " != " + stunTicks);
            helper.assertTrue(!blocker.isUsingItem(), "blocker still uses the shield");

            // Cooldown: the same blocker cannot trigger on another attacker at once.
            helper.assertTrue(!ConcussiveGuardEvents.trigger(level, blocker, attacker2, shield, 0f),
                    "blocker triggered again during its cooldown");
            // Immunity: another blocker cannot stun the same attacker straight away.
            helper.assertTrue(!ConcussiveGuardEvents.trigger(level, blocker2, attacker, blocker2.getOffhandItem(), 0f),
                    "attacker was stunned again during its immunity window");

            // The stun must not swallow the knockback: the attacker keeps moving away from the blocker.
            double[] last = {distance};
            for (int k = 1; k <= 8; k++) {
                final int tick = k;
                after(helper, k, () -> {
                    double d = horizontalDistance(blocker, attacker);
                    helper.assertTrue(attacker.hasEffect(ModEnchantments.STUNNED), "stun ended early at tick " + tick);
                    helper.assertTrue(d >= last[0] - 0.01, "attacker moved back toward the blocker at tick " + tick
                            + " (" + last[0] + " -> " + d + ")");
                    last[0] = d;
                    if (tick == 8) {
                        helper.assertTrue(d > distance + 0.3, "attacker was not knocked back: " + distance + " -> " + d);
                        area.release();
                        helper.succeed();
                    }
                });
            }
        }, blocker, blocker2, attacker, attacker2);
    }

    private static void concussiveIgnoresProjectiles(GameTestHelper helper, TickingArea area) {
        ServerLevel level = helper.getLevel();
        ItemStack shield = enchanted(helper, Items.SHIELD, ModEnchantments.CONCUSSIVE_GUARD, 3);
        // Faces +z (yaw 0), shooter and arrow in front of it.
        Husk blocker = blockerWith(helper, area, 1.5, 1.5, shield);
        blocker.setYRot(0);
        blocker.setYHeadRot(0);
        blocker.setYBodyRot(0);
        Husk shooter = husk(helper, area, 1.5, 5.5, true);
        Arrow arrow = arrowFrom(helper, shooter, new ItemStack(Items.CROSSBOW));
        arrow.snapTo(arenaPos(area, 1.5, 1, 4.5));
        DamageSource source = level.damageSources().arrow(arrow, shooter);

        afterTicks(helper, blockDelay(shield) + 2, () -> {
            helper.assertTrue(blocker.isBlocking(), "blocker is not blocking yet");
            float before = blocker.getHealth();
            blocker.hurtServer(level, source, 4f);
            helper.assertTrue(blocker.getHealth() == before, "the arrow was not blocked (health " + before + " -> "
                    + blocker.getHealth() + ")");
            helper.assertTrue(!shooter.hasEffect(ModEnchantments.STUNNED), "shooter was stunned by a blocked arrow");
            helper.assertTrue(blocker.getData(ModEnchantments.CONCUSSIVE_COOLDOWN_UNTIL.get()) == 0L,
                    "Concussive Guard went on cooldown from a projectile");
            helper.assertTrue(blocker.isUsingItem(), "the shield was disabled by a blocked arrow");
            area.release();
            helper.succeed();
        }, blocker);
    }

    private static Mob villager(GameTestHelper helper, double x) {
        Mob villager = EntityTypes.VILLAGER.create(helper.getLevel(), EntitySpawnReason.COMMAND);
        helper.assertTrue(villager != null, "villager did not spawn");
        villager.snapTo(helper.absoluteVec(new Vec3(x, 2, 1.5)));
        villager.setNoAi(true);
        villager.setSilent(true);
        helper.getLevel().addFreshEntity(villager);
        return villager;
    }

    private static void stunnedBlocksMelee(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Husk attacker = husk(helper, 1.5, 2, 1.5, true);
        Mob control = villager(helper, 2.5);
        Mob victim = villager(helper, 3.5);

        double normalSpeed = attacker.getAttributeValue(Attributes.MOVEMENT_SPEED);
        helper.assertTrue(normalSpeed > 0, "husk has no movement speed");
        float before = control.getHealth();
        attacker.doHurtTarget(level, control);
        helper.assertTrue(control.getHealth() < before, "control: an unstunned husk should hurt the villager");

        attacker.addEffect(new MobEffectInstance(ModEnchantments.STUNNED, 40, 0, false, true, true));
        helper.assertTrue(attacker.getAttributeValue(Attributes.MOVEMENT_SPEED) == 0.0,
                "stunned movement speed is " + attacker.getAttributeValue(Attributes.MOVEMENT_SPEED));
        float stunnedBefore = victim.getHealth();
        attacker.doHurtTarget(level, victim);
        helper.assertTrue(victim.getHealth() == stunnedBefore, "a stunned husk dealt damage: " + stunnedBefore + " -> "
                + victim.getHealth());
        helper.succeed();
    }

    // ---- spear ----

    private static void braceBonus(GameTestHelper helper, TickingArea area) {
        double perLevel = EnchantConfig.BRACE_DAMAGE_PER_LEVEL.get();
        double step = EnchantConfig.BRACE_SPEED_STEP.get();
        double cap = EnchantConfig.BRACE_CAP_PER_LEVEL.get();
        double impaling = EnchantConfig.IMPALING_CHARGE_BONUS_PER_LEVEL.get();
        near(helper, BraceEvents.bonus(3, 0, 0.2), Math.min(cap * 3, perLevel * 3 * (0.2 / step)), 1e-4, "Brace III at 0.2 b/t");
        near(helper, BraceEvents.bonus(1, 0, 1.0), Math.min(cap, perLevel * (1.0 / step)), 1e-4, "Brace I at 1.0 b/t (capped)");
        near(helper, BraceEvents.bonus(2, 2, 0.1), Math.min(cap * 2, perLevel * 2 * (0.1 / step)) * (1 + 2 * impaling), 1e-4,
                "Brace II + Impaling Charge II at 0.1 b/t");
        helper.assertTrue(BraceEvents.bonus(3, 0, 0) == 0f, "zero closing speed gives a bonus");
        helper.assertTrue(BraceEvents.bonus(3, 2, -0.5) == 0f, "negative closing speed gives a bonus");
        helper.assertTrue(BraceEvents.bonus(0, 3, 0.5) == 0f, "no Brace gives a bonus");

        ServerLevel level = helper.getLevel();
        Husk wielder = husk(helper, area, 1.5, 1.5, true);
        Husk braced = husk(helper, area, 0.5, 7.5, false);
        Husk plain = husk(helper, area, 2.5, 7.5, false);
        Husk fleeing = husk(helper, area, 4.5, 4.5, false);
        // Husks have natural armour; without it the losses are the plain damage numbers.
        for (Husk target : new Husk[] {braced, plain, fleeing}) target.getAttribute(Attributes.ARMOR).setBaseValue(0);
        ItemStack brace3 = enchanted(helper, Items.IRON_SPEAR, ModEnchantments.BRACE, 3);
        ItemStack plainSpear = new ItemStack(Items.IRON_SPEAR);
        float dmg = 6f;

        // Keep the targets running at the wielder for a few ticks so their known speed is up to date.
        for (int k = 1; k <= 100; k++) {
            after(helper, k, () -> {
                braced.setDeltaMovement(0, 0, -0.4);
                plain.setDeltaMovement(0, 0, -0.4);
                fleeing.setDeltaMovement(0, 0, 0.4);
            });
        }
        when(helper, 100, () -> BraceEvents.closingSpeed(wielder, braced) > 0.1 && BraceEvents.closingSpeed(wielder, plain) > 0.1
                        && BraceEvents.closingSpeed(wielder, fleeing) < 0,
                () -> "closing speed " + BraceEvents.closingSpeed(wielder, braced) + ", target at " + braced.position()
                        + " after " + braced.tickCount + " ticks", () -> {
            double closing = BraceEvents.closingSpeed(wielder, braced);
            helper.assertTrue(closing > 0, "braced target is not closing in (" + closing + ")");
            helper.assertTrue(BraceEvents.closingSpeed(wielder, fleeing) < 0, "fleeing target is not moving away");
            float expectedBonus = BraceEvents.bonus(3, 0, closing);
            helper.assertTrue(expectedBonus > 0, "no expected bonus at closing speed " + closing);

            float b0 = braced.getHealth(), p0 = plain.getHealth(), f0 = fleeing.getHealth();
            // A damage source reports the attacker's main hand item as the weapon.
            wielder.setItemInHand(InteractionHand.MAIN_HAND, brace3);
            braced.hurtServer(level, brace3.getDamageSource(wielder), dmg);
            fleeing.hurtServer(level, brace3.getDamageSource(wielder), dmg);
            wielder.setItemInHand(InteractionHand.MAIN_HAND, plainSpear);
            plain.hurtServer(level, plainSpear.getDamageSource(wielder), dmg);
            float braceLoss = b0 - braced.getHealth();
            float plainLoss = p0 - plain.getHealth();
            float fleeLoss = f0 - fleeing.getHealth();

            near(helper, plainLoss, dmg, 0.01, "plain spear damage");
            helper.assertTrue(braceLoss > plainLoss, "Brace III did no extra damage: " + braceLoss + " vs " + plainLoss);
            near(helper, braceLoss - plainLoss, expectedBonus, 0.05, "Brace bonus damage");
            near(helper, fleeLoss, dmg, 0.01, "Brace damage against a target moving away");
            area.release();
            helper.succeed();
        });
    }
}
