package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.ai.Mounts;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.MountLink;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Which horse a guard goes to for the Mount order. {@link #choose} is the pure decision over {@link Candidate}s; the
 * rest reads the loaded world (never loads a chunk). Spec section 4.
 */
public final class HorseChoice {
    private HorseChoice() {}

    /** Why a horse cannot be mounted; {@code null} in a {@link Candidate} means it can. */
    public enum Exclusion { NOT_HORSE, DEAD, BABY, NOT_TAME, NOT_SADDLED, RIDDEN, LEASHED, NOT_USABLE, TAKEN;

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
            };
        }
    }

    /** One horse near the guard, as plain values. {@code exclusion} is null for an eligible horse. */
    public record Candidate(UUID horse, double distance, boolean linkedToThisGuard, @Nullable Exclusion exclusion) {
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
        return c.distance() < best.distance();
    }

    /** The first reason this horse cannot be mounted by {@code guard} for {@code player}, or null. */
    public static @Nullable Exclusion exclusion(Guard guard, AbstractHorse horse, @Nullable ServerPlayer player) {
        Exclusion visible = visibleExclusion(guard, horse, player);
        if (visible != null) return visible;
        if (player != null && !usableBy(guard, horse, player)) return Exclusion.NOT_USABLE;
        if (takenByOther(guard, horse)) return Exclusion.TAKEN;
        return null;
    }

    /**
     * The part of {@link #exclusion} that a client can also see; the owner and other guards' horses are known to the server
     * only. {@code guard} is null when the client does not have it loaded.
     */
    public static @Nullable Exclusion visibleExclusion(@Nullable Guard guard, AbstractHorse horse, @Nullable Player player) {
        if (horse.getType() != EntityTypes.HORSE) return Exclusion.NOT_HORSE;
        if (!horse.isAlive()) return Exclusion.DEAD;
        if (horse.isBaby()) return Exclusion.BABY;
        if (!horse.isTamed()) return Exclusion.NOT_TAME;
        if (!horse.isSaddled()) return Exclusion.NOT_SADDLED;
        var rider = horse.getPassengers();
        if (!rider.isEmpty() && (guard == null || !rider.contains(guard))) return Exclusion.RIDDEN;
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
        for (Guard other : horse.level().getEntitiesOfClass(Guard.class, horse.getBoundingBox().inflate(GarrisonConfig.MOUNT_SEARCH_RADIUS.get() * 2.0))) {
            if (other == guard || !other.isAlive()) continue;
            MountLink link = Mounts.link(other);
            if (link.wantsMount() && link.horse().filter(horse.getUUID()::equals).isPresent()) return true;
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
            out.add(new Candidate(horse.getUUID(), Math.sqrt(horse.distanceToSqr(guard)),
                    horse.getUUID().equals(linked), exclusion(guard, horse, player)));
        }
        return out;
    }

    /** Looks the chosen horse up again (it may have gone since the order); loaded chunks only. */
    public static @Nullable AbstractHorse find(Guard guard, UUID horse) {
        if (!(guard.level() instanceof ServerLevel level)) return null;
        return level.getEntity(horse) instanceof AbstractHorse h ? h : null;
    }
}
