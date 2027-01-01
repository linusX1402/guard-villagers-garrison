package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.FoodRules;
import io.github.linusx1402.garrison.rules.FoodRules.Candidate;
import io.github.linusx1402.garrison.store.GuardStore;
import io.github.linusx1402.garrison.store.StoreUses;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * A guard with no target whose store has room and holds no food walks to a farmer or fisherman within
 * {@link FoodRules#RANGE} that sells or carries food (see {@link SupplierStock}) and gets a few of the best. A guard
 * with a bow or crossbow whose store holds no tipped arrows does the same with a fletcher: the tipped arrows it sells,
 * else a few from the village's biome table. Gifts go into the guard's store, never into its hands. Sold goods are free;
 * only carried food leaves the villager. One gift of each kind per guard per day: the cooldowns are
 * the {@code FOOD_READY_AT} and {@code ARROWS_READY_AT} attachments, so they survive a reload and only start when
 * something was really inserted. Villagers outside the guard's duty zone are skipped, and a guard that follows, holds
 * or is stuck stays put.
 */
final class GuardFoodGoal extends Goal {
    private static final int CHECK_TICKS = 40;
    private static final int TIMEOUT_TICKS = 300;
    /** Retry delay after a trip that failed (no path, timeout, nothing inserted). */
    private static final int FAILED_RETRY_TICKS = 600;
    private static final double SPEED = 0.6;
    private static final int REPATH_TICKS = 20;
    private static final double REACH_Y = 1.5;
    private static final int RECENTLY_HURT_TICKS = 100;
    private static final String[] ARROW_BIOMES = {"plains", "desert", "savanna", "snowy", "taiga"};

    private final Guard guard;
    private long blockedUntil = Long.MIN_VALUE;
    private @Nullable Villager villager;
    private boolean wantFood;
    private boolean wantArrows;
    private int ticks;
    private boolean failed;
    /** Suppliers whose last trip failed, with the game time until which they are skipped. Not saved. */
    private final Map<UUID, Long> failedSuppliers = new HashMap<>();
    private static final int FAILED_SUPPLIER_TICKS = 4800;
    private static final int MAX_ARROW_ROLLS = 8;

    GuardFoodGoal(Guard guard) {
        this.guard = guard;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    private static String professionOf(Villager v) {
        return v.getVillagerData().profession().unwrapKey().map(k -> k.identifier().getPath()).orElse("none");
    }

    private boolean ranged() {
        ItemStack main = guard.getMainHandItem();
        return main.is(Items.BOW) || main.is(Items.CROSSBOW);
    }

    @Override
    public boolean canUse() {
        if (RetreatState.isRetreating(guard)) return false;
        if (!(guard.level() instanceof ServerLevel level) || !guard.isAlive()) return false;
        if ((guard.tickCount + guard.getId()) % CHECK_TICKS != 0) return false;
        long now = level.getGameTime();
        if (now < blockedUntil) return false;
        failedSuppliers.values().removeIf(t -> t <= now);
        GuardStore store = GuardStore.of(guard);
        boolean room = store.canInsert(new ItemStack(Items.BREAD));
        wantFood = FoodRules.ready(now, guard.getData(ModAttachments.FOOD_READY_AT))
                && FoodRules.needsFood(store.find(StoreUses.FOOD) >= 0, room);
        int perDay = GarrisonConfig.FLETCHER_ARROWS_PER_DAY.get();
        wantArrows = FoodRules.ready(now, guard.getData(ModAttachments.ARROWS_READY_AT))
                && FoodRules.needsArrows(ranged(), perDay, store.find(StoreUses.TIPPED_ARROW) >= 0, store.canInsert(new ItemStack(Items.TIPPED_ARROW)));
        if (!wantFood && !wantArrows) return false;
        if (!guard.onGround() || guard.isInWater()) return false;
        if (guard.getTarget() != null || guard.isPassenger() || guard.isFollowing() || guard.isUsingItem()
                || guard.interacting || guard.isPatrolling() || DutyState.isHoldingForLeader(guard)
                || DutyState.of(guard).isStuck()) return false;
        if (guard.getLastHurtByMobTimestamp() != 0 && guard.tickCount - guard.getLastHurtByMobTimestamp() < RECENTLY_HURT_TICKS) return false;
        villager = findVillager(level);
        // Only walk to a villager there is a way to; a pathless target would be retried at every check.
        if (villager != null && !near() && guard.getNavigation().createPath(villager, 0) == null) {
            failedSuppliers.put(villager.getUUID(), now + FAILED_SUPPLIER_TICKS);
            blockedUntil = now + FAILED_RETRY_TICKS;
            villager = null;
        }
        return villager != null;
    }

    private @Nullable Villager findVillager(ServerLevel level) {
        DutyZone zone = DutyState.of(guard).activeZone(guard);
        double r = FoodRules.RANGE;
        List<Villager> found = level.getEntitiesOfClass(Villager.class, guard.getBoundingBox().inflate(r, 8, r),
                v -> v.isAlive() && !v.isBaby() && failedSuppliers.getOrDefault(v.getUUID(), 0L) <= level.getGameTime());
        List<Candidate> candidates = new ArrayList<>(found.size());
        for (Villager v : found) {
            boolean inZone = zone == null || zone.contains(v.blockPosition());
            double distanceSq = v.distanceToSqr(guard);
            String profession = professionOf(v);
            // Offers are only read for a farmer or fisherman that is in range and zone, and only when food is wanted.
            boolean hasFood = wantFood && inZone && distanceSq <= r * r && FoodRules.givesFood(profession) && SupplierStock.hasFood(v);
            candidates.add(new Candidate(profession, distanceSq, inZone, hasFood));
        }
        int index = FoodRules.pick(candidates, r, wantFood, wantArrows);
        return index < 0 ? null : found.get(index);
    }

    @Override
    public boolean canContinueToUse() {
        return guard.isAlive() && guard.getTarget() == null && !failed && ticks < TIMEOUT_TICKS && villager != null
                && villager.isAlive() && GuardStore.of(guard).canInsert(new ItemStack(Items.BREAD));
    }

    @Override
    public void start() {
        ticks = 0;
        failed = false;
        if (!guard.getNavigation().moveTo(villager, SPEED) && !near()) failed = true;
    }

    private boolean near() {
        return Math.abs(guard.getX() - villager.getX()) <= FoodRules.REACH && Math.abs(guard.getZ() - villager.getZ()) <= FoodRules.REACH
                && Math.abs(guard.getY() - villager.getY()) <= REACH_Y;
    }

    @Override
    public void tick() {
        ticks++;
        guard.getLookControl().setLookAt(villager, 30.0F, 30.0F);
        if (near()) {
            give();
            return;
        }
        if (guard.getNavigation().isDone() && ticks % REPATH_TICKS == 0 && !guard.getNavigation().moveTo(villager, SPEED)) failed = true;
    }

    private void give() {
        ServerLevel level = (ServerLevel) guard.level();
        String profession = professionOf(villager);
        boolean inserted;
        if (wantArrows && FoodRules.givesArrows(profession)) {
            inserted = giveArrows(level);
            if (inserted) guard.setData(ModAttachments.ARROWS_READY_AT, level.getGameTime() + FoodRules.COOLDOWN_TICKS);
        } else if (wantFood) {
            inserted = giveFood(profession);
            if (inserted) guard.setData(ModAttachments.FOOD_READY_AT, level.getGameTime() + FoodRules.COOLDOWN_TICKS);
        } else {
            inserted = false;
        }
        if (!inserted) {
            failed = true;
            return;
        }
        villager.getLookControl().setLookAt(guard, 30.0F, 30.0F);
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, guard.getX(), guard.getY() + 1.2, guard.getZ(), 3, 0.3, 0.3, 0.3, 0.0);
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, villager.getX(), villager.getY() + 1.2, villager.getZ(), 3, 0.3, 0.3, 0.3, 0.0);
        villager = null;
    }

    /** Puts the best food the villager sells or carries into the store; true when at least one item went in. */
    private boolean giveFood(String profession) {
        return FoodRules.givesFood(profession) && SupplierStock.giveFood(villager, GuardStore.of(guard)) > 0;
    }

    /** A fletcher that sells tipped arrows gives only that kind; any other rolls the biome's table. */
    private boolean giveArrows(ServerLevel level) {
        ItemStack sold = SupplierStock.soldTippedArrow(villager, guard.getRandom());
        if (sold == null) return giveBiomeArrows(level);
        int perDay = GarrisonConfig.FLETCHER_ARROWS_PER_DAY.get();
        int left = GuardStore.of(guard).insert(sold.copyWithCount(Math.min(perDay, sold.getMaxStackSize()))).getCount();
        return left < Math.min(perDay, sold.getMaxStackSize());
    }

    /** Rolls the biome's table, keeps the arrows, trims them to the daily amount and stores them. */
    private boolean giveBiomeArrows(ServerLevel level) {
        int remaining = GarrisonConfig.FLETCHER_ARROWS_PER_DAY.get();
        LootTable table = level.getServer().reloadableRegistries().getLootTable(arrowTable());
        LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(villager.blockPosition()))
                .create(LootContextParamSets.CHEST);
        GuardStore store = GuardStore.of(guard);
        boolean inserted = false;
        for (int roll = 0; roll < MAX_ARROW_ROLLS && remaining > 0; roll++) {
            for (ItemStack rolled : table.getRandomItems(params, guard.getRandom())) {
                if (!StoreUses.TIPPED_ARROW.matches(rolled)) continue;
                int give = FoodRules.arrowsToGive(rolled.getCount(), remaining);
                if (give <= 0) break;
                ItemStack part = rolled.copyWithCount(give);
                int left = store.insert(part).getCount();
                remaining -= give - left;
                inserted |= left < give;
                if (left > 0) return inserted;
            }
        }
        return inserted;
    }

    private ResourceKey<LootTable> arrowTable() {
        String type = villager.getVillagerData().type().unwrapKey().map(k -> k.identifier().getPath()).orElse("plains");
        String biome = "plains";
        for (String known : ARROW_BIOMES) if (known.equals(type)) biome = known;
        return ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "village/tipped_arrows/" + biome));
    }

    @Override
    public void stop() {
        guard.getNavigation().stop();
        if (villager != null && guard.level() instanceof ServerLevel level && (failed || ticks >= TIMEOUT_TICKS)) {
            failedSuppliers.put(villager.getUUID(), level.getGameTime() + FAILED_SUPPLIER_TICKS);
            blockedUntil = Math.max(blockedUntil, level.getGameTime() + FAILED_RETRY_TICKS);
        }
        villager = null;
    }
}
