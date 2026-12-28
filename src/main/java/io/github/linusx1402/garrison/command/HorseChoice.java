package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.ai.Seats;
import io.github.linusx1402.garrison.rules.CommandPolicy.Order;
import io.github.linusx1402.garrison.rules.HandOver;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.MountKind;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Which mount (any {@link MountKind}; the names here say horse) a guard goes to for the Mount order. {@link #choose} is the pure decision over {@link Candidate}s; the
 * rest reads the loaded world (never loads a chunk). Spec section 4.
 */
public final class HorseChoice {
    private HorseChoice() {}

    /** Why a mount cannot be mounted ({@code NOT_HORSE}: no {@link MountKind}); {@code null} in a {@link Candidate} means it can. */
    public enum Exclusion { NOT_HORSE, DEAD, BABY, NOT_TAME, NOT_SADDLED, RIDDEN, LEASHED, NOT_USABLE, TAKEN, OTHER_RIDER;

        /** The refusal key of {@code message.guardvillagersgarrison.order.<key>} for a horse the player picked. */
        public String refusal() {
            return switch (this) {
                case NOT_HORSE -> "horse_wrong_kind";
                case DEAD -> "horse_gone";
                case BABY -> "horse_baby";
                case NOT_TAME -> "horse_not_tame";
                case NOT_SADDLED -> "horse_not_saddled";
                case RIDDEN -> "horse_ridden";
                case LEASHED -> "horse_leashed";
                case NOT_USABLE -> "horse_not_yours";
                case TAKEN -> "horse_taken";
                case OTHER_RIDER -> "horse_other_rider";
            };
        }
    }

    /** One horse near the guard, as plain values. {@code exclusion} is null for an eligible horse. */
    public record Candidate(UUID horse, double distance, boolean linkedToThisGuard, @Nullable Exclusion exclusion, boolean backSeat) {
        public Candidate(UUID horse, double distance, boolean linkedToThisGuard, @Nullable Exclusion exclusion) {
            this(horse, distance, linkedToThisGuard, exclusion, false);
        }

        public boolean eligible() {
            return exclusion == null;
        }
    }

    /** The decision: a horse, or the refusal key of {@code message.guardvillagersgarrison.order.<key>}. */
    public record Choice(Optional<UUID> horse, String refusal) {
        public static Choice of(UUID horse) {
            return new Choice(Optional.of(horse), "");
        }

        public static Choice refused(String key) {
            return new Choice(Optional.empty(), key);
        }

        public boolean success() {
            return horse.isPresent();
        }
    }

    /**
     * The guard's own linked horse if it is eligible and in range, else the nearest eligible one. No horse in range at
     * all is {@code no_horse_nearby}; horses in range but none eligible is {@code horse_not_usable}.
     */
    public static Choice choose(List<Candidate> candidates, double radius) {
        Candidate best = null;
        boolean inRange = false;
        for (Candidate c : candidates) {
            if (c.distance() > radius) continue;
            inRange = true;
            if (!c.eligible()) continue;
            if (best == null || better(c, best)) best = c;
        }
        if (best != null) return Choice.of(best.horse());
        return Choice.refused(inRange ? "horse_not_usable" : "no_horse_nearby");
    }

    private static boolean better(Candidate c, Candidate best) {
        if (c.linkedToThisGuard() != best.linkedToThisGuard()) return c.linkedToThisGuard();
        // A free mount of its own before a back seat behind somebody else.
        if (c.backSeat() != best.backSeat()) return !c.backSeat();
        return c.distance() < best.distance();
    }

    /**
     * Whether a mount with {@code passengers} aboard has its back seat free for one more rider: a two-seater with exactly
     * one passenger, who is a guard or the ordering player himself. Whether the player may command that guard is the
     * server's to check ({@link #exclusion}).
     */
    public static boolean backSeatOpen(MountKind kind, int passengers, boolean onlyIsGuard, boolean onlyIsPlayer) {
        return kind.seats() >= 2 && passengers == 1 && (onlyIsGuard || onlyIsPlayer);
    }

    /** The mount has one rider and a free back seat for {@code guard} (not counting the guard itself). */
    public static boolean backSeatFree(@Nullable Guard guard, AbstractHorse horse, @Nullable Player player) {
        var rider = horse.getPassengers();
        if (rider.contains(guard)) return false;
        return MountKind.of(horse.getType()).filter(k -> backSeatOpen(k, rider.size(), rider.size() == 1 && rider.getFirst() instanceof Guard,
                rider.size() == 1 && player != null && rider.getFirst() == player)).isPresent();
    }

    /** The first reason this horse cannot be mounted by {@code guard} for {@code player}, or null. */
    public static @Nullable Exclusion exclusion(Guard guard, AbstractHorse horse, @Nullable ServerPlayer player) {
        Exclusion visible = visibleExclusion(guard, horse, player);
        if (visible != null) return visible;
        if (player != null && !usableBy(guard, horse, player)) return Exclusion.NOT_USABLE;
        // Only a guard the player may command shares its camel; anyone else's stays ridden.
        if (backSeatFree(guard, horse, player) && horse.getFirstPassenger() instanceof Guard front
                && player != null && !Authority.mayOrder(player, front, Order.MOUNT)) return Exclusion.RIDDEN;
        // Behind a guard: same owner and same settlement, else the order would hand one side's duty to the other.
        // The driver that is expected back sits in front again, so it is no back seat guest.
        if (backSeatFree(guard, horse, player) && horse.getFirstPassenger() instanceof Guard front && !Seats.expectedBack(guard, horse)
                && !HandOver.compatible(guard.getData(ModAttachments.GUARD_DUTY), front.getData(ModAttachments.GUARD_DUTY))) return Exclusion.OTHER_RIDER;
        if (takenByOther(guard, horse)) return Exclusion.TAKEN;
        return null;
    }

    /**
     * The part of {@link #exclusion} that a client can also see; the owner and other guards' horses are known to the server
     * only. {@code guard} is null when the client does not have it loaded.
     */
    public static @Nullable Exclusion visibleExclusion(@Nullable Guard guard, AbstractHorse horse, @Nullable Player player) {
        if (MountKind.of(horse.getType()).isEmpty()) return Exclusion.NOT_HORSE;
        if (!horse.isAlive()) return Exclusion.DEAD;
        if (horse.isBaby()) return Exclusion.BABY;
        if (!horse.isTamed()) return Exclusion.NOT_TAME;
        if (!horse.isSaddled()) return Exclusion.NOT_SADDLED;
        var rider = horse.getPassengers();
        if (!rider.isEmpty() && (guard == null || !rider.contains(guard)) && !backSeatFree(guard, horse, player)) return Exclusion.RIDDEN;
        var holder = horse.getLeashHolder();
        if (holder != null && (player == null || holder != player)) return Exclusion.LEASHED;
        return null;
    }

    /** No owner, the player is the owner, or (for a personal guard only) the owner trusts the player. */
    private static boolean usableBy(Guard guard, AbstractHorse horse, ServerPlayer player) {
        var ref = horse.getOwnerReference();
        if (ref == null) return true;
        UUID owner = ref.getUUID();
        if (owner.equals(player.getUUID())) return true;
        if (Authority.kindOf(guard) != io.github.linusx1402.garrison.model.GuardKind.PERSONAL) return false; // trust covers personal guards only
        return GarrisonData.get(player.level().getServer()).standing(owner).trusts(player.getUUID());
    }

    /** Another loaded guard is linked to it and wants to ride it. */
    private static boolean takenByOther(Guard guard, AbstractHorse horse) {
        int seats = MountKind.of(horse.getType()).map(MountKind::seats).orElse(1);
        int others = 0;
        for (Guard other : horse.level().getEntitiesOfClass(Guard.class, horse.getBoundingBox().inflate(GarrisonConfig.MOUNT_SEARCH_RADIUS.get() * 2.0))) {
            if (other == guard || !other.isAlive()) continue;
            MountLink link = Mounts.link(other);
            if (link.wantsMount() && link.horse().filter(horse.getUUID()::equals).isPresent() && ++others >= seats) return true;
        }
        return false;
    }

    /** Every horse-like entity within the radius of the guard (loaded chunks only), as candidates. */
    public static List<Candidate> candidates(Guard guard, @Nullable ServerPlayer player) {
        double radius = GarrisonConfig.MOUNT_SEARCH_RADIUS.get();
        AABB box = guard.getBoundingBox().inflate(radius);
        UUID linked = Mounts.link(guard).horse().orElse(null);
        List<Candidate> out = new ArrayList<>();
        if (!(guard.level() instanceof ServerLevel level)) return out;
        for (AbstractHorse horse : level.getEntitiesOfClass(AbstractHorse.class, box)) {
            boolean backSeat = backSeatFree(guard, horse, player);
            Exclusion exclusion = exclusion(guard, horse, player);
            // The Mount card only uses the back seat behind a guard it may sit behind (rule B), or behind the ordering player.
            if (exclusion == null && backSeat && horse.getFirstPassenger() instanceof Guard front && !HandOver.compatible(guard.getData(ModAttachments.GUARD_DUTY), front.getData(ModAttachments.GUARD_DUTY)) && !Seats.expectedBack(guard, horse)) exclusion = Exclusion.OTHER_RIDER;
            out.add(new Candidate(horse.getUUID(), Math.sqrt(horse.distanceToSqr(guard)),
                    horse.getUUID().equals(linked), exclusion, backSeat));
        }
        return out;
    }

    /** Looks the chosen horse up again (it may have gone since the order); loaded chunks only. */
    public static @Nullable AbstractHorse find(Guard guard, UUID horse) {
        if (!(guard.level() instanceof ServerLevel level)) return null;
        return level.getEntity(horse) instanceof AbstractHorse h ? h : null;
    }
}
