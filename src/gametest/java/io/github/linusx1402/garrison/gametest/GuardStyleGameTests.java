package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.naming.GuardNames;
import io.github.linusx1402.garrison.naming.GuardNaming;
import io.github.linusx1402.garrison.naming.NameStyle;
import io.github.linusx1402.garrison.registry.ModAttachments;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.commands.FillBiomeCommand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Guard names follow the style of the settlement's biome, else the biome where the guard stands. Each test sets the biome of its own
 * far-away area with the fillbiome code, so the style does not depend on the test world's biome.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class GuardStyleGameTests {
    private static final int TIMEOUT = 20_000;
    private static final int TICKED = GuardNaming.NAME_DELAY_TICKS + 5;

    private GuardStyleGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "naming_guard_village_desert", Biomes.SNOWY_PLAINS, Mode.MEMBER, "", NameStyle.ARABIC);
        register(event, "naming_guard_stray_savanna", Biomes.SAVANNA, Mode.STRAY, "", NameStyle.AFRICAN);
        register(event, "naming_guard_stray_snowy", Biomes.SNOWY_PLAINS, Mode.STRAY, "", NameStyle.NORTHERN);
        register(event, "naming_guard_existing_kept", Biomes.DESERT, Mode.MEMBER, "Custom", null);
        // A member away in another dimension: the overworld at the centre's coordinates is desert, the settlement's own dimension is not.
        register(event, "naming_guard_village_other_dimension", Biomes.DESERT, Mode.NETHER_MEMBER, "", NameStyle.CENTRAL);
    }

    /** MEMBER: of a desert settlement {@link #HOME_OFFSET} blocks away; NETHER_MEMBER: of a settlement in the Nether at the same coordinates. */
    private enum Mode { MEMBER, NETHER_MEMBER, STRAY }

    private static final int HOME_OFFSET = 24;

    private static void register(RegisterGameTestsEvent event, String name, ResourceKey<Biome> biome, Mode mode, String existing, NameStyle expected) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(event.registerEnvironment(id), Identifier.withDefaultNamespace("empty"), TIMEOUT + 400, 1, true),
                helper -> run(helper, biome, mode, existing, expected)));
    }

    private static void run(GameTestHelper helper, ResourceKey<Biome> biome, Mode mode, String existing, NameStyle expected) {
        TickingArea area = new TickingArea(helper);
        Guard[] holder = new Guard[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(TickingArea.loaded(area.ready()), "chunks tick"))
                .thenExecute(() -> {
                    area.floor();
                    ServerLevel level = area.level;
                    BlockPos c = area.centre;
                    setBiome(helper, level, c, biome);
                    Guard guard = GuardEntityType.GUARD.get().create(level, EntitySpawnReason.COMMAND);
                    helper.assertTrue(guard != null, "guard did not spawn");
                    guard.snapTo(c.getX() + 0.5, c.getY(), c.getZ() + 0.5);
                    guard.setPersistenceRequired();
                    if (mode != Mode.STRAY) {
                        boolean nether = mode == Mode.NETHER_MEMBER;
                        BlockPos home = nether ? c : c.offset(0, 0, HOME_OFFSET);
                        if (nether) helper.assertTrue(level.getServer().getLevel(Level.NETHER) != null, "the test server has no Nether");
                        else setBiome(helper, level, home, Biomes.DESERT);
                        Settlement s = GarrisonData.get(level.getServer()).registerSettlement(SettlementKind.VILLAGE, nether ? Level.NETHER : level.dimension(), home, 1);
                        guard.setData(ModAttachments.GUARD_DUTY, GuardDuty.UNASSIGNED.withMembership(Membership.NONE.joined(s.id(), 1L)));
                    }
                    if (!existing.isEmpty()) guard.setCustomName(Component.literal(existing));
                    level.addFreshEntity(guard);
                    holder[0] = guard;
                })
                .thenWaitUntil(() -> helper.assertTrue(holder[0].tickCount >= TICKED, "guard has not ticked past the delay yet: ticks=" + holder[0].tickCount))
                .thenExecute(() -> {
                    try {
                        Guard g = holder[0];
                        helper.assertTrue(g.hasCustomName(), "no name after the delay");
                        String name = g.getCustomName().getString();
                        if (expected == null) {
                            helper.assertTrue(name.equals(existing), "name was changed: " + name);
                        } else {
                            helper.assertTrue(GuardNames.firstNames(expected).contains(name), "not a " + expected + " name: " + name);
                        }
                    } finally {
                        holder[0].discard();
                        area.release();
                    }
                })
                .thenSucceed();
    }

    /** Sets the biome within 8 blocks of {@code at}. */
    private static void setBiome(GameTestHelper helper, ServerLevel level, BlockPos at, ResourceKey<Biome> biome) {
        FillBiomeCommand.fill(level, at.offset(-8, -8, -8), at.offset(8, 8, 8), level.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(biome));
        helper.assertTrue(level.getBiome(at).is(biome), "biome was not set: " + level.getBiome(at).getRegisteredName());
    }
}
