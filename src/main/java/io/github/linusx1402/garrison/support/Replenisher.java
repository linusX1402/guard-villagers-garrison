package io.github.linusx1402.garrison.support;

import io.github.linusx1402.garrison.settlement.Memberships;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.data.Replenishing;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.naming.GuardNaming;
import io.github.linusx1402.garrison.rules.ReplenishRules;
import io.github.linusx1402.garrison.settlement.Caps;
import io.github.linusx1402.garrison.settlement.Zone;
import io.github.linusx1402.garrison.worldgen.BuildingSpots;
import io.github.linusx1402.garrison.worldgen.GuardSpawns;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Brings back the guards of barracks, guard towers and armouries that died or were recruited: one per village at a time,
 * after a random 1 to 2 days (config). Only runs for villages whose chunks are loaded; never loads a chunk. The rules are in
 * {@link ReplenishRules}, the spots in {@link BuildingSpots}.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class Replenisher {
    /** Ticks between two scans of one village. */
    public static final int SCAN_TICKS = 200;
    private static final int NEAR_GUARD = 4;

    private Replenisher() {}

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (ReplenishRules.off(GarrisonConfig.REPLENISH_MIN_DAYS.get(), GarrisonConfig.REPLENISH_MAX_DAYS.get())) return;
        ServerLevel overworld = server.getLevel(Level.OVERWORLD);
        if (overworld == null) return;
        long now = overworld.getGameTime();
        GarrisonData data = GarrisonData.get(server);
        if (now % SCAN_TICKS == 0) {
            Set<UUID> ids = new HashSet<>();
            data.settlements().forEach(s -> ids.add(s.id()));
            Replenishing.get(server).retainOnly(ids);
        }
        for (Settlement settlement : List.copyOf(data.settlements())) {
            if (Math.floorMod(now + settlement.id().hashCode(), SCAN_TICKS) != 0) continue;
            try {
                scan(server, settlement, now);
            } catch (RuntimeException e) {
                com.mojang.logging.LogUtils.getLogger().error("Could not replenish guards of {}", settlement.id(), e);
            }
        }
    }

    /**
     * One scan of one settlement at game time {@code now}. Returns the guard it spawned, if any. Public so a test can run a
     * scan at a chosen time.
     */
    public static Optional<Guard> scan(MinecraftServer server, Settlement settlement, long now) {
        int minDays = GarrisonConfig.REPLENISH_MIN_DAYS.get(), maxDays = GarrisonConfig.REPLENISH_MAX_DAYS.get();
        if (ReplenishRules.off(minDays, maxDays)) return Optional.empty();
        ServerLevel level = server.getLevel(settlement.dimension());
        BlockPos centre = settlement.center();
        if (level == null || level.getChunkSource().getChunkNow(centre.getX() >> 4, centre.getZ() >> 4) == null) return Optional.empty();
        GarrisonData data = GarrisonData.get(server);
        Optional<List<BuildingSpots.Spot>> found = BuildingSpots.of(level, data, settlement);
        if (found.isEmpty()) return Optional.empty(); // unknown, not zero: leave the saved state alone
        List<BuildingSpots.Spot> spots = found.get();
        int target = spots.size();
        if (target == 0) return Optional.empty();

        Replenishing store = Replenishing.get(server);
        Replenishing.Entry saved = store.entry(settlement.id());
        // Loaded ones count even before their first tick puts them on the roster.
        Set<UUID> loaded = new LinkedHashSet<>();
        for (Guard guard : loadedBuildingGuards(level, data, settlement)) loaded.add(guard.getUUID());
        Set<UUID> tracked = new LinkedHashSet<>(saved.tracked());
        tracked.retainAll(unownedMembers(data, settlement));
        tracked.addAll(loaded);
        int present = tracked.size();

        long interval = ReplenishRules.interval(minDays, maxDays, level.getRandom().nextDouble());
        ReplenishRules.Decision decision = ReplenishRules.decide(target, present, saved.seen(),
                ReplenishRules.clamped(saved.nextDue(), now, minDays, maxDays), now, interval);
        Optional<Guard> spawned = Optional.empty();
        long nextDue = decision.nextDue();
        if (decision.action() == ReplenishRules.Action.SPAWN) {
            spawned = trySpawn(level, data, settlement, spots, now);
            spawned.ifPresent(g -> tracked.add(g.getUUID()));
            nextDue = ReplenishRules.afterSpawn(spawned.isPresent(), target - present, nextDue, now, interval);
        }
        store.put(new Replenishing.Entry(settlement.id(), nextDue, decision.seen(), tracked));
        return spawned;
    }

    /** The loaded building guards without an owner that belong to the settlement, or will on their first tick. */
    private static List<Guard> loadedBuildingGuards(ServerLevel level, GarrisonData data, Settlement settlement) {
        AABB box = claimBox(level, data, settlement);
        if (box == null) return List.of();
        return level.getEntitiesOfClass(Guard.class, box, g -> {
            if (!g.isAlive() || data.zoneAt(level.dimension(), g.blockPosition(), settlement.id()) != Zone.INSIDE || !g.entityTags().contains(GuardNaming.BUILDING_TAG) || g.entityTags().contains(GuardNaming.STABLE_TAG)) return false;
            GuardDuty duty = g.getData(ModAttachments.GUARD_DUTY);
            return duty.owner().isEmpty() && (Memberships.isMemberOf(duty, settlement.id()) || duty.membership().pendingVillage());
        });
    }

    /** Bounding box (full height) of the settlement's claimed chunks, or null for a settlement without land. */
    private static @org.jspecify.annotations.Nullable AABB claimBox(ServerLevel level, GarrisonData data, Settlement settlement) {
        var land = data.land(settlement.id());
        if (land.isEmpty() || land.get().chunks().isEmpty()) return null;
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (net.minecraft.world.level.ChunkPos c : land.get().chunks()) {
            minX = Math.min(minX, c.x());
            minZ = Math.min(minZ, c.z());
            maxX = Math.max(maxX, c.x());
            maxZ = Math.max(maxZ, c.z());
        }
        return new AABB(minX << 4, level.getMinY(), minZ << 4, (maxX + 1) << 4, level.getMaxY() + 1, (maxZ + 1) << 4);
    }

    /** The unowned members on the roster, which has unloaded guards but no dead ones. */
    private static Set<UUID> unownedMembers(GarrisonData data, Settlement settlement) {
        Set<UUID> out = new HashSet<>();
        for (RosterEntry entry : data.members(settlement.id())) if (entry.owner().isEmpty()) out.add(entry.guard());
        return out;
    }

    private static Optional<Guard> trySpawn(ServerLevel level, GarrisonData data, Settlement settlement,
            List<BuildingSpots.Spot> spots, long now) {
        BlockPos centre = settlement.center();
        AABB area = claimBox(level, data, settlement);
        if (area == null || level.getEntitiesOfClass(Villager.class, area,
                v -> v.isAlive() && data.zoneAt(level.dimension(), v.blockPosition(), settlement.id()) == Zone.INSIDE).isEmpty()) return Optional.empty();
        if (ClericRaid.ongoing(level, centre) || !Caps.settlementRoom(data, settlement)) return Optional.empty();

        List<BuildingSpots.Spot> good = new ArrayList<>();
        for (BuildingSpots.Spot spot : spots) {
            if (usable(level, spot.pos()) && !ClericRaid.ongoing(level, spot.pos())) good.add(spot);
        }
        if (good.isEmpty()) return Optional.empty();
        List<BuildingSpots.Spot> apart = good.stream().filter(s -> level.getEntitiesOfClass(Guard.class,
                new AABB(s.pos()).inflate(NEAR_GUARD), g -> g.isAlive() && g.entityTags().contains(GuardNaming.BUILDING_TAG)).isEmpty()).toList();
        List<BuildingSpots.Spot> from = apart.isEmpty() ? good : apart;
        BuildingSpots.Spot pick = from.get(level.getRandom().nextInt(from.size()));
        Guard guard = GuardSpawns.replacement(level, pick.pos(), level.getRandom(), pick.armoury(), settlement);
        if (guard == null) return Optional.empty();
        Rosters.update(guard);
        return Optional.of(guard);
    }

    /** Entity ticking, no player close, a solid floor, two free blocks without fluid and no guard in it. */
    static boolean usable(ServerLevel level, BlockPos pos) {
        if (!level.isPositionEntityTicking(pos)) return false;
        int clear = GarrisonConfig.REPLENISH_CLEAR_RADIUS.get();
        if (clear > 0) {
            for (ServerPlayer player : level.players()) {
                if (!player.isSpectator() && player.distanceToSqr(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5) <= (double) clear * clear) return false;
            }
        }
        BlockPos below = pos.below();
        BlockState floor = level.getBlockState(below);
        if (!floor.getFluidState().isEmpty() || floor.getCollisionShape(level, below).isEmpty()
                || floor.getCollisionShape(level, below).max(Direction.Axis.Y) < 0.5) return false;
        for (BlockPos p : new BlockPos[] {pos, pos.above()}) {
            BlockState s = level.getBlockState(p);
            if (!s.getCollisionShape(level, p).isEmpty() || !s.getFluidState().isEmpty()) return false;
        }
        return level.getEntitiesOfClass(Guard.class, new AABB(pos).expandTowards(0, 1, 0), LivingEntity::isAlive).isEmpty();
    }
}
