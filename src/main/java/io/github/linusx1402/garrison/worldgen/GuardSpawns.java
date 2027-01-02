package io.github.linusx1402.garrison.worldgen;

import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.GuardDuties;
import io.github.linusx1402.garrison.enchant.HorseArmourEnchants;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.mixin.basemod.GuardAccessor;
import io.github.linusx1402.garrison.rules.MountKind;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.slf4j.Logger;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;
import tallestegg.guardvillagers.loot_tables.GuardLootTables;

/**
 * Spawns guards while village pieces are placed (called from {@code SinglePoolElementMixin}).
 *
 * <ul>
 *   <li>Village guards: when the town centre of a plains, desert, savanna, taiga or snowy village is placed,
 *       {@code villageGuards} guards (config) stand on free ground spots spread around the centre of that piece.
 *       Zombie villages are skipped; their town centres have no iron golem piece, so the base mod never put guards
 *       there either. This replaces the base mod's spawn, see {@link BaseGuardSpawns}.</li>
 *   <li>Building guards: every {@value #MARKER} data marker of a garrison building becomes one guard with the gear of
 *       the loot table {@code guardvillagersgarrison:entities/building_guard}, and the marker spot becomes air.</li>
 * </ul>
 *
 * <p>Mounted guards are placed by {@link VillageMountedGuards} once a village's pieces are in place; it calls
 * {@link #spawnMountedGuard}.
 *
 * <p>A piece is placed once per chunk it touches, always with that chunk as {@code chunkBB}. Every spot is therefore
 * worked out from the piece alone (same result in every chunk) and a guard is only spawned in the call whose chunk
 * contains its spot, so each guard exists exactly once. Spawning follows the vanilla worldgen pattern used by the
 * base mod: create against the server level, {@code finalizeSpawn} with the region, add to the region.
 */
public final class GuardSpawns {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final String MARKER = GarrisonMod.MOD_ID + ":guard_spawn";
    public static final ResourceKey<LootTable> BUILDING_GEAR =
            ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "entities/building_guard"));
    /** Armour only: 1% per slot for diamond, rolled over the building roll for guards of an armoury. */
    public static final ResourceKey<LootTable> ARMOURY_GEAR =
            ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "entities/armoury_guard"));
    private static final ResourceKey<LootTable> MOUNTED_GEAR =
            ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "entities/mounted_guard"));
    private static final ResourceKey<LootTable> CAMEL_GUNNER_GEAR =
            ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "entities/camel_gunner"));
    private static final ResourceKey<LootTable> MOUNTED_HORSE_GEAR =
            ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "entities/mounted_guard_horse"));
    private static final Pattern TOWN_CENTRE = Pattern.compile("village/(plains|desert|savanna|taiga|snowy)/town_centers/.+");

    private GuardSpawns() {}

    /** How many guards a garrison building brings: one per {@link #MARKER} data marker in its template. */
    public static int markerCount(StructureTemplate template) {
        return (int) template.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), Blocks.STRUCTURE_BLOCK).stream()
                .filter(b -> b.nbt() != null && MARKER.equals(b.nbt().getStringOr("metadata", ""))).count();
    }

    public static void afterPlace(SinglePoolElement element, Identifier template, StructureTemplateManager templates,
            WorldGenLevel level, BlockPos position, Rotation rotation, BoundingBox chunkBB) {
        try {
            if (template.getNamespace().equals(GarrisonMod.MOD_ID)) {
                buildingGuards(element, templates, level, position, rotation, chunkBB, template.getPath().matches(".*/armoury(_[0-9]+)?"));
            } else if (template.getNamespace().equals(Identifier.DEFAULT_NAMESPACE) && TOWN_CENTRE.matcher(template.getPath()).matches()) {
                villageGuards(element.getBoundingBox(templates, position, rotation), level, chunkBB);
            }
        } catch (RuntimeException e) {
            // never break world generation over a guard
            LOGGER.error("Could not spawn guards for {} at {}", template, position, e);
        }
    }

    // ------------------------------------------------------------------ garrison buildings

    private static void buildingGuards(SinglePoolElement element, StructureTemplateManager templates, WorldGenLevel level,
            BlockPos position, Rotation rotation, BoundingBox chunkBB, boolean armoury) {
        for (StructureTemplate.StructureBlockInfo marker : element.getDataMarkers(templates, position, rotation, true)) {
            if (marker.nbt() == null || !MARKER.equals(marker.nbt().getStringOr("metadata", ""))) continue;
            BlockPos pos = marker.pos();
            if (!chunkBB.isInside(pos)) continue;
            // The template's structure block is never placed; whatever stood here before goes.
            if (!level.getBlockState(pos).isAir()) level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            RandomSource random = RandomSource.create(pos.asLong() ^ level.getSeed());
            spawn(level, pos, random, true, armoury);
        }
    }

    // ------------------------------------------------------------------ village town centres

    private static void villageGuards(BoundingBox piece, WorldGenLevel level, BoundingBox chunkBB) {
        int count = GarrisonConfig.VILLAGE_GUARDS.get();
        if (count <= 0 || !piece.intersects(chunkBB)) return;
        BoundingBox part = intersection(piece, chunkBB);
        // the same seed in every chunk of this piece
        RandomSource layout = RandomSource.create(piece.minX() * 341873128712L ^ piece.minZ() * 132897987541L ^ level.getSeed());
        double angle0 = layout.nextDouble() * Math.PI * 2;
        double cx = (piece.minX() + piece.maxX() + 1) / 2.0, cz = (piece.minZ() + piece.maxZ() + 1) / 2.0;
        double radius = Math.clamp(Math.min(piece.getXSpan(), piece.getZSpan()) / 2.0 - 1.5, 1.0, 4.0);
        Set<BlockPos> used = new HashSet<>();
        for (int i = 0; i < count; i++) {
            double a = angle0 + Math.PI * 2 * i / count;
            int tx = Mth.floor(cx + Math.cos(a) * radius), tz = Mth.floor(cz + Math.sin(a) * radius);
            if (!chunkBB.isInside(tx, chunkBB.minY(), tz)) continue; // another chunk of this piece spawns it
            BlockPos spot = findSpot(level, part, tx, tz, piece.minY(), piece.maxY() + 1, used);
            if (spot == null) {
                LOGGER.debug("No free spot for village guard {} near {} {}", i, tx, tz);
                continue;
            }
            used.add(spot);
            spawn(level, spot, RandomSource.create(spot.asLong() ^ level.getSeed()), false);
        }
    }

    /** Nearest standing spot to (tx, tz) inside {@code area}, searched in growing squares. */
    private static BlockPos findSpot(WorldGenLevel level, BoundingBox area, int tx, int tz, int minY, int maxY, Set<BlockPos> used) {
        int reach = Math.max(area.getXSpan(), area.getZSpan());
        for (int r = 0; r <= reach; r++) {
            for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                int x = tx + dx, z = tz + dz;
                if (x < area.minX() || x > area.maxX() || z < area.minZ() || z > area.maxZ()) continue;
                BlockPos spot = lowestStandable(level, x, z, minY, maxY);
                if (spot != null && !used.contains(spot)) return spot;
            }
        }
        return null;
    }

    /** First position from the bottom of the piece up with solid footing and room for a two block tall guard. */
    private static BlockPos lowestStandable(WorldGenLevel level, int x, int z, int minY, int maxY) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = minY; y <= maxY; y++) {
            p.set(x, y - 1, z);
            BlockState below = level.getBlockState(p);
            if (!below.getFluidState().isEmpty()) continue;
            VoxelShape floor = below.getCollisionShape(level, p);
            if (floor.isEmpty() || floor.max(Direction.Axis.Y) < 0.5 || floor.max(Direction.Axis.Y) > 1.0) continue;
            if (isFree(level, p.set(x, y, z)) && isFree(level, p.set(x, y + 1, z))) return new BlockPos(x, y, z);
        }
        return null;
    }

    private static boolean isFree(WorldGenLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getCollisionShape(level, pos).isEmpty() && state.getFluidState().isEmpty();
    }

    private static BoundingBox intersection(BoundingBox a, BoundingBox b) {
        return new BoundingBox(Math.max(a.minX(), b.minX()), Math.max(a.minY(), b.minY()), Math.max(a.minZ(), b.minZ()),
                Math.min(a.maxX(), b.maxX()), Math.min(a.maxY(), b.maxY()), Math.min(a.maxZ(), b.maxZ()));
    }

    // ------------------------------------------------------------------ the guard

    /** Creates, initialises and adds one guard standing on {@code pos}; building guards get the better gear. */
    public static Guard spawn(WorldGenLevel level, BlockPos pos, RandomSource random, boolean buildingGear) {
        return spawn(level, pos, random, buildingGear, false);
    }

    /** As above; {@code armoury} (only with building gear) gives the 1% diamond roll of an armoury guard. */
    public static Guard spawn(WorldGenLevel level, BlockPos pos, RandomSource random, boolean buildingGear, boolean armoury) {
        Guard guard = createGuard(level, Vec3.atBottomCenterOf(pos), random.nextFloat() * 360f);
        if (guard == null) return null;
        if (buildingGear) applyBuildingGear(guard, level.getLevel(), random.nextLong(), armoury);
        joinVillage(guard);
        level.addFreshEntityWithPassengers(guard);
        return guard;
    }

    /**
     * A replacement for a lost building guard, on the live server thread: the gear of its building ({@code armoury} included, the
     * building tag too), a name in the village style and membership of {@code settlement}. Its home and role come from the normal
     * duty rules on its first ticks, as for a worldgen guard. Returns null if it could not be created.
     */
    public static Guard replacement(ServerLevel level, BlockPos pos, RandomSource random, boolean armoury,
            io.github.linusx1402.garrison.model.Settlement settlement) {
        Guard guard = createGuard(level, Vec3.atBottomCenterOf(pos), random.nextFloat() * 360f);
        if (guard == null) return null;
        applyBuildingGear(guard, level, random.nextLong(), armoury);
        GuardDuties.initial(guard, io.github.linusx1402.garrison.settlement.Memberships.joined(GuardDuty.UNASSIGNED, settlement.id(),
                io.github.linusx1402.garrison.ai.Rosters.now(level.getServer())));
        io.github.linusx1402.garrison.naming.GuardNaming.nameIfUnnamed(guard);
        level.addFreshEntityWithPassengers(guard);
        return guard.isAddedToLevel() ? guard : null; // another mod may refuse it
    }


    /**
     * Creates and adds one mounted village guard: a tamed, saddled, armoured horse without an owner, and a guard with a
     * spear on it. The only place where a mounted guard is built.
     *
     * @param pos bottom centre of the horse
     * @param mount only {@link MountKind#HORSE} is built here; other kinds give empty
     * @param yaw the way horse and guard face
     * @return the guard, or empty (and nothing added) if it could not be built
     */
    public static Optional<Guard> spawnMountedGuard(WorldGenLevel level, Vec3 pos, float yaw, MountKind mount, RandomSource random) {
        if (mount != MountKind.HORSE) {
            LOGGER.warn("Cannot spawn a mounted guard on a {} at {}", mount, pos);
            return Optional.empty();
        }
        ServerLevel server = level.getLevel();
        Horse horse = EntityTypes.HORSE.create(server, EntitySpawnReason.STRUCTURE);
        Guard guard = horse == null ? null : createGuard(level, pos, yaw);
        if (guard == null) {
            LOGGER.warn("Could not create a mounted guard at {}", pos);
            return Optional.empty();
        }
        horse.snapTo(pos.x, pos.y, pos.z, yaw, 0f);
        horse.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(pos)), EntitySpawnReason.STRUCTURE, null);
        horse.setTamed(true);
        horse.setAge(0);
        horse.setYHeadRot(yaw);
        horse.setYBodyRot(yaw);
        // Both keep the normal drop chance, so they cannot be farmed.
        horse.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        horse.setItemSlot(EquipmentSlot.BODY, rollHorseArmour(horse, level, pos, random));

        applyMountedGear(guard, server, random.nextLong());
        joinVillage(guard);
        guard.setData(ModAttachments.MOUNT, new MountLink(Optional.of(horse.getUUID()), true, 0L));
        // before adding: during world generation an entity is saved, passengers included, the moment it is added
        if (!guard.startRiding(horse, true, false)) {
            LOGGER.warn("Mounted guard could not mount its horse at {}", pos);
            return Optional.empty();
        }
        level.addFreshEntityWithPassengers(horse);
        return Optional.of(guard);
    }

    /**
     * Creates a loose adult camel at {@code pos}, persistent, with no owner and no saddle, not yet added. Null if it could not
     * be created. The base of {@link #spawnCamelPair} and of the stable's wild camel.
     */
    public static Camel createCamel(WorldGenLevel level, Vec3 pos, float yaw) {
        Camel camel = EntityTypes.CAMEL.create(level.getLevel(), EntitySpawnReason.STRUCTURE);
        if (camel == null) return null;
        camel.snapTo(pos.x, pos.y, pos.z, yaw, 0f);
        camel.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(pos)), EntitySpawnReason.STRUCTURE, null);
        camel.setAge(0);
        camel.setPersistenceRequired();
        camel.setYHeadRot(yaw);
        camel.setYBodyRot(yaw);
        return camel;
    }

    /**
     * Creates and adds a village camel with two guards: a driver with a spear in front and a gunner with a crossbow behind,
     * on a saddled, unarmoured, adult camel without an owner. Both are village members and linked to the camel (the second
     * link has the gunner flag), and both count against the settlement cap. Runs on worldgen threads: no world data.
     *
     * @param pos bottom centre of the camel
     * @param yaw the way camel and guards face
     * @return driver first, then gunner; empty (and nothing added) if the pair could not be built
     */
    public static List<Guard> spawnCamelPair(WorldGenLevel level, Vec3 pos, float yaw, RandomSource random) {
        ServerLevel server = level.getLevel();
        Camel camel = createCamel(level, pos, yaw);
        Guard driver = camel == null ? null : createGuard(level, pos, yaw);
        Guard gunner = driver == null ? null : createGuard(level, pos, yaw);
        if (gunner == null) {
            LOGGER.warn("Could not create a camel pair at {}", pos);
            return List.of();
        }
        camel.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        applyMountedGear(driver, server, random.nextLong());
        applyGear(gunner, server, CAMEL_GUNNER_GEAR, random.nextLong());
        for (Guard guard : List.of(driver, gunner)) joinVillage(guard);
        driver.setData(ModAttachments.MOUNT, new MountLink(Optional.of(camel.getUUID()), true, 0L));
        gunner.setData(ModAttachments.MOUNT, new MountLink(Optional.of(camel.getUUID()), true, 0L).withGunner(true));
        // before adding, and the driver first: it takes the front seat
        if (!driver.startRiding(camel, true, false) || !gunner.startRiding(camel, true, false)) {
            LOGGER.warn("Camel pair could not mount its camel at {}", pos);
            return List.of();
        }
        level.addFreshEntityWithPassengers(camel);
        return List.of(driver, gunner);
    }

    /**
     * A free standing cell next to {@code cell} inside {@code chunkBB}, or {@code cell} itself if there is none: where a
     * second guard on foot stands beside the first. Reads nothing outside the box.
     */
    static BlockPos neighbourCell(WorldGenLevel level, BlockPos cell, BoundingBox chunkBB) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos next = cell.relative(side);
            if (!chunkBB.isInside(next) || !chunkBB.isInside(next.below()) || !chunkBB.isInside(next.above())) continue;
            if (isFree(level, next) && isFree(level, next.above()) && !isFree(level, next.below())
                    && level.getBlockState(next.below()).getFluidState().isEmpty()) return next;
        }
        return cell;
    }

    private static ItemStack rollHorseArmour(Horse horse, WorldGenLevel level, Vec3 pos, RandomSource random) {
        ServerLevel server = level.getLevel();
        LootTable table = server.getServer().reloadableRegistries().getLootTable(MOUNTED_HORSE_GEAR);
        LootParams params = new LootParams.Builder(server).withParameter(LootContextParams.THIS_ENTITY, horse)
                .withParameter(LootContextParams.ORIGIN, pos)
                // the entity parameter set requires one
                .withParameter(LootContextParams.DAMAGE_SOURCE, server.damageSources().generic())
                .create(LootContextParamSets.ENTITY);
        List<ItemStack> items = table.getRandomItems(params, random.nextLong());
        // global loot modifiers and data packs can put anything into the roll: only horse armour goes into the body slot
        ItemStack armour = items.stream().filter(stack -> {
            Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
            return equippable != null && equippable.slot() == EquipmentSlot.BODY;
        }).findFirst().orElse(ItemStack.EMPTY);
        if (armour.isEmpty()) return armour;
        HorseArmourEnchants.maybeEnchant(armour, level.registryAccess(), random, GarrisonConfig.SPAWN_ARMOUR_ENCHANT_CHANCE.get());
        return armour;
    }

    /** A guard at {@code pos}, initialised but not yet added; null if it could not be created. */
    private static Guard createGuard(WorldGenLevel level, Vec3 pos, float yaw) {
        Guard guard = GuardEntityType.GUARD.get().create(level.getLevel(), EntitySpawnReason.STRUCTURE);
        if (guard == null) return null;
        guard.snapTo(pos.x, pos.y, pos.z, yaw, 0f);
        // Like the base mod: sets the biome variant and asks for its equipment roll on the first tick.
        guard.finalizeSpawn(level, level.getCurrentDifficultyAt(BlockPos.containing(pos)), EntitySpawnReason.STRUCTURE, null);
        guard.setYHeadRot(yaw);
        guard.setYBodyRot(yaw);
        // Seeded by the guard, not the level: this can run on a worldgen thread.
        io.github.linusx1402.garrison.ai.GuardHorns.rollSpawn(guard, level.registryAccess(), RandomSource.create(guard.getUUID().getLeastSignificantBits()), level.getBiome(guard.blockPosition()));
        return guard;
    }

    /** A member of its village from the start, with no owner. The village is registered on its first tick (DutyState). */
    private static void joinVillage(Guard guard) {
        GuardDuties.initial(guard, GuardDuty.UNASSIGNED.withMembership(Membership.PENDING_VILLAGE));
    }

    /** Rolls {@code entities/mounted_guard} (armour and the spear, with its {@link SpearExtras extra enchantment}) onto {@code guard}. */
    public static void applyMountedGear(Guard guard, ServerLevel server, long seed) {
        applyGear(guard, server, MOUNTED_GEAR, seed);
        ItemStack spear = guard.getMainHandItem();
        if (SpearExtras.roll(spear, server.registryAccess(), RandomSource.create(seed ^ 0x5DEECE66DL))) guard.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, spear);
    }

    /**
     * Rolls a gear table like the base mod rolls its own: a {@code guardvillagers:slot} table whose
     * {@code guardvillagers:slot} functions put each item into its slot (and the guard's inventory). The base roll is
     * switched off for this guard. Seeded, so it does not touch the level's random from a worldgen thread.
     */
    private static void applyGear(Guard guard, ServerLevel server, ResourceKey<LootTable> gear, long seed) {
        ((GuardAccessor) guard).garrison$setSpawnWithArmor(false);
        LootTable table = server.getServer().reloadableRegistries().getLootTable(gear);
        LootParams params = new LootParams.Builder(server).withParameter(LootContextParams.THIS_ENTITY, guard).create(GuardLootTables.SLOT);
        table.getRandomItems(params, seed);
    }

    /** {@link #BUILDING_GEAR}, a ranged offhand and the building tag; barracks and towers. */
    public static void applyBuildingGear(Guard guard, ServerLevel server, long seed) {
        applyBuildingGear(guard, server, seed, false);
    }

    /**
     * As above; with {@code armoury} each armour slot is then replaced by diamond with 1% ({@link #ARMOURY_GEAR}). Meant to be
     * called with a plain flag, also for replacement guards outside worldgen.
     */
    public static void applyBuildingGear(Guard guard, ServerLevel server, long seed, boolean armoury) {
        applyGear(guard, server, BUILDING_GEAR, seed);
        if (armoury) applyGear(guard, server, ARMOURY_GEAR, seed ^ 0x2545F4914F6CDD1DL);
        RangedOffhand.apply(guard, RandomSource.create(seed ^ 0x5DEECE66DL));
        guard.addTag(io.github.linusx1402.garrison.naming.GuardNaming.BUILDING_TAG);
    }
}
