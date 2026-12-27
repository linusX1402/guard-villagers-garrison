package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.naming.NameStyle;
import io.github.linusx1402.garrison.naming.NameStyles;
import io.github.linusx1402.garrison.settlement.SettlementNames;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.commands.FillBiomeCommand;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/**
 * Settlement names follow the biome at the settlement centre. Each test sets the biome of its own forced area (far from every
 * other test), then registers a settlement there.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class SettlementStyleGameTests {
    private static final int TIMEOUT = 20_000;

    private SettlementStyleGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "naming_settlement_arabic", Biomes.DESERT, NameStyle.ARABIC);
        register(event, "naming_settlement_african", Biomes.SAVANNA, NameStyle.AFRICAN);
        register(event, "naming_settlement_northern", Biomes.SNOWY_PLAINS, NameStyle.NORTHERN);
        register(event, "naming_settlement_central", Biomes.PLAINS, NameStyle.CENTRAL);
        register(event, "naming_settlement_name_kept_after_reload", Biomes.DESERT, null);
    }

    private static void register(RegisterGameTestsEvent event, String name, ResourceKey<Biome> biome, NameStyle style) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(event.registerEnvironment(id), Identifier.withDefaultNamespace("empty"), TIMEOUT + 400, 1, true),
                helper -> inArea(helper, biome, style == null ? SettlementStyleGameTests::keptAfterReload : area -> created(helper, area, style))));
    }

    private static void inArea(GameTestHelper helper, ResourceKey<Biome> biome, Consumer<TickingArea> check) {
        TickingArea area = new TickingArea(helper);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(TickingArea.loaded(area.ready()), "chunks tick"))
                .thenExecute(() -> {
                    try {
                        var holder = area.level.registryAccess().lookupOrThrow(Registries.BIOME).getOrThrow(biome);
                        BlockPos from = new BlockPos(area.centre.getX() - 16, area.centre.getY() - 8, area.centre.getZ() - 16);
                        BlockPos to = new BlockPos(area.centre.getX() + 16, area.centre.getY() + 8, area.centre.getZ() + 16);
                        var filled = FillBiomeCommand.fill(area.level, from, to, holder);
                        helper.assertTrue(area.level.getBiome(area.centre).is(biome),
                                "biome not set (fill: " + filled.right().map(Exception::getMessage).orElse("ok") + "): " + area.level.getBiome(area.centre).unwrapKey().map(ResourceKey::identifier).orElse(null));
                        check.accept(area);
                    } finally {
                        area.release();
                    }
                })
                .thenSucceed();
    }

    private static void created(GameTestHelper helper, TickingArea area, NameStyle style) {
        helper.assertTrue(NameStyles.ofSettlement(area.level, area.centre) == style, "style of the area is not " + style);
        GarrisonData data = GarrisonData.get(area.level.getServer());
        Settlement s = data.registerSettlement(SettlementKind.BOARD, area.level.dimension(), area.centre);
        String name = data.name(s.id());
        boolean fits = false;
        for (String prefix : SettlementNames.prefixes(style)) {
            fits |= style == NameStyle.ARABIC || style == NameStyle.AFRICAN ? name.startsWith(prefix + " ") : name.contains(prefix);
        }
        helper.assertTrue(fits, style + " settlement got a name from another table: " + name);
    }

    private static void keptAfterReload(TickingArea area) {
        GarrisonData data = GarrisonData.get(area.level.getServer());
        Settlement s = data.registerSettlement(SettlementKind.BOARD, area.level.dimension(), area.centre);
        String name = data.name(s.id());
        var nbt = GarrisonData.CODEC.encodeStart(NbtOps.INSTANCE, data).getOrThrow();
        GarrisonData back = GarrisonData.CODEC.parse(NbtOps.INSTANCE, nbt).getOrThrow();
        if (!back.name(s.id()).equals(name)) throw new AssertionError("name changed after reload: " + name + " -> " + back.name(s.id()));
    }
}
