package io.github.linusx1402.garrison.support;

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
import io.github.linusx1402.garrison.worldgen.BuildingSpots;
import io.github.linusx1402.garrison.worldgen.GuardSpawns;
import java.util.ArrayList;
import java.util.Comparator;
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
        Set<UUID> tracked = new LinkedHashSet<>(saved.tracked());
        List<Guard> tagged = loadedBuildingGuards(level, settlement);
        tagged.forEach(guard -> tracked.add(guard.getUUID()));
        boolean marked = saved.marked() || !tagged.isEmpty();
        Set<UUID> present = present(data, settlement, tracked);
        tracked.retainAll(present);

        long interval = ReplenishRules.interval(minDays, maxDays, level.getRandom().nextDouble());
        ReplenishRules.Decision decision = ReplenishRules.decide(target, present.size(), saved.seen(), saved.nextDue(), now, interval);
        if (decision.action() == ReplenishRules.Action.ADOPT) {
            if (!marked) tracked.addAll(adopt(data, settlement, spots, target));
            present = present(data, settlement, tracked);
            decision = ReplenishRules.decide(target, present.size(), true, decision.nextDue(), now, interval);
        }
        Optional<Guard> spawned = Optional.empty();
        long nextDue = decision.nextDue();
        if (decision.action() == ReplenishRules.Action.SPAWN) {
            spawned = trySpawn(level, data, settlement, spots, now);
            spawned.ifPresent(g -> tracked.add(g.getUUID()));
            nextDue = ReplenishRules.afterSpawn(spawned.isPresent(), target - present.size(), nextDue, now, interval);
        }
        store.put(new Replenishing.Entry(settlement.id(), nextDue, decision.seen(), marked || spawned.isPresent(), tracked));
        return spawned;
    }

    private static List<Guard> loadedBuildingGuards(ServerLevel level, Settlement settlement) {
        int r = GarrisonConfig.SETTLEMENT_RADIUS.get();
        BlockPos c = settlement.center();
        AABB box = new AABB(c.getX() - r, level.getMinY(), c.getZ() - r, c.getX() + r + 1, level.getMaxY() + 1, c.getZ() + r + 1);
        return level.getEntitiesOfClass(Guard.class, box, g -> g.isAlive() && g.entityTags().contains(GuardNaming.BUILDING_TAG));
    }

    /** The tracked guards that are unowned members of the settlement on the roster (which has unloaded guards, not dead ones). */
    private static Set<UUID> present(GarrisonData data, Settlement settlement, Set<UUID> tracked) {
        Set<UUID> out = new LinkedHashSet<>();
        for (RosterEntry entry : data.members(settlement.id())) {
            if (entry.owner().isEmpty() && tracked.contains(entry.guard())) out.add(entry.guard());
        }
        return out;
    }

    /** A village from before the building tag existed: its untagged, unowned, unmounted members count, those nearest a spot first. */
    private static List<UUID> adopt(GarrisonData data, Settlement settlement, List<BuildingSpots.Spot> spots, int target) {
        List<RosterEntry> candidates = new ArrayList<>();
        for (RosterEntry e : data.members(settlement.id())) {
            if (e.owner().isEmpty() && !e.mounted() && e.lastPos().dimension().equals(settlement.dimension())) candidates.add(e);
        }
        candidates.sort(Comparator.comparingDouble(e -> spots.stream()
                .mapToDouble(s -> s.pos().distSqr(e.lastPos().pos())).min().orElse(Double.MAX_VALUE)));
        return candidates.stream().limit(target).map(RosterEntry::guard).toList();
    }

    private static Optional<Guard> trySpawn(ServerLevel level, GarrisonData data, Settlement settlement,
            List<BuildingSpots.Spot> spots, long now) {
        BlockPos centre = settlement.center();
        int r = GarrisonConfig.SETTLEMENT_RADIUS.get();
        AABB area = new AABB(centre.getX() - r, level.getMinY(), centre.getZ() - r, centre.getX() + r + 1, level.getMaxY() + 1, centre.getZ() + r + 1);
        if (level.getEntitiesOfClass(Villager.class, area, LivingEntity::isAlive).isEmpty()) return Optional.empty();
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
