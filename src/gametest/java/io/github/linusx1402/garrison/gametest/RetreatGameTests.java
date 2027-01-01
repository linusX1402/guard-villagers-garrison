package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.network.SnapshotFactory;
import io.github.linusx1402.garrison.menu.GuardMenu;
import io.github.linusx1402.garrison.registry.ModAttachments;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.server.level.ServerPlayer;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.ai.HelpCall;
import io.github.linusx1402.garrison.ai.Helping;
import io.github.linusx1402.garrison.ai.MainHandMeal;
import io.github.linusx1402.garrison.ai.RetreatGoal;
import io.github.linusx1402.garrison.ai.RetreatState;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.rules.RetreatRules;
import io.github.linusx1402.garrison.settlement.Memberships;
import io.github.linusx1402.garrison.store.GuardStore;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Hurt guards retreat (feature/guard-retreat, m4-core): start, refuges, cornered, rest, give-up and what must not stick. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class RetreatGameTests {
    private static final int Z = -500_000;

    private RetreatGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        reg(event, "retreat_starts_below_30_drops_target", 60, RetreatGameTests::starts);
        reg(event, "retreat_not_above_threshold", 80, RetreatGameTests::notAbove);
        reg(event, "retreat_post_guard_stays_and_fights", 100, RetreatGameTests::postGuard);
        reg(event, "retreat_runs_to_cleric_before_bell", 160, RetreatGameTests::clericBeforeBell);
        reg(event, "retreat_bell_without_cleric", 160, RetreatGameTests::bellOnly);
        reg(event, "retreat_healthy_guard_as_refuge", 160, RetreatGameTests::guardRefuge);
        reg(event, "retreat_refuge_behind_enemy_skipped", 160, RetreatGameTests::behindEnemy);
        reg(event, "retreat_no_refuge_backs_away", 120, RetreatGameTests::backsAway);
        reg(event, "retreat_cornered_fights_that_enemy_only", 220, RetreatGameTests::cornered);
        reg(event, "retreat_no_new_target_while_retreating", 100, RetreatGameTests::noNewTarget);
        reg(event, "retreat_rest_eats_and_returns_at_70", 420, RetreatGameTests::restEats);
        reg(event, "retreat_rest_burning_drinks_fire_resistance", 420, RetreatGameTests::restBurning);
        reg(event, "retreat_gives_up_after_timeout_and_fights", 260, RetreatGameTests::givesUp);
        reg(event, "retreat_disabled_in_config", 80, RetreatGameTests::disabled);
        reg(event, "retreat_does_not_answer_help", 100, RetreatGameTests::noHelp);
        reg(event, "retreat_leaves_refuge_when_enemy_comes", 200, RetreatGameTests::leavesRefuge);
        reg(event, "retreat_reaches_refuge_40_blocks_away", 400, RetreatGameTests::farRefuge);
        reg(event, "retreat_open_screen_does_not_freeze", 120, RetreatGameTests::openScreen);
        reg(event, "retreat_cornered_with_offhand_food_hits_enemy", 300, RetreatGameTests::corneredWithFood);
        reg(event, "retreat_duty_resumes_afterwards", 300, RetreatGameTests::dutyResumes);
        reg(event, "retreat_keeps_running_while_hunted_behind_friends", 400, RetreatGameTests::huntedKeepsRunning);
        reg(event, "retreat_rests_behind_friends_when_enemy_switches_target", 300, RetreatGameTests::huntedEnds);
        reg(event, "retreat_hunted_guard_stays_within_leash_of_its_zone", 440, RetreatGameTests::huntedStaysNearHome);
        reg(event, "retreat_hunted_by_zombie_that_targets_a_friend_keeps_running", 400, RetreatGameTests::huntedByZombieThatTargetsAFriend);
        reg(event, "retreat_rests_next_to_a_calm_enderman", 400, a -> withRoom(a, () -> restsNextToACalmEnderman(a)));
        reg(event, "retreat_hunted_by_skeleton_far_away_keeps_running", 400, RetreatGameTests::huntedBySkeletonFarAway);
        reg(event, "retreat_eats_soon_and_runs_again_soon", 500, RetreatGameTests::eatsSoonAndRunsAgainSoon);
        reg(event, "retreat_no_flicker_while_enemy_switches_target", 400, RetreatGameTests::noFlickerWhileTheEnemySwitchesTarget);
        reg(event, "retreat_walk_back_avoids_enemies", 480, RetreatGameTests::walkBackAvoids);
    }

    private static int slot;

    private static void reg(RegisterGameTestsEvent event, String name, int ticks, Consumer<M3aArena> body) {
        M3aArena.register(event, name, ticks, -2_000 * slot++, Z, body);
    }

    private static Guard hurtGuard(M3aArena a, Settlement s, int x, float fraction) {
        Guard guard = a.guard(a.ground(x, 0), HelpingGameTests.duty(a, s, GuardRole.HOME), false);
        guard.setHealth(guard.getMaxHealth() * fraction);
        return guard;
    }

    /** A zombie that does nothing but stand there; it targets {@code at}, which makes it a threat for the guard. */
    private static Zombie foe(M3aArena a, int x, int z, Guard at) {
        Zombie zombie = HelpingGameTests.zombie(a, x, z);
        zombie.setTarget(at);
        return zombie;
    }

    private static Villager cleric(M3aArena a, int x) {
        Villager v = EntityTypes.VILLAGER.create(a.level, EntitySpawnReason.COMMAND);
        BlockPos p = a.ground(x, 0);
        v.setPos(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
        v.setVillagerData(v.getVillagerData().withProfession(a.level.registryAccess(), VillagerProfession.CLERIC));
        v.setNoAi(true);
        v.setPersistenceRequired();
        a.level.addFreshEntity(v);
        a.track(v);
        return v;
    }

    private static void bell(M3aArena a, int x) {
        BlockPos p = a.ground(x, 0);
        a.level.setBlock(p, Blocks.BELL.defaultBlockState(), 3);
        a.onRelease(() -> a.level.setBlock(p, Blocks.AIR.defaultBlockState(), 3));
    }

    private static void fight(Guard guard, Zombie zombie) {
        guard.setTarget(zombie);
    }

    private static void starts(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = hurtGuard(a, s, 0, 0.2F);
        Zombie zombie = foe(a, 6, 0, guard);
        a.later(2, () -> fight(guard, zombie));
        a.later(20, () -> {
            a.check(RetreatState.isRetreating(guard), "the guard at 25% retreats");
            a.check(guard.getTarget() == null, "its target is dropped");
            a.check(RetreatState.of(guard).starts() == 1, "one start");
            a.check(RetreatState.phase(guard) != null, "it has a phase");
            a.finish();
        });
    }

    private static void notAbove(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = hurtGuard(a, s, 0, 0.4F);
        Zombie zombie = foe(a, 6, 0, guard);
        a.later(2, () -> fight(guard, zombie));
        a.later(40, () -> {
            a.check(!RetreatState.isRetreating(guard), "40% health does not retreat");
            a.check(RetreatState.of(guard).starts() == 0, "never started");
            a.finish();
        });
    }

    private static void postGuard(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Territory t = Territory.create(UUID.randomUUID(), "Test", s.id())
                .withPosts(List.of(new Post(UUID.randomUUID(), a.ground(0, 0))));
        a.data().putTerritory(t);
        a.onRelease(() -> a.data().removeTerritory(t.id()));
        GuardDuty duty = Memberships.joined(GuardDuty.UNASSIGNED.withRole(GuardRole.POST).withTerritoryId(Optional.of(t.id()))
                .withPostId(t.posts().stream().findFirst().map(Post::id)), s.id(), 0L);
        Guard guard = a.guard(a.ground(0, 0), duty, false);
        guard.setHealth(guard.getMaxHealth() * 0.2F);
        Zombie zombie = foe(a, 3, 0, guard);
        a.later(2, () -> fight(guard, zombie));
        a.later(50, () -> {
            a.check(!RetreatState.isRetreating(guard), "a posted guard does not retreat");
            a.check(guard.getTarget() == zombie, "it keeps fighting");
            a.finish();
        });
    }

    private static void refugeTest(M3aArena a, Consumer<Settlement> setup, int expectedGroup, int zombieX, String what) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = hurtGuard(a, s, 0, 0.2F);
        setup.accept(s);
        Zombie zombie = foe(a, zombieX, 0, guard);
        a.later(2, () -> fight(guard, zombie));
        a.later(120, () -> {
            a.check(RetreatState.isRetreating(guard), "still retreating");
            a.check(RetreatState.of(guard).refugeGroup() == expectedGroup, what + ", refuge group " + RetreatState.of(guard).refugeGroup());
            a.check(guard.getTarget() == null, "no target on the way");
            a.finish();
        });
    }

    private static void clericBeforeBell(M3aArena a) {
        refugeTest(a, s -> {
            bell(a, -4);
            cleric(a, -12);
        }, RetreatRules.CLERIC, 8, "the cleric comes before the nearer bell");
    }

    private static void bellOnly(M3aArena a) {
        refugeTest(a, s -> bell(a, -10), RetreatRules.BELL, 8, "the bell is the refuge");
    }

    private static void guardRefuge(M3aArena a) {
        refugeTest(a, s -> a.guard(a.ground(-10, 0), HelpingGameTests.duty(a, s, GuardRole.HOME), false), RetreatRules.GUARD, 8, "a healthy guard is the refuge");
    }

    private static void behindEnemy(M3aArena a) {
        refugeTest(a, s -> {
            cleric(a, 14);
            bell(a, -10);
        }, RetreatRules.BELL, 6, "the cleric behind the enemy is skipped");
    }

    private static void backsAway(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = hurtGuard(a, s, 0, 0.2F);
        Zombie zombie = foe(a, 5, 0, guard);
        a.later(2, () -> fight(guard, zombie));
        a.later(80, () -> {
            a.check(RetreatState.isRetreating(guard), "retreating");
            a.check(RetreatState.of(guard).refugeGroup() == -1, "no refuge exists");
            a.check(guard.distanceTo(zombie) > 12, "it backed away, distance " + guard.distanceTo(zombie));
            a.finish();
        });
    }

    /** A cell of two blocks under a roof: the guard has no way out and the zombie next to it is in reach. */
    private static void cell(M3aArena a, BlockPos guardAt, int cells) {
        for (int dx = -1; dx <= cells; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dy = 0; dy <= 2; dy++) {
                    BlockPos p = guardAt.offset(dx, dy, dz);
                    boolean inside = dz == 0 && dx >= 0 && dx < cells && dy < 2;
                    a.level.setBlock(p, inside ? Blocks.AIR.defaultBlockState() : Blocks.STONE.defaultBlockState(), 3);
                    a.onRelease(() -> a.level.setBlock(p, Blocks.AIR.defaultBlockState(), 3));
                }
            }
        }
    }

    private static void cornered(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        BlockPos at = a.ground(0, 0);
        Guard guard = hurtGuard(a, s, 0, 0.2F);
        Zombie near = foe(a, 1, 0, guard);
        Zombie far = foe(a, 9, 0, guard);
        cell(a, at, 2);
        a.later(2, () -> fight(guard, near));
        a.later(150, () -> {
            a.check(RetreatState.isRetreating(guard) && RetreatState.phase(guard) == RetreatRules.Phase.CORNERED,
                    "cornered, phase " + RetreatState.phase(guard));
            a.check(guard.getTarget() == near, "it fights the enemy in reach");
            guard.setTarget(far);
            a.check(guard.getTarget() == near, "no other target is taken");
            guard.setTarget(null); // as LeashGoal and others do
        });
        a.later(170, () -> {
            a.check(guard.getTarget() == near, "a cornered guard takes its enemy back");
            a.finish();
        });
    }

    private static void noNewTarget(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = hurtGuard(a, s, 0, 0.2F);
        Zombie one = foe(a, 6, 0, guard);
        Zombie two = foe(a, 8, 2, guard);
        a.later(2, () -> fight(guard, one));
        for (int t = 10; t <= 70; t += 10) {
            a.later(t, () -> {
                guard.setTarget(two);
                a.check(guard.getTarget() == null, "a new target is refused while retreating");
            });
        }
        a.later(80, () -> {
            a.check(RetreatState.isRetreating(guard) && guard.getTarget() == null, "still retreating without a target");
            a.finish();
        });
    }

    private static void restEats(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        cleric(a, -12);
        Guard guard = hurtGuard(a, s, 0, 0.2F);
        Zombie zombie = foe(a, 11, 0, guard); // clearly over 16 blocks from anywhere within 4 blocks of the cleric
        a.later(2, () -> fight(guard, zombie));
        a.later(150, () -> {
            a.check(RetreatState.isRetreating(guard) && RetreatState.phase(guard) == RetreatRules.Phase.REST,
                    "resting near the cleric, phase " + RetreatState.phase(guard));
            a.check(RetreatState.of(guard).refugeGroup() == RetreatRules.CLERIC, "at the cleric");
            GuardStore.of(guard).insert(new ItemStack(Items.COOKED_BEEF, 6));
        });
        a.later(300, () -> {
            a.check(guard.getHealth() > guard.getMaxHealth() * 0.2F, "the guard ate while resting, health " + guard.getHealth());
            if (guard.getHealth() >= guard.getMaxHealth() * 0.7F) guard.setHealth(guard.getMaxHealth() * 0.68F);
        });
        a.later(330, () -> {
            guard.setHealth(guard.getMaxHealth() * 0.72F);
        });
        a.later(360, () -> {
            a.check(!RetreatState.isRetreating(guard), "at 70% the retreat ends");
            a.check(RetreatState.of(guard).starts() == 1, "no flicker, starts " + RetreatState.of(guard).starts());
            a.finish();
        });
    }

    /** The fire resistance drink takes the place of the healing drink, and the burning does not end it. */
    private static void restBurning(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        cleric(a, -12);
        Guard guard = hurtGuard(a, s, 0, 0.2F);
        Zombie zombie = foe(a, 11, 0, guard);
        a.later(2, () -> fight(guard, zombie));
        a.later(150, () -> {
            a.check(RetreatState.phase(guard) == RetreatRules.Phase.REST, "resting near the cleric, phase " + RetreatState.phase(guard));
            guard.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(200.0);
            guard.setHealth(60.0F);
            GuardStore.of(guard).insert(net.minecraft.world.item.alchemy.PotionContents.createItemStack(Items.POTION, net.minecraft.world.item.alchemy.Potions.REGENERATION));
        });
        a.later(165, () -> {
            a.check(io.github.linusx1402.garrison.ai.MainHandMeal.isEating(guard), "drinks the healing potion first");
            GuardStore.of(guard).insert(net.minecraft.world.item.alchemy.PotionContents.createItemStack(Items.POTION, net.minecraft.world.item.alchemy.Potions.FIRE_RESISTANCE));
            guard.setRemainingFireTicks(200);
        });
        a.later(230, () -> {
            a.check(guard.hasEffect(net.minecraft.world.effect.MobEffects.FIRE_RESISTANCE), "fire resistance active, hand " + guard.getMainHandItem());
            a.finish();
        });
    }

    private static void givesUp(M3aArena a) {
        GarrisonConfig.RETREAT_GIVE_UP_SECONDS.set(5);
        a.onRelease(() -> GarrisonConfig.RETREAT_GIVE_UP_SECONDS.set(GarrisonConfig.RETREAT_GIVE_UP_SECONDS.getDefault()));
        Settlement s = HelpingGameTests.settlement(a);
        BlockPos at = a.ground(0, 0);
        Guard guard = hurtGuard(a, s, 0, 0.2F);
        Zombie zombie = foe(a, 6, 0, guard);
        cell(a, at, 1);
        a.later(2, () -> fight(guard, zombie));
        a.later(60, () -> a.check(RetreatState.isRetreating(guard), "retreating while in danger"));
        a.later(150, () -> {
            a.check(!RetreatState.isRetreating(guard), "gave up after 5 s in danger");
            a.check(guard.getTarget() == zombie, "and turns on the enemy by itself");
        });
        a.later(200, () -> {
            a.check(!RetreatState.isRetreating(guard) && RetreatState.of(guard).starts() == 1, "does not start again at once");
            a.check(guard.getTarget() == zombie, "it fights normally");
            a.finish();
        });
    }

    private static void disabled(M3aArena a) {
        GarrisonConfig.RETREAT_ENABLED.set(false);
        a.onRelease(() -> GarrisonConfig.RETREAT_ENABLED.set(true));
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = hurtGuard(a, s, 0, 0.2F);
        Zombie zombie = foe(a, 6, 0, guard);
        a.later(2, () -> fight(guard, zombie));
        a.later(40, () -> {
            a.check(!RetreatState.isRetreating(guard), "disabled in the config: no retreat");
            a.check(guard.getTarget() == zombie, "the guard fights on");
            a.finish();
        });
    }

    private static void noHelp(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard retreating = hurtGuard(a, s, -3, 0.2F);
        // More than Helping.FIGHT_RADIUS from the attacker: the retreating guard's own fight must not use up the call.
        Zombie mine = foe(a, -8, 0, retreating);
        Guard healthy = HelpingGameTests.guard(a, s, -6, GuardRole.HOME);
        Guard victim = HelpingGameTests.guard(a, s, 3, GuardRole.HOME);
        Zombie attacker = HelpingGameTests.zombie(a, 10, 2);
        a.later(2, () -> fight(retreating, mine));
        a.later(8, () -> {
            a.check(RetreatState.isRetreating(retreating), "retreating");
            Helping.onThreat(a.level, victim, attacker);
            HelpCall call = DutyState.of(healthy).help(healthy);
            a.check(call != null && call.threat().equals(attacker.getUUID()), "the healthy guard, though farther away, answers");
            a.check(DutyState.of(retreating).help(retreating) == null, "the retreating guard does not");
            a.finish();
        });
    }

    private static void leavesRefuge(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = hurtGuard(a, s, 0, 0.2F);
        BlockPos bell = a.ground(-6, 0); // before the bell stands there and raises the ground
        bell(a, -6);
        Zombie zombie = foe(a, 10, 0, guard);
        a.later(2, () -> fight(guard, zombie));
        a.later(80, () -> {
            a.check(RetreatState.of(guard).refugeGroup() == RetreatRules.BELL, "it is at the bell");
            BlockPos p = guard.blockPosition();
            a.check(p.distSqr(bell) <= 16, "arrived at the bell, at " + p);
            zombie.setPos(guard.getX() + 5, guard.getY(), guard.getZ());
        });
        a.later(150, () -> {
            a.check(RetreatState.isRetreating(guard), "still retreating");
            a.check(guard.distanceTo(zombie) > 7, "it left the bell instead of waiting for the enemy, distance " + guard.distanceTo(zombie));
            a.finish();
        });
    }

    private static void farRefuge(M3aArena a) {
        a.force(a.ground(-20, 0));
        a.forceThen(a.ground(-40, 0), () -> {
            Settlement s = HelpingGameTests.settlement(a);
            TestLand.give(a.data(), s, 3); // reaches the cleric wherever the arena lies on the chunk grid
            Guard guard = hurtGuard(a, s, 0, 0.2F);
            Villager cleric = cleric(a, -40);
            Zombie zombie = foe(a, 8, 0, guard);
            a.later(2, () -> fight(guard, zombie));
            a.later(30, () -> a.check(RetreatState.of(guard).refugeGroup() == RetreatRules.CLERIC, "it sets out for the cleric 40 blocks away"));
            a.later(360, () -> {
                a.check(RetreatState.isRetreating(guard), "still retreating");
                a.check(guard.distanceTo(cleric) <= 6, "it got there, distance " + guard.distanceTo(cleric));
                a.finish();
            });
        });
    }

    private static void openScreen(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = hurtGuard(a, s, 0, 0.2F);
        ServerPlayer player = a.player(a.ground(0, 1), true);
        guard.setData(ModAttachments.GUARD_DUTY, guard.getData(ModAttachments.GUARD_DUTY).withCommander(Optional.of(player.getUUID())));
        player.containerMenu = new GuardMenu(1, player.getInventory(), guard, true, SnapshotFactory.orders(player, guard));
        Zombie[] zombie = new Zombie[1];
        a.later(20, () -> {
            a.check(guard.distanceTo(player) < 5, "held by the screen while nothing happens");
            zombie[0] = foe(a, 6, 0, guard);
            guard.setLastHurtByMob(zombie[0]);
        });
        a.later(90, () -> {
            a.check(RetreatState.isRetreating(guard), "retreating with its screen open");
            a.check(guard.distanceTo(zombie[0]) > 9, "it runs, distance " + guard.distanceTo(zombie[0]));
            a.finish();
        });
    }

    private static void corneredWithFood(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        BlockPos at = a.ground(0, 0);
        Guard guard = hurtGuard(a, s, 0, 0.2F);
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        guard.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.BREAD, 4));
        Zombie near = foe(a, 1, 0, guard);
        cell(a, at, 2);
        a.later(2, () -> fight(guard, near));
        a.later(250, () -> {
            a.check(!near.isAlive() || near.getHealth() < near.getMaxHealth(), "the cornered guard hits its enemy");
            a.finish();
        });
    }

    private static void dutyResumes(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = hurtGuard(a, s, 0, 0.2F);
        double speed = guard.getAttributeValue(Attributes.MOVEMENT_SPEED);
        Zombie zombie = foe(a, 6, 0, guard);
        a.later(2, () -> fight(guard, zombie));
        a.later(60, () -> {
            a.check(RetreatState.isRetreating(guard), "retreating");
            guard.setHealth(guard.getMaxHealth());
        });
        a.later(120, () -> {
            a.check(!RetreatState.isRetreating(guard), "healed: the retreat is over");
            a.check(guard.goalSelector.getAvailableGoals().stream().noneMatch(g -> g.getGoal() instanceof RetreatGoal && g.isRunning()),
                    "the retreat goal stopped");
            a.check(!DutyState.of(guard).isStuck(), "a retreat is no failure to reach the duty");
            a.check(guard.getAttributeValue(Attributes.MOVEMENT_SPEED) == speed, "speed is as before");
            zombie.setTarget(null);
            guard.setTarget(zombie);
        });
        a.later(160, () -> {
            a.check(guard.getTarget() == zombie, "the guard may fight again");
            a.check(RetreatState.of(guard).starts() == 1, "it did not start again at full health");
            a.finish();
        });
    }

    /** A zombie with AI (it chases for real) that targets the hurt guard; it does no damage. */
    private static Zombie chaser(M3aArena a, Guard guard, int x) {
        Zombie zombie = HelpingGameTests.zombie(a, x, 0);
        zombie.setNoAi(false);
        zombie.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(0.42);
        var damage = zombie.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
        if (damage != null) damage.setBaseValue(0);
        zombie.setTarget(guard);
        return zombie;
    }

    /**
     * The enemy stays on the hurt guard: a friend on the way is no reason to stop. The hunter has no goals of its own (they
     * drop the target or lose the race by chance); it is put 5 blocks behind the guard on every tick.
     */
    private static void huntedKeepsRunning(M3aArena a) {
        // Room to run: outside the loaded chunks the guard would freeze.
        for (int z : new int[] {-40, 0, 40}) a.force(a.ground(-20, z));
        for (int z : new int[] {-40, 40}) a.force(a.ground(-60, z));
        a.forceThen(a.ground(-60, 0), () -> runPastFriend(a));
    }

    private static void runPastFriend(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = hurtGuard(a, s, 0, 0.2F);
        Guard friend = a.guard(a.ground(-10, 0), HelpingGameTests.duty(a, s, GuardRole.HOME), false);
        Zombie hunter = chaser(a, guard, 6);
        hunter.removeAllGoals(goal -> true);
        hunter.targetSelector.removeAllGoals(goal -> true);
        a.later(2, () -> fight(guard, hunter));
        double[] longestStop = new double[2];
        net.minecraft.world.phys.Vec3[] last = {guard.position()};
        for (int t = 3; t < 160; t++) {
            boolean fleeing = t > 30;
            a.later(t, () -> {
                hunter.setTarget(guard);
                hunter.setPos(guard.getX() + 5, guard.getY(), guard.getZ());
                boolean stands = guard.position().distanceTo(last[0]) < 0.02;
                last[0] = guard.position();
                longestStop[1] = fleeing && stands ? longestStop[1] + 1 : 0;
                longestStop[0] = Math.max(longestStop[0], longestStop[1]);
            });
        }
        a.later(160, () -> {
            a.check(RetreatState.isRetreating(guard) && RetreatState.phase(guard) == RetreatRules.Phase.FLEE, "still fleeing, phase " + RetreatState.phase(guard));
            a.check(guard.getX() < friend.getX() - 6 || guard.distanceTo(friend) > 10, "it ran on past the friend, " + guard.position() + " friend " + friend.position());
            a.check(longestStop[0] <= 20, "it never stood still for long: " + longestStop[0] + " ticks");
            a.finish();
        });
    }

    /** A long chase on open ground: the pursuer keeps 5 blocks behind the guard, yet the guard circles instead of running off. */
    private static void huntedStaysNearHome(M3aArena a) {
        for (int x : new int[] {-130, -90, -50, -10, 30}) for (int z : new int[] {-48, 0, 48}) a.force(a.ground(x, z));
        a.forceThen(a.ground(-130, 0), () -> circleInstead(a));
    }

    private static void circleInstead(M3aArena a) {
        int oldLeash = io.github.linusx1402.garrison.GarrisonConfig.RETREAT_LEASH.get();
        io.github.linusx1402.garrison.GarrisonConfig.RETREAT_LEASH.set(8); // the zone is a 32 block circle: a short leash makes it show within one chase
        a.onRelease(() -> io.github.linusx1402.garrison.GarrisonConfig.RETREAT_LEASH.set(oldLeash));
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = hurtGuard(a, s, 0, 0.2F);
        Zombie hunter = chaser(a, guard, 6);
        hunter.removeAllGoals(goal -> true);
        hunter.targetSelector.removeAllGoals(goal -> true);
        a.later(2, () -> fight(guard, hunter));
        double[] stats = new double[5]; // farthest past the zone, travelled, standing now, longest standing
        net.minecraft.world.phys.Vec3[] last = {guard.position()};
        for (int t = 3; t < 400; t++) {
            boolean fleeing = t > 30;
            a.later(t, () -> {
                hunter.setTarget(guard);
                double dx = guard.getX() - hunter.getX();
                double dz = guard.getZ() - hunter.getZ();
                double len = Math.max(1.0E-3, Math.hypot(dx, dz));
                hunter.setPos(guard.getX() + dx / len * 5, guard.getY(), guard.getZ() + dz / len * 5);
                var zone = DutyState.of(guard).activeZone(guard);
                if (zone != null) stats[0] = Math.max(stats[0], zone.distance(guard.blockPosition()));
                double moved = guard.position().distanceTo(last[0]);
                stats[1] += moved;
                last[0] = guard.position();
                stats[2] = fleeing && moved < 0.02 ? stats[2] + 1 : 0;
                stats[3] = Math.max(stats[3], stats[2]);
                if (stats[4] == 0 && !RetreatState.isRetreating(guard)) stats[4] = guard.tickCount;
            });
        }
        a.later(410, () -> {
            int leash = io.github.linusx1402.garrison.GarrisonConfig.RETREAT_LEASH.get();
            a.check(stats[0] <= leash + 8, "never farther past its zone than the leash plus a margin: " + stats[0] + " (leash " + leash + ")");
            a.check(stats[1] > 60, "it kept running, travelled " + stats[1]);
            a.check(stats[3] <= 40, "it never stood still for long: " + stats[3] + " ticks");
            a.check(RetreatState.isRetreating(guard) && RetreatState.phase(guard) != RetreatRules.Phase.CORNERED, "not cornered, phase " + RetreatState.phase(guard) + ", retreat ended at tick " + stats[4]);
            a.finish();
        });
    }

    /** Safe but far outside its zone, enemies on the straight way home: the hurt guard does not walk into them. */
    private static void walkBackAvoids(M3aArena a) {
        for (int x : new int[] {30, 60, 90}) for (int z : new int[] {-30, 0, 30}) a.force(a.ground(x, z));
        a.forceThen(a.ground(90, 0), () -> walkBackRun(a));
    }

    private static void walkBackRun(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = hurtGuard(a, s, 0, 0.2F);
        Zombie first = foe(a, 4, 0, guard);
        a.later(2, () -> fight(guard, first));
        double[] nearest = {Double.MAX_VALUE};
        java.util.List<Zombie> wall = new java.util.ArrayList<>();
        StringBuilder log = new StringBuilder();
        a.later(20, () -> {
            a.check(RetreatState.isRetreating(guard), "retreating");
            first.discard();
            guard.setTarget(null);
            guard.getNavigation().stop();
            guard.setPos(a.ground(78, 0).getX() + 0.5, a.ground(78, 0).getY(), a.ground(78, 0).getZ() + 0.5);
            for (Zombie z : new Zombie[] {HelpingGameTests.zombie(a, 60, 0), HelpingGameTests.zombie(a, 60, 3), HelpingGameTests.zombie(a, 60, -3)}) wall.add(z);
        });
        for (int t = 21; t < 400; t++) { // planned now: a step may not add this many others
            int tick = t;
            a.later(t, () -> {
                guard.setHealth(guard.getMaxHealth() * 0.2F); // stays hurt: the retreat must not end
                for (Zombie z : wall) nearest[0] = Math.min(nearest[0], guard.distanceTo(z));
                if (tick % 20 == 1) log.append(String.format(java.util.Locale.ROOT, " [%d x%.0f z%.0f %s%s]", tick, guard.getX() - a.corner.getX(),
                        guard.getZ() - a.corner.getZ(), RetreatState.isRetreating(guard) ? RetreatState.phase(guard) : "none", guard.getTarget() == null ? "" : " target"));
            });
        }
        a.later(405, () -> {
            a.check(nearest[0] > 3, "it kept away from the enemies, nearest " + nearest[0] + log);
            a.finish();
        });
    }

    private static void huntedEnds(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = hurtGuard(a, s, 0, 0.2F);
        a.guard(a.ground(-10, 0), HelpingGameTests.duty(a, s, GuardRole.HOME), false);
        Zombie zombie = chaser(a, guard, 8);
        a.later(2, () -> fight(guard, zombie));
        a.later(60, () -> {
            zombie.setTarget(null);
            zombie.setNoAi(true);
        }); // the enemy has another target now
        a.later(260, () -> {
            a.check(RetreatState.isRetreating(guard), "still retreating (resting)");
            a.check(RetreatState.phase(guard) == RetreatRules.Phase.REST, "it rests once the enemy lost it, phase " + RetreatState.phase(guard));
            a.finish();
        });
    }

    // ---- Round 5: hunted by any mob, and eat sooner ----

    /** Room to run: outside the loaded chunks the guard would freeze. */
    private static void withRoom(M3aArena a, Runnable body) {
        for (int z : new int[] {-40, 0, 40}) a.force(a.ground(-20, z));
        for (int z : new int[] {-40, 40}) a.force(a.ground(-60, z));
        a.forceThen(a.ground(-60, 0), body);
    }

    /**
     * A hostile mob 5 blocks (a shooter 20) behind the fleeing guard on every tick; it never targets the guard unless
     * {@code targetsGuard}. The guard runs on past the friend either way.
     */
    private static void huntedBy(M3aArena a, net.minecraft.world.entity.EntityType<? extends Mob> type, double distance, boolean targetsGuard) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = hurtGuard(a, s, 0, 0.2F);
        Guard friend = a.guard(a.ground(-10, 0), HelpingGameTests.duty(a, s, GuardRole.HOME), false);
        friend.setNoAi(true); // it must not go for the zombie: one a friend holds in melee is no hunter
        Zombie zombie = chaser(a, guard, 6); // only the starter of the fight
        zombie.discard();
        Mob hunter = type.create(a.level, EntitySpawnReason.COMMAND);
        hunter.setPos(guard.getX() + distance, guard.getY(), guard.getZ());
        hunter.setPersistenceRequired();
        hunter.setNoAi(false);
        a.level.addFreshEntity(hunter);
        a.track(hunter);
        hunter.removeAllGoals(goal -> true);
        hunter.targetSelector.removeAllGoals(goal -> true);
        a.later(2, () -> guard.setTarget(hunter));
        for (int t = 3; t < 160; t++) {
            a.later(t, () -> {
                hunter.setTarget(targetsGuard ? guard : friend);
                hunter.setPos(guard.getX() + distance, guard.getY(), guard.getZ());
                hunter.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            });
        }
        a.later(160, () -> {
            a.check(RetreatState.isRetreating(guard) && RetreatState.phase(guard) == RetreatRules.Phase.FLEE, "still fleeing, phase " + RetreatState.phase(guard));
            a.check(guard.getX() < friend.getX() - 6 || guard.distanceTo(friend) > 10, "it ran on past the friend, " + guard.position() + " friend " + friend.position());
            a.finish();
        });
    }

    private static void restsNextToACalmEnderman(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = hurtGuard(a, s, 0, 0.2F);
        a.guard(a.ground(-10, 0), HelpingGameTests.duty(a, s, GuardRole.HOME), false);
        Zombie zombie = chaser(a, guard, 6);
        a.later(2, () -> fight(guard, zombie));
        Mob enderman = EntityTypes.ENDERMAN.create(a.level, EntitySpawnReason.COMMAND);
        enderman.setPos(guard.getX() + 5, guard.getY(), guard.getZ());
        enderman.setPersistenceRequired();
        a.level.addFreshEntity(enderman);
        a.track(enderman);
        enderman.removeAllGoals(goal -> true);
        enderman.targetSelector.removeAllGoals(goal -> true);
        for (int t = 1; t < 160; t++) a.later(t, () -> enderman.setPos(guard.getX() + 5, guard.getY(), guard.getZ()));
        a.later(40, zombie::discard);
        a.later(160, () -> {
            a.check(RetreatState.isRetreating(guard) && RetreatState.phase(guard) == RetreatRules.Phase.REST, "resting, phase " + RetreatState.phase(guard));
            a.finish();
        });
    }

    private static void huntedByZombieThatTargetsAFriend(M3aArena a) {
        withRoom(a, () -> huntedBy(a, EntityTypes.ZOMBIE, 5, false));
    }

    private static void huntedBySkeletonFarAway(M3aArena a) {
        withRoom(a, () -> huntedBy(a, EntityTypes.SKELETON, 20, true));
    }

    /**
     * The food is in the pouch and the enemy is gone at tick 60 (removed). Counted from then: the first bite. Then a new
     * enemy appears next to the guard at tick 160: counted from then, the guard runs (phase FLEE) and puts the food away.
     */
    private static void eatsSoonAndRunsAgainSoon(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = hurtGuard(a, s, 0, 0.2F);
        a.guard(a.ground(-10, 0), HelpingGameTests.duty(a, s, GuardRole.HOME), false);
        GuardStore.of(guard).insert(new ItemStack(Items.COOKED_BEEF, 4));
        Zombie zombie = chaser(a, guard, 6);
        zombie.removeAllGoals(goal -> true);
        zombie.targetSelector.removeAllGoals(goal -> true);
        a.later(2, () -> fight(guard, zombie));
        int[] bite = {-1};
        int[] run = {-1};
        int[] spawnedAt = {0};
        Zombie[] second = new Zombie[1];
        a.later(60, zombie::discard);
        for (int t = 61; t < 400; t++) {
            int now = t;
            a.later(t, () -> {
                if (bite[0] < 0 && MainHandMeal.isEating(guard)) bite[0] = now - 60;
                if (bite[0] >= 0 && now == 60 + bite[0] + 8) {
                    spawnedAt[0] = now;
                    second[0] = chaser(a, guard, 5);
                    second[0].setPos(guard.getX() + 5, guard.getY(), guard.getZ());
                    second[0].removeAllGoals(goal -> true);
                    second[0].targetSelector.removeAllGoals(goal -> true);
                }
                if (spawnedAt[0] > 0 && now > spawnedAt[0] && run[0] < 0 && second[0] != null && RetreatState.phase(guard) == RetreatRules.Phase.FLEE) run[0] = now - spawnedAt[0];
            });
        }
        a.later(400, () -> {
            a.check(bite[0] >= 0 && bite[0] <= 20, "first bite " + bite[0] + " ticks after the enemy left (want <= 20)");
            a.check(run[0] >= 0 && run[0] <= 6, "running again " + run[0] + " ticks after a new enemy (want <= 6)");
            a.finish();
        });
    }

    /** A mob close by that now targets the guard, now a friend, now nobody: the guard does not switch between running and resting. */
    private static void noFlickerWhileTheEnemySwitchesTarget(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = hurtGuard(a, s, 0, 0.2F);
        Guard friend = a.guard(a.ground(-10, 0), HelpingGameTests.duty(a, s, GuardRole.HOME), false);
        GuardStore.of(guard).insert(new ItemStack(Items.COOKED_BEEF, 4));
        Zombie hunter = chaser(a, guard, 6);
        hunter.removeAllGoals(goal -> true);
        hunter.targetSelector.removeAllGoals(goal -> true);
        a.later(2, () -> fight(guard, hunter));
        int[] changes = {0};
        RetreatRules.Phase[] last = {null};
        for (int t = 3; t < 300; t++) {
            int now = t;
            a.later(t, () -> {
                hunter.setTarget(now % 13 < 4 ? guard : now % 13 < 8 ? friend : null);
                hunter.setPos(guard.getX() + 5 + (now % 40 < 20 ? 0 : 5), guard.getY(), guard.getZ());
                RetreatRules.Phase p = RetreatState.phase(guard);
                if (now > 40 && p != last[0]) changes[0]++;
                last[0] = p;
            });
        }
        a.later(300, () -> {
            a.check(changes[0] <= 2, "phase changed " + changes[0] + " times (want <= 2)");
            a.finish();
        });
    }
}
