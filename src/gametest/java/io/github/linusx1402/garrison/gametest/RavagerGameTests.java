package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.RavagerRules;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Guards against ravagers. The stun is forced with entity event 39 (what a blocked bite sends), so the roar timing is
 * deterministic; the ravagers are mindless (no AI) so only the guard's behaviour is under test.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class RavagerGameTests {
    private RavagerGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        GameTestArena.register(event, "ravager_shield_guard_blocks_and_stuns", 900, RavagerGameTests::blockStuns);
        GameTestArena.register(event, "ravager_guard_outside_box_at_roar", 400, RavagerGameTests::guardLeavesBox);
        GameTestArena.register(event, "ravager_mounted_guard_leaves", 400, RavagerGameTests::mountedLeaves);
        GameTestArena.register(event, "ravager_without_roar_guard_attacks", 300, RavagerGameTests::attacksWithoutRoar);
        GameTestArena.register(event, "ravager_that_never_bites_is_attacked", 300, RavagerGameTests::attacksIdleRavager);
        GameTestArena.register(event, "ravager_post_guard_returns_to_post", 600, RavagerGameTests::postReturns);
    }

    private static final float HEALTH = 400;

    /** The base mod sets a new guard's health on its first tick, so this comes after that. */
    private static void heal(Guard guard) {
        guard.getAttribute(Attributes.MAX_HEALTH).setBaseValue(HEALTH);
        guard.setHealth(HEALTH);
    }

    private static Guard sturdy(GameTestArena a, BlockPos pos, GuardDuty duty, boolean shield) {
        Guard guard = a.guard(pos, duty);
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        if (shield) guard.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        return guard;
    }

    private static Ravager ravager(GameTestArena a, BlockPos pos, boolean mindless, Guard target) {
        return a.spawn(EntityTypes.RAVAGER, pos, r -> {
            r.setNoAi(mindless);
            r.setTarget(target);
        });
    }

    private static double gap(Ravager r, net.minecraft.world.entity.Entity e) {
        return RavagerRules.gap(e.getX() - r.getX(), e.getZ() - r.getZ(), r.getBbWidth() / 2, e.getBbWidth() / 2);
    }

    /** A shield guard against a biting ravager: the ravager ends up stunned (50% per blocked bite; bounded wait). */
    private static void blockStuns(GameTestArena a) {
        Guard guard = sturdy(a, a.at(0, 0), GuardDuty.UNASSIGNED, true);
        Ravager r = ravager(a, a.at(0, 8), false, guard);
        guard.setTarget(r);
        a.helper.startSequence().thenExecuteAfter(5, () -> heal(guard)).thenWaitUntil(() -> a.check(r.getStunnedTick() > 0 || r.getRoarTick() > 0,
                "a blocked bite stunned the ravager (guard health " + guard.getHealth() + ")")).thenExecute(a::succeed);
    }

    /** A guard next to a stunned ravager has left the roar box when the roar fires and takes no damage. */
    private static void guardLeavesBox(GameTestArena a) {
        Guard guard = sturdy(a, a.at(0, 0), GuardDuty.UNASSIGNED, false);
        Ravager r = ravager(a, a.at(0, 3), true, guard);
        guard.setTarget(r);
        a.helper.startSequence().thenExecuteAfter(5, () -> { heal(guard); r.handleEntityEvent((byte) 39); })
                .thenWaitUntil(() -> a.check(r.getStunnedTick() == 0 && r.getRoarTick() > 0 && r.getRoarTick() <= 10, "the roar has fired"))
                .thenExecute(() -> {
                    a.check(guard.getHealth() >= HEALTH, "no roar damage (health " + guard.getHealth() + ")");
                    a.check(gap(r, guard) >= RavagerRules.ROAR_RADIUS - 0.5, "the guard stood outside the box, gap " + gap(r, guard));
                    a.succeed();
                });
    }

    /** The same on a camel: the mount takes its rider out of the box. */
    private static void mountedLeaves(GameTestArena a) {
        Camel camel = a.spawn(EntityTypes.CAMEL, a.at(0, 0), c -> {
            c.setTamed(true);
            c.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        });
        Guard guard = sturdy(a, a.at(0, 0), GuardDuty.UNASSIGNED, false);
        guard.setData(ModAttachments.MOUNT, MountLink.EMPTY.withHorse(Optional.of(camel.getUUID())).withWants(true));
        a.check(guard.startRiding(camel, true, true), "setup: the guard boards");
        Mounts.ensureModifiers(guard);
        Ravager r = ravager(a, a.at(0, 3), true, guard);
        guard.setTarget(r);
        a.helper.startSequence().thenExecuteAfter(5, () -> { heal(guard); r.handleEntityEvent((byte) 39); })
                .thenWaitUntil(() -> a.check(r.getStunnedTick() == 0 && r.getRoarTick() > 0 && r.getRoarTick() <= 10, "the roar has fired"))
                .thenExecute(() -> {
                    a.check(guard.getHealth() >= HEALTH, "no roar damage to the rider (health " + guard.getHealth() + ")");
                    a.check(camel.getHealth() >= camel.getMaxHealth(), "no roar damage to the camel");
                    a.check(gap(r, camel) >= RavagerRules.ROAR_RADIUS - 0.5, "the camel stood outside the box, gap " + gap(r, camel));
                    a.succeed();
                });
    }

    /** No stun, no roar coming: the guard just fights the ravager. */
    private static void attacksWithoutRoar(GameTestArena a) {
        attacks(a, false);
    }

    /** A shield guard waits for the bite, but not forever: this ravager is after it and never bites. */
    private static void attacksIdleRavager(GameTestArena a) {
        attacks(a, true);
    }

    private static void attacks(GameTestArena a, boolean shield) {
        Guard guard = sturdy(a, a.at(0, 0), GuardDuty.UNASSIGNED, shield);
        Ravager r = ravager(a, a.at(0, 5), true, guard);
        guard.setTarget(r);
        float before = r.getHealth();
        a.helper.startSequence().thenWaitUntil(() -> a.check(r.getHealth() < before, "the guard hit the ravager (health " + r.getHealth() + ")"))
                .thenExecute(a::succeed);
    }

    /** A post guard leaves the box for the roar and is back at its post once the ravager is gone. */
    private static void postReturns(GameTestArena a) {
        BlockPos post = a.at(0, 0);
        Territory t = a.territory(List.of(), List.of(post), List.of());
        GuardDuty duty = GuardDuty.UNASSIGNED.withRole(GuardRole.POST).withTerritoryId(Optional.of(t.id()))
                .withPostId(t.posts().stream().findFirst().map(Post::id));
        Guard guard = sturdy(a, post, duty, false);
        Ravager r = ravager(a, a.at(0, 3), true, guard);
        guard.setTarget(r);
        a.helper.startSequence().thenExecuteAfter(5, () -> { heal(guard); r.handleEntityEvent((byte) 39); })
                .thenWaitUntil(() -> a.check(r.getStunnedTick() == 0 && r.getRoarTick() > 0 && r.getRoarTick() <= 10, "the roar has fired"))
                .thenExecute(() -> {
                    a.check(guard.getHealth() >= HEALTH, "no roar damage (health " + guard.getHealth() + ")");
                    r.discard();
                    guard.setTarget(null);
                })
                .thenWaitUntil(() -> a.check(guard.blockPosition().distSqr(post) <= 4, "the guard is back at its post, at " + guard.blockPosition()))
                .thenExecute(a::succeed);
    }
}
