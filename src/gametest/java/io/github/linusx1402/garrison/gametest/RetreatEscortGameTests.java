package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.ai.RetreatState;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.minecraft.world.phys.Vec3;
import tallestegg.guardvillagers.common.entities.Guard;

/** Followers, riders and ranged guards retreat (feature/guard-retreat-escort, m4-escort). */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class RetreatEscortGameTests {
    private static final int Z = -520_000;

    private RetreatEscortGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        reg(event, "retreat_escort_follower_goes_behind_player", 160, RetreatEscortGameTests::behindPlayer);
        reg(event, "retreat_escort_follower_never_runs_to_village", 200, RetreatEscortGameTests::neverToVillage);
        reg(event, "retreat_escort_follower_without_reachable_player_backs_away", 200, RetreatEscortGameTests::backsAway);
        reg(event, "retreat_escort_mounted_retreats_mounted_and_faster_than_on_foot", 160, RetreatEscortGameTests::mountedFaster);
        reg(event, "retreat_escort_horse_dies_continues_on_foot", 300, RetreatEscortGameTests::horseDies);
        reg(event, "retreat_escort_bow_guard_does_not_shoot_then_shoots_again", 500, RetreatEscortGameTests::bow);
        reg(event, "retreat_escort_crossbow_stays_loaded", 200, RetreatEscortGameTests::crossbow);
        reg(event, "retreat_escort_safe_follower_catches_up", 380, RetreatEscortGameTests::safeCatchesUp);
        reg(event, "retreat_escort_follower_resumes_following", 400, RetreatEscortGameTests::resumes);
    }

    private static int slot;

    private static void reg(RegisterGameTestsEvent event, String name, int ticks, Consumer<M3aArena> body) {
        M3aArena.register(event, name, ticks, -2_000 * slot++, Z, body);
    }

    /** A hurt (20%) guard of the settlement that follows {@code leader}. */
    private static Guard follower(M3aArena a, Settlement s, ServerPlayer leader, BlockPos at) {
        Guard guard = a.guard(at, HelpingGameTests.duty(a, s, GuardRole.HOME).withCommander(Optional.of(leader.getUUID())).withLeader(Optional.of(leader.getUUID())), false);
        guard.setFollowing(true);
        guard.setHealth(guard.getMaxHealth() * 0.2F);
        return guard;
    }

    private static Guard hurt(M3aArena a, Settlement s, BlockPos at) {
        Guard guard = a.guard(at, HelpingGameTests.duty(a, s, GuardRole.HOME), false);
        guard.setHealth(guard.getMaxHealth() * 0.2F);
        return guard;
    }

    /** A zombie that stands still and targets {@code at} (a threat for it); it also hurt the guard, which starts the retreat. */
    private static Zombie foe(M3aArena a, int x, int z, Guard at) {
        Zombie zombie = HelpingGameTests.zombie(a, x, z);
        zombie.setTarget(at);
        at.setLastHurtByMob(zombie);
        return zombie;
    }

    private static Villager cleric(M3aArena a, int x, int z) {
        Villager v = EntityTypes.VILLAGER.create(a.level, EntitySpawnReason.COMMAND);
        BlockPos p = a.ground(x, z);
        v.setPos(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
        v.setVillagerData(v.getVillagerData().withProfession(a.level.registryAccess(), VillagerProfession.CLERIC));
        v.setNoAi(true);
        v.setPersistenceRequired();
        a.level.addFreshEntity(v);
        a.track(v);
        return v;
    }

    private static Horse horse(M3aArena a, Guard guard, BlockPos at) {
        Horse horse = EntityTypes.HORSE.create(a.level, EntitySpawnReason.COMMAND);
        horse.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        horse.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0.225);
        horse.setTamed(true);
        horse.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        horse.setPersistenceRequired();
        a.level.addFreshEntity(horse);
        a.track(horse);
        guard.setData(ModAttachments.MOUNT, MountLink.EMPTY.withHorse(Optional.of(horse.getUUID())).withWants(true));
        guard.startRiding(horse, true, false);
        Mounts.ensureModifiers(guard);
        return horse;
    }

    private static void behindPlayer(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        ServerPlayer player = a.player(a.ground(0, 0), false);
        Guard guard = follower(a, s, player, a.ground(3, 0));
        Zombie zombie = foe(a, 11, 0, guard);
        a.later(100, () -> {
            a.check(RetreatState.isRetreating(guard), "the follower retreats");
            a.check(RetreatState.of(guard).escortSpot() != null, "it holds a spot behind the player");
            a.check(RetreatState.of(guard).refugeGroup() == -1, "no refuge");
            a.check(guard.getX() < player.getX() - 1, "behind the player, seen from the threat: guard x " + guard.getX() + ", player x " + player.getX());
            double d = guard.distanceTo(player);
            a.check(d <= 8, "it stays with the player, distance " + d);
            a.check(guard.distanceTo(zombie) > 8, "and away from the enemy");
            a.finish();
        });
    }

    private static void neverToVillage(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        ServerPlayer player = a.player(a.ground(0, 0), false);
        Guard guard = follower(a, s, player, a.ground(0, 3));
        Villager cleric = cleric(a, -12, 3);
        Zombie zombie = foe(a, 0, 11, guard);
        a.later(120, () -> {
            a.check(RetreatState.isRetreating(guard), "retreating");
            a.check(RetreatState.of(guard).refugeGroup() == -1, "it has no refuge");
            a.check(guard.distanceTo(cleric) > 8, "it did not run to the cleric, distance " + guard.distanceTo(cleric));
            a.check(guard.distanceTo(player) <= 8, "it is with the player, distance " + guard.distanceTo(player));
            a.check(guard.getZ() < player.getZ() + 1, "behind the player, guard z " + guard.getZ());
            a.finish();
        });
    }

    private static void backsAway(M3aArena a) {
        GarrisonConfig.RETREAT_MAX_DISTANCE.set(8);
        a.onRelease(() -> GarrisonConfig.RETREAT_MAX_DISTANCE.set(GarrisonConfig.RETREAT_MAX_DISTANCE.getDefault()));
        Settlement s = HelpingGameTests.settlement(a);
        // Behind the zombie: the guard flees in a partly random direction and must never end up near the player.
        ServerPlayer player = a.player(a.ground(28, 0), false);
        Guard guard = follower(a, s, player, a.ground(0, 0));
        Zombie zombie = foe(a, 8, 0, guard);
        double start = guard.distanceTo(zombie);
        a.later(100, () -> {
            a.check(RetreatState.isRetreating(guard), "retreating");
            a.check(guard.distanceTo(player) > 8, "the player is out of reach");
            a.check(RetreatState.of(guard).escortSpot() == null, "no spot behind the player");
            a.check(RetreatState.of(guard).refugeGroup() == -1, "no refuge");
            a.check(guard.distanceTo(zombie) > start + 4, "it backed away from the enemy: " + start + " -> " + guard.distanceTo(zombie));
            a.finish();
        });
    }

    private static void mountedFaster(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard rider = hurt(a, s, a.ground(14, 0));
        Horse horse = horse(a, rider, a.ground(14, 0));
        Guard walker = hurt(a, s, a.ground(14, 16));
        Zombie ridingFoe = foe(a, 22, 0, rider);
        Zombie walkingFoe = foe(a, 22, 16, walker);
        // The most each covers in 10 ticks: the way itself is random, and a horse has to turn round first.
        double[] ridden = new double[1];
        double[] walked = new double[1];
        for (int t = 2; t <= 110; t += 2) {
            a.later(t, () -> {
                Vec3 r = rider.position();
                Vec3 w = walker.position();
                a.later(10, () -> {
                    ridden[0] = Math.max(ridden[0], rider.position().distanceTo(r));
                    walked[0] = Math.max(walked[0], walker.position().distanceTo(w));
                });
            });
        }
        // Long enough for several plans: a guard plans every 20 ticks, and the first ones may find no way.
        a.later(122, () -> {
            a.check(RetreatState.isRetreating(rider), "the rider retreats");
            a.check(RetreatState.isRetreating(walker), "the walker retreats");
            a.check(Mounts.ridesOwnMount(rider), "it did not dismount");
            a.check(walked[0] > 1, "the walker moved: " + walked[0]);
            a.check(ridden[0] > walked[0] * 1.25, "in 10 ticks mounted " + ridden[0] + " blocks, on foot " + walked[0]);
            a.check(rider.distanceTo(ridingFoe) > 8 && walker.distanceTo(walkingFoe) > 8, "away from their enemies");
            a.finish();
        });
    }

    private static void horseDies(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard rider = hurt(a, s, a.ground(14, 0));
        Horse horse = horse(a, rider, a.ground(14, 0));
        Zombie foe = foe(a, 22, 0, rider);
        double[] atDeath = new double[1];
        a.later(20, () -> {
            a.check(RetreatState.isRetreating(rider) && Mounts.ridesOwnMount(rider), "retreating on the horse");
            horse.kill(a.level);
        });
        a.later(60, () -> {
            a.check(!rider.isPassenger(), "the dead horse is gone");
            atDeath[0] = rider.getX();
        });
        a.later(140, () -> {
            a.check(RetreatState.isRetreating(rider), "still retreating");
            a.check(rider.getX() < atDeath[0] - 2 || rider.distanceTo(foe) > 14, "it went on on foot: x " + atDeath[0] + " -> " + rider.getX());
            a.check(RetreatState.of(rider).starts() == 1, "one retreat");
            a.finish();
        });
    }

    private static int arrows(M3aArena a, Guard guard) {
        return a.level.getEntitiesOfClass(AbstractArrow.class, guard.getBoundingBox().inflate(40)).size();
    }

    private static void bow(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard guard = hurt(a, s, a.ground(0, 0));
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
        Zombie zombie = foe(a, 9, 0, guard);
        boolean[] shotWhileRetreating = new boolean[1];
        boolean[] shotAfter = new boolean[1];
        for (int t = 4; t <= 60; t += 4) {
            a.later(t, () -> {
                if (RetreatState.isRetreating(guard) && (arrows(a, guard) > 0 || guard.isUsingItem())) shotWhileRetreating[0] = true;
            });
        }
        a.later(64, () -> {
            a.check(RetreatState.isRetreating(guard), "retreating");
            a.check(!shotWhileRetreating[0], "no arrow and no drawn bow while retreating");
            a.check(guard.getTarget() == null, "no target");
            guard.setHealth(guard.getMaxHealth());
        });
        a.later(80, () -> {
            a.check(!RetreatState.isRetreating(guard), "healed: the retreat is over");
            zombie.setPos(guard.getX() + 9, guard.getY(), guard.getZ());
            zombie.setTarget(guard);
        });
        for (int t = 84; t <= 400; t += 4) {
            a.later(t, () -> {
                if (arrows(a, guard) > 0 || zombie.getHealth() < zombie.getMaxHealth()) shotAfter[0] = true;
            });
        }
        a.later(402, () -> {
            a.check(shotAfter[0], "the guard shoots again after the retreat");
            a.finish();
        });
    }

    private static ItemStack loaded() {
        ItemStack crossbow = new ItemStack(Items.CROSSBOW);
        crossbow.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.of(new net.minecraft.world.item.ItemStackTemplate(Items.ARROW)));
        return crossbow;
    }

    private static void crossbow(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        Guard full = hurt(a, s, a.ground(0, 0));
        full.setItemSlot(EquipmentSlot.MAINHAND, loaded());
        Guard empty = hurt(a, s, a.ground(0, 14));
        empty.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
        foe(a, 9, 0, full);
        foe(a, 9, 14, empty);
        boolean[] bad = new boolean[1];
        for (int t = 4; t <= 100; t += 4) {
            a.later(t, () -> {
                if (arrows(a, full) > 0 || empty.isUsingItem() || full.isUsingItem()) bad[0] = true;
            });
        }
        a.later(104, () -> {
            a.check(RetreatState.isRetreating(full) && RetreatState.isRetreating(empty), "both retreat");
            a.check(!bad[0], "no bolt fired and no crossbow charging while retreating");
            a.check(CrossbowItem.isCharged(full.getMainHandItem()), "the loaded crossbow stays loaded");
            a.check(!CrossbowItem.isCharged(empty.getMainHandItem()), "the empty one is not charged while retreating");
            a.finish();
        });
    }

    private static void safeCatchesUp(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        a.force(a.ground(0, 30));
        ServerPlayer player = a.player(a.ground(0, 0), false);
        Guard guard = follower(a, s, player, a.ground(3, 0));
        Zombie zombie = foe(a, 11, 0, guard);
        a.later(40, () -> {
            a.check(RetreatState.isRetreating(guard), "retreating");
            zombie.discard();
            guard.setLastHurtByMob(null);
        });
        a.later(80, () -> player.setPos(player.getX(), player.getY(), player.getZ() + 28));
        a.later(320, () -> {
            a.check(RetreatState.isRetreating(guard), "still hurt and resting, health " + guard.getHealth());
            a.check(guard.distanceTo(player) <= 11, "a safe follower keeps up with its player, distance " + guard.distanceTo(player));
            a.finish();
        });
    }

    private static void resumes(M3aArena a) {
        Settlement s = HelpingGameTests.settlement(a);
        ServerPlayer player = a.player(a.ground(0, 0), false);
        Guard guard = follower(a, s, player, a.ground(3, 0));
        Zombie zombie = foe(a, 11, 0, guard);
        a.later(60, () -> {
            a.check(RetreatState.isRetreating(guard), "retreating");
            guard.setHealth(guard.getMaxHealth());
            zombie.discard();
        });
        a.later(100, () -> {
            a.check(!RetreatState.isRetreating(guard), "the retreat is over");
            player.setPos(player.getX(), player.getY(), player.getZ() + 22);
        });
        a.later(260, () -> {
            double d = guard.distanceTo(player);
            a.check(!RetreatState.isRetreating(guard), "no new retreat");
            a.check(guard.isFollowing(), "still following");
            a.check(d < 10, "it follows the player again, distance " + d);
            a.finish();
        });
    }
}
