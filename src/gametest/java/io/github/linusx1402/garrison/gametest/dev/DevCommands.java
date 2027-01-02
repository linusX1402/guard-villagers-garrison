package io.github.linusx1402.garrison.gametest.dev;

import net.minecraft.commands.arguments.IntegerArgument;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.mixin.basemod.GuardAccessor;
import io.github.linusx1402.garrison.worldgen.GuardSpawns;
import io.github.linusx1402.garrison.worldgen.VillagePieces;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Vec3i;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.JigsawBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.entity.StructureBlockEntity;
import net.minecraft.world.level.block.state.properties.StructureMode;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.slf4j.Logger;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;
import tallestegg.guardvillagers.loot_tables.GuardLootTables;

/**
 * Dev only (gametest source set: loaded by runClient and runClientBackground, never in the release jar).
 *
 * <ul>
 *   <li>{@code /garrisondev grid}: (re)builds the test grid of all 17 existing garrison buildings at a fixed spot (see
 *       {@link #ORIGIN}). Two copies: the <b>worldgen</b> grid (x 0..) is placed exactly like world generation does
 *       (pool element with the style's processors, markers become guards, stable jigsaws bring what they spawn in a village,
 *       jigsaws become their final state), the
 *       <b>edit</b> grid (x {@value #EDIT_OFFSET}..) is the raw template with markers and jigsaw kept and a structure
 *       block in Save mode at its north-west corner, ready to save an edited building. Rows are the village styles
 *       (north to south plains, desert, savanna, taiga, snowy), columns barracks, guard tower, armoury, stable (only
 *       styles that have a template; only plains and desert have a stable). Signs name each building.</li>
 *   <li>{@code /garrisondev spearcheck}: rolls the base guard table and the building guard table and logs the result.</li>
 *   <li>{@code /garrisondev villages <perStyle>}: locates and generates villages of all five styles and logs how many
 *       guards stand at each town centre and at each garrison building.</li>
 *   <li>{@code /garrisondev speartest [check]}: spear guard against a zombie.</li>
 *   <li>{@code /garrisondev raidwin}: wins the raid you stand in. You become a hero, the raiders vanish and the raid
 *       skips to its last wave, so vanilla declares the victory about 2 seconds later and awards the raid_win stat
 *       the reputation reward listens to.</li>
 * </ul>
 * Results go to the log with the prefix {@code [garrisondev]}.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class DevCommands {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String P = "[garrisondev] ";
    public static final BlockPos ORIGIN = new BlockPos(0, -61, 0); // grass layer of the default superflat
    public static final int EDIT_OFFSET = 80;
    static final List<String> STYLES = List.of("plains", "desert", "savanna", "taiga", "snowy");
    static final List<String> TYPES = List.of("barracks", "barracks_1", "guard_tower", "guard_tower_1", "guard_tower_2", "armoury", "stable", "armoury_1");
    /** One column per type. barracks (other styles) and barracks_1 (snowy, savanna, taiga) share a column, armoury and armoury_1 (taiga) too, guard_tower (other styles) and guard_tower_1 (plains, savanna) too; guard_tower_2 is 11 wide and has its own. */
    static final int[] COLUMN_X = {0, 0, 18, 18, 29, 42, 55, 42};
    static final int ROW_PITCH = 24;
    private static UUID spearGuard, spearZombie;
    /** Number of finished /garrisondev commands, so the dev driver can wait for long ones. */
    public static volatile int finished;

    private DevCommands() {}

    @SubscribeEvent
    static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("garrisondev")
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .then(Commands.literal("grid").executes(c -> done(grid(c.getSource()))))
                .then(Commands.literal("spearcheck").executes(c -> done(spearCheck(c.getSource()))))
                .then(Commands.literal("villages").then(Commands.argument("perStyle", IntegerArgument.integer(1, 5))
                        .executes(c -> done(villages(c.getSource(), IntegerArgument.getInteger(c, "perStyle"))))))
                .then(Commands.literal("speartest").executes(c -> done(spearTest(c.getSource(), false)))
                        .then(Commands.literal("check").executes(c -> done(spearTest(c.getSource(), true)))))
                .then(Commands.literal("raidwin").executes(c -> done(raidWin(c.getSource())))));
    }

    private static int done(int result) {
        finished++;
        return result;
    }

    // ------------------------------------------------------------------ grid

    /** A garrison building that exists: a style and type with a structure template. */
    record Building(String style, String type) {
        String location() {
            return GarrisonMod.MOD_ID + ":village/" + style + "/" + type;
        }

        /** The processor list of the building's element in the garrison pool. */
        Identifier processors() {
            return Identifier.parse(VillagePieces.processorsFor(style, type));
        }
    }

    /** Every existing building, by style and then by type. Not every style has every type (only plains and desert have a stable). */
    static List<Building> buildings(StructureTemplateManager templates) {
        List<Building> out = new ArrayList<>();
        for (String style : STYLES)
            for (String type : TYPES) {
                Building building = new Building(style, type);
                // the file without suffix is the legacy template of 0.1.0 when a _1 variant exists: shipped, not built
                if (templates.get(Identifier.parse(new Building(style, type + "_1").location())).isPresent()) continue;
                if (templates.get(Identifier.parse(building.location())).isPresent()) out.add(building);
            }
        return out;
    }

    /**
     * Places the mod's spawn pieces (horse, mounted guard) at a building's jigsaws. {@code element.place} alone puts down
     * the building but, unlike a village, does not follow its jigsaws. Vanilla's villager and cat pools are left out.
     */
    static void placeSpawns(ServerLevel level, StructureTemplate template, BlockPos pos, Rotation rotation) {
        var pools = level.registryAccess().lookupOrThrow(Registries.TEMPLATE_POOL);
        for (var jigsaw : template.filterBlocks(pos, new StructurePlaceSettings().setRotation(rotation), Blocks.JIGSAW)) {
            String pool = jigsaw.nbt() == null ? "" : jigsaw.nbt().getStringOr("pool", "");
            if (!pool.startsWith(GarrisonMod.MOD_ID + ":village/common/")) continue;
            BlockPos cell = jigsaw.pos().relative(JigsawBlock.getFrontFacing(jigsaw.state()));
            // the spawn pieces' jigsaw has its top to the south, and aligned joints turn it to the parent's top
            Direction top = JigsawBlock.getTopFacing(jigsaw.state());
            Rotation turn = Rotation.NONE;
            for (Rotation r : Rotation.values()) if (r.rotate(Direction.SOUTH) == top) turn = r;
            RandomSource random = RandomSource.create(cell.asLong());
            pools.getOrThrow(ResourceKey.create(Registries.TEMPLATE_POOL, Identifier.parse(pool))).value().getRandomTemplate(random)
                    .place(level.getStructureTemplateManager(), level, level.structureManager(), level.getChunkSource().getGenerator(),
                            cell, cell, turn, new BoundingBox(cell), random, LiquidSettings.APPLY_WATERLOGGING, false);
        }
    }

    static int grid(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        var templates = level.getStructureTemplateManager();
        BoundingBox all = new BoundingBox(ORIGIN.getX() - 8, ORIGIN.getY(), ORIGIN.getZ() - 8,
                ORIGIN.getX() + EDIT_OFFSET + 72, ORIGIN.getY() + 30, ORIGIN.getZ() + ROW_PITCH * STYLES.size() + 4);
        clear(level, all);
        int ok = 0, problems = 0;
        for (Building building : buildings(templates)) {
            String style = building.style(), type = building.type(), location = building.location();
            int b = STYLES.indexOf(style), t = TYPES.indexOf(type);
            var processors = level.registryAccess().lookupOrThrow(Registries.PROCESSOR_LIST)
                    .getOrThrow(ResourceKey.create(Registries.PROCESSOR_LIST, building.processors()));
            StructureTemplate template = templates.getOrEmpty(Identifier.parse(location));
            Vec3i size = template.getSize();
            BlockPos pos = ORIGIN.offset(COLUMN_X[t], 0, b * ROW_PITCH);
            BlockPos edit = pos.offset(EDIT_OFFSET, 0, 0);

            // worldgen copy: the same element type, processors and projection as the village house pools
            StructurePoolElement element = StructurePoolElement.legacy(location, processors).apply(StructureTemplatePool.Projection.RIGID);
            BoundingBox box = element.getBoundingBox(templates, pos, Rotation.NONE);
            element.place(templates, level, level.structureManager(), level.getChunkSource().getGenerator(), pos, pos,
                    Rotation.NONE, box.inflatedBy(1), RandomSource.create(pos.asLong()), LiquidSettings.APPLY_WATERLOGGING, false);
            placeSpawns(level, template, pos, Rotation.NONE);
            sign(level, pos.offset(size.getX() / 2, 1, -2), style, type, "worldgen");

            // edit copy: raw template, markers and jigsaw kept, Save structure block at the corner
            template.placeInWorld(level, edit, edit, new StructurePlaceSettings(), RandomSource.create(0), Block.UPDATE_CLIENTS);
            sign(level, edit.offset(size.getX() / 2, 1, -2), style, type, "edit + save");
            BlockPos sb = edit.offset(-1, 0, -1);
            level.setBlock(sb, Blocks.STRUCTURE_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
            if (level.getBlockEntity(sb) instanceof StructureBlockEntity be) {
                be.setMode(StructureMode.SAVE);
                be.setStructureName(location);
                be.setStructurePos(new BlockPos(1, 0, 1));
                be.setStructureSize(size);
                be.setIgnoreEntities(false);
                be.setShowBoundingBox(true);
                be.setChanged();
            }

            // check the worldgen copy
            AABB area = AABB.of(box).inflate(1);
            List<Guard> guards = level.getEntitiesOfClass(Guard.class, area);
            int markers = 0;
            for (BlockPos p : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ()))
                if (level.getBlockState(p).is(Blocks.STRUCTURE_BLOCK)) markers++;
            boolean good = markers == 0 && guards.size() == StableRiders.expectedGuards(style, type, template)
                    && guards.stream().filter(g -> g.getVehicle() instanceof AbstractHorse).count() == StableRiders.riders(style, type);
            if (good) ok++; else problems++;
            LOG.info(P + "grid {} {}: {} guards, {} structure blocks left {}", style, type, guards.size(), markers, good ? "OK" : "PROBLEM");
            for (Guard g : guards) LOG.info(P + "  guard at {}: {}", g.blockPosition().toShortString(), gear(g));
        }
        clearItems(level, all);
        LOG.info(P + "grid done: {} buildings OK, {} with problems", ok, problems);
        int okF = ok, problemsF = problems;
        source.sendSuccess(() -> Component.literal("Garrison grid rebuilt: " + okF + " OK, " + problemsF + " problems (see log)"), true);
        return ok;
    }

    /**
     * Resets the grid box: blocks first (setBlock never drops items, and nothing is left to pop off afterwards), then the
     * entities. Villagers (the armoury ones included) go only from inside the box itself, so none outside it is touched.
     */
    public static void clear(ServerLevel level, BoundingBox box) {
        int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = box.minX(); x <= box.maxX(); x++) for (int z = box.minZ(); z <= box.maxZ(); z++) {
            for (int y = box.minY() + 1; y <= box.maxY(); y++) {
                p.set(x, y, z);
                if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), flags);
            }
            p.set(x, box.minY(), z);
            if (!level.getBlockState(p).is(Blocks.GRASS_BLOCK)) level.setBlock(p, Blocks.GRASS_BLOCK.defaultBlockState(), flags);
        }
        clearEntities(level, box);
    }

    /** Discards what a build leaves behind: guards, stands, items, horses, cushions (box + 8) and villagers (box only). */
    static void clearEntities(ServerLevel level, BoundingBox box) {
        for (Entity e : level.getEntities((Entity) null, AABB.of(box).inflate(8),
                e -> e instanceof Guard || e instanceof ArmorStand || e instanceof ItemEntity || e instanceof AbstractHorse
                        || BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath().equals("cushion"))) e.discard();
        for (Entity e : level.getEntities((Entity) null, AABB.of(box), e -> e instanceof Villager)) e.discard();
    }

    /** Items popped off by blocks placed next to earlier ones (torches, plants) once everything stands. */
    static void clearItems(ServerLevel level, BoundingBox box) {
        for (Entity e : level.getEntities((Entity) null, AABB.of(box).inflate(8), e -> e instanceof ItemEntity)) e.discard();
    }

    private static void sign(ServerLevel level, BlockPos pos, String style, String type, String mode) {
        level.setBlock(pos, Blocks.OAK_SIGN.defaultBlockState().setValue(StandingSignBlock.ROTATION, 8), Block.UPDATE_CLIENTS);
        if (level.getBlockEntity(pos) instanceof SignBlockEntity sign) {
            var text = sign.getText(SignTextSlot.FRONT).asMutable()
                    .setLine(0, Component.literal(cap(style)))
                    .setLine(1, Component.literal(cap(type.replace('_', ' '))))
                    .setLine(3, Component.literal(mode));
            sign.setText(text.asImmutable(), SignTextSlot.FRONT);
            sign.setWaxed(true);
        }
    }

    private static String cap(String s) {
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    static String gear(Guard g) {
        List<String> parts = new ArrayList<>();
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
                EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
            ItemStack stack = g.getItemBySlot(slot);
            if (stack.isEmpty()) continue;
            String s = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
            ItemEnchantments ench = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
            if (!ench.isEmpty()) {
                s += "{" + ench.entrySet().stream().map(e -> e.getKey().getRegisteredName().replace("minecraft:", "") + " " + e.getIntValue())
                        .collect(Collectors.joining(",")) + "}";
            }
            parts.add(s);
        }
        return parts.isEmpty() ? "(nothing)" : String.join(" ", parts);
    }

    // ------------------------------------------------------------------ loot tables

    static int spearCheck(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        var server = level.getServer();
        for (Resource r : server.getResourceManager().getResourceStack(Identifier.fromNamespaceAndPath("guardvillagers", "loot_table/entities/guard_armor.json")))
            LOG.info(P + "guard_armor.json provided by pack {} (last wins)", r.sourcePackId());
        roll(level, "base guard table", Guard.getLootTableFromData(), 1000);
        roll(level, "building guard table", GuardSpawns.BUILDING_GEAR, 400);
        source.sendSuccess(() -> Component.literal("spearcheck done, see log"), false);
        return 1;
    }

    private static void roll(ServerLevel level, String name, ResourceKey<LootTable> key, int n) {
        LootTable table = level.getServer().reloadableRegistries().getLootTable(key);
        Map<String, Integer> main = new TreeMap<>(), armour = new TreeMap<>(), enchanted = new TreeMap<>();
        for (int i = 0; i < n; i++) {
            Guard g = GuardEntityType.GUARD.get().create(level, EntitySpawnReason.COMMAND);
            LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, g).create(GuardLootTables.SLOT);
            table.getRandomItems(params, i * 7919L + 17);
            ItemStack m = g.getMainHandItem();
            main.merge(m.isEmpty() ? "-" : BuiltInRegistries.ITEM.getKey(m.getItem()).getPath(), 1, Integer::sum);
            for (EquipmentSlot s : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
                ItemStack st = g.getItemBySlot(s);
                if (st.isEmpty()) continue;
                if (s.getType() == EquipmentSlot.Type.HUMANOID_ARMOR) armour.merge(BuiltInRegistries.ITEM.getKey(st.getItem()).getPath(), 1, Integer::sum);
                for (Object2IntMap.Entry<Holder<net.minecraft.world.item.enchantment.Enchantment>> e
                        : st.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY).entrySet())
                    enchanted.merge(e.getKey().getRegisteredName().replace("minecraft:", "") + " " + e.getIntValue(), 1, Integer::sum);
            }
            g.discard();
        }
        LOG.info(P + "{} x{}: main hand {}", name, n, main);
        LOG.info(P + "{} x{}: armour {}", name, n, armour);
        LOG.info(P + "{} x{}: enchantments {}", name, n, enchanted);
    }

    // ------------------------------------------------------------------ villages

    static int villages(CommandSourceStack source, int perStyle) {
        ServerLevel level = source.getLevel();
        var structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
        int villages = 0, withGuards = 0;
        List<Long> seen = new ArrayList<>();
        for (int s = 0; s < STYLES.size(); s++) {
            String style = STYLES.get(s);
            Holder<Structure> holder = structures.getOrThrow(ResourceKey.create(Registries.STRUCTURE, Identifier.withDefaultNamespace("village_" + style)));
            for (int n = 0; n < perStyle; n++) {
                BlockPos from = new BlockPos(n * 1500 - s * 700, 64, s * 1500 - n * 900);
                Pair<BlockPos, Holder<Structure>> found = level.getChunkSource().getGenerator()
                        .findNearestMapStructure(level, HolderSet.direct(holder), from, 100, false);
                if (found == null) {
                    LOG.info(P + "village {} #{}: none found near {}", style, n, from.toShortString());
                    continue;
                }
                ChunkPos cp = ChunkPos.containing(found.getFirst());
                if (seen.contains(ChunkPos.pack(cp.x(), cp.z()))) continue;
                seen.add(ChunkPos.pack(cp.x(), cp.z()));
                StructureStart start = level.getChunk(cp.x(), cp.z(), ChunkStatus.STRUCTURE_STARTS).getStartForStructure(holder.value());
                if (start == null || start.getPieces().isEmpty()) {
                    LOG.info(P + "village {} at {}: no start", style, found.getFirst().toShortString());
                    continue;
                }
                StructurePiece centre = start.getPieces().get(0);
                BoundingBox cbox = centre.getBoundingBox();
                generate(level, cbox.inflatedBy(32));
                List<String> buildingInfo = new ArrayList<>();
                for (StructurePiece piece : start.getPieces()) {
                    if (piece instanceof PoolElementStructurePiece pe && pe.getElement().toString().contains(GarrisonMod.MOD_ID)) {
                        generate(level, piece.getBoundingBox().inflatedBy(2));
                        int g = level.getEntitiesOfClass(Guard.class, AABB.of(piece.getBoundingBox()).inflate(1)).size();
                        buildingInfo.add(pe.getElement().toString().replaceAll(".*village/", "").replaceAll("[\\]\\s].*", "") + "=" + g);
                    }
                }
                int atCentre = level.getEntitiesOfClass(Guard.class, AABB.of(cbox).inflate(2)).size();
                int around = level.getEntitiesOfClass(Guard.class, AABB.of(cbox).inflate(32)).size();
                String centreName = centre instanceof PoolElementStructurePiece pe ? pe.getElement().toString().replaceAll(".*village/", "").replaceAll("[\\]\\s].*", "") : "?";
                villages++;
                if (atCentre > 0) withGuards++;
                LOG.info(P + "village {} at {} ({}): {} guards at the town centre, {} within 32 blocks; garrison buildings {}",
                        style, cbox.getCenter().toShortString(), centreName, atCentre, around, buildingInfo);
            }
        }
        LOG.info(P + "villages done: {} of {} villages have guards at the town centre", withGuards, villages);
        int v = villages, w = withGuards;
        source.sendSuccess(() -> Component.literal(w + " of " + v + " villages have guards (see log)"), false);
        return withGuards;
    }

    private static void generate(ServerLevel level, BoundingBox box) {
        for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++)
            for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) level.getChunk(cx, cz);
    }

    // ------------------------------------------------------------------ spear in melee

    static int spearTest(CommandSourceStack source, boolean check) {
        ServerLevel level = source.getLevel();
        BlockPos at = BlockPos.containing(source.getPosition());
        if (!check) {
            Guard guard = GuardEntityType.GUARD.get().create(level, EntitySpawnReason.COMMAND);
            guard.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
            ((GuardAccessor) guard).garrison$setSpawnWithArmor(false);
            guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SPEAR));
            level.addFreshEntity(guard);
            Zombie zombie = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.COMMAND);
            zombie.snapTo(at.getX() + 6.5, at.getY(), at.getZ() + 0.5, 90, 0);
            zombie.setPersistenceRequired();
            level.addFreshEntity(zombie);
            spearGuard = guard.getUUID();
            spearZombie = zombie.getUUID();
            LOG.info(P + "speartest: guard with {} and a zombie 6 blocks away", gear(guard));
        } else {
            Entity guard = spearGuard == null ? null : level.getEntity(spearGuard);
            Entity zombie = spearZombie == null ? null : level.getEntity(spearZombie);
            String z = zombie instanceof Zombie zz && zz.isAlive() ? "alive with " + zz.getHealth() + " health" : "dead";
            String g = guard instanceof Guard gg && gg.isAlive() ? "alive, " + gear(gg) + ", target " + gg.getTarget() : "gone";
            LOG.info(P + "speartest result: zombie {}; guard {}", z, g);
        }
        return 1;
    }

    // ------------------------------------------------------------------ raid win

    static int raidWin(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        ServerLevel level = source.getLevel();
        Raid raid = level.getRaidAt(player.blockPosition());
        if (raid == null || raid.isOver()) {
            source.sendFailure(Component.literal("No running raid here. Start one in a village with Raid Omen (ominous bottle), then try again."));
            return 0;
        }
        try {
            // Vanilla declares victory once the last wave (or the bonus wave) is spawned and no raider is alive.
            int numGroups = (int) field("numGroups").get(raid);
            field("groupsSpawned").setInt(raid, numGroups + (raid.getRaidOmenLevel() > 1 ? 1 : 0));
        } catch (ReflectiveOperationException e) {
            LOG.error(P + "raidwin could not reach the raid's wave counter", e);
            source.sendFailure(Component.literal("raidwin failed, see log"));
            return 0;
        }
        // Only heroes get the raid_win stat; vanilla makes you one when you kill a raider.
        raid.addHeroOfTheVillage(player);
        int removed = 0;
        for (Raider raider : List.copyOf(raid.getAllRaiders())) {
            raid.removeFromRaid(level, raider, true);
            raider.discard();
            removed++;
        }
        int removedF = removed;
        LOG.info(P + "raidwin: {} raiders removed, victory follows for {}", removed, player.getName().getString());
        source.sendSuccess(() -> Component.literal("Raid won: " + removedF + " raiders removed, victory in about 2 seconds."), true);
        if (player.isSpectator()) {
            source.sendFailure(Component.literal("Vanilla gives spectators no raid win: leave spectator mode within 2 seconds."));
        }
        return 1;
    }

    private static Field field(String name) throws NoSuchFieldException {
        Field f = Raid.class.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }
}
