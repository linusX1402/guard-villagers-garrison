package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.LandConverter;
import io.github.linusx1402.garrison.land.LandGeometry;
import io.github.linusx1402.garrison.land.SettlementLand;
import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.RectArea;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.model.Territory;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/** Old worlds: settlements without land get the minimum claim of their areas and saved guard homes, once. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class LandConversionGameTests {
    private LandConversionGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "land_conversion_old_world", 100, -160_000, -112_000, LandConversionGameTests::oldWorld);
    }

    private static void oldWorld(M3aArena a) {
        Settlement s = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.ground(0, 0));
        a.onRelease(() -> a.data().removeSettlement(s.id()));
        BlockPos area = a.ground(150, 0);
        Territory t = Territory.create(UUID.randomUUID(), "East", s.id()).withAreas(List.of(
                new AreaEntry(UUID.randomUUID(), RectArea.of(area.getX(), 60, area.getZ(), area.getX() + 4, 70, area.getZ() + 4))));
        a.data().putTerritory(t);
        BlockPos home = a.ground(-70, 40);
        UUID guard = UUID.randomUUID();
        a.data().putRoster(new RosterEntry(guard, "Old", Optional.empty(), Optional.of(s.id()), GuardRole.HOME,
                Optional.empty(), GlobalPos.of(a.level.dimension(), home), 0, 0, false, false, Optional.empty(),
                Optional.empty(), Optional.empty(), Optional.of(GlobalPos.of(a.level.dimension(), home))));
        a.onRelease(() -> a.data().removeRoster(guard));
        // an old save: the land is not there
        a.data().removeLand(s.id());
        a.check(a.data().land(s.id()).isEmpty(), "set up without land");

        LandConverter.convert(a.data());
        SettlementLand land = a.data().land(s.id()).orElse(null);
        a.check(land != null, "land created");
        a.check(land.contains(LandGeometry.of(area)), "area chunk inside");
        a.check(land.contains(LandGeometry.of(home)), "saved home chunk inside");
        a.check(LandGeometry.connected(land.chunks()), "connected");
        a.check(land.contains(LandGeometry.of(s.center())), "centre inside");
        java.util.Set<ChunkPos> before = new java.util.HashSet<>(land.chunks());
        int again = LandConverter.convert(a.data());
        a.check(again == 0 && a.data().land(s.id()).orElseThrow().chunks().equals(before), "second run changes nothing");
        a.finish();
    }
}
