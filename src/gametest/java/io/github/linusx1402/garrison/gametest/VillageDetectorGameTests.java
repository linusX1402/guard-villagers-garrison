package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.land.LandGeometry;
import io.github.linusx1402.garrison.land.SettlementLand;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.settlement.SettlementDetector;
import io.github.linusx1402.garrison.settlement.VillageClaims;
import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.PoiTypeTags;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/**
 * The detector registers villages by land (m2-s6): one village is one settlement even where the desk or guard stands on
 * land the pending village does not claim yet; a village in another settlement's padding is not registered.
 */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class VillageDetectorGameTests {
    private static final int Z = -1_160_000;

    private VillageDetectorGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "village_detect_guard_at_outer_edge", 200, -90_000, Z, VillageDetectorGameTests::guardAtOuterEdge);
        M3aArena.register(event, "village_detect_desk_at_outer_edge", 200, -92_000, Z, VillageDetectorGameTests::deskAtOuterEdge);
        M3aArena.register(event, "village_detect_desk_registers_with_land", 200, -94_000, Z, VillageDetectorGameTests::deskRegistersWithLand);
        M3aArena.register(event, "village_detect_centre_in_padding", 200, -96_000, Z, VillageDetectorGameTests::centreInPadding);
        M3aArena.register(event, "village_detect_dissolved_comes_back", 200, -98_000, Z, VillageDetectorGameTests::dissolvedComesBack);
        M3aArena.register(event, "village_detect_pending_gets_poi_claim", 200, -100_000, Z, VillageDetectorGameTests::pendingGetsPoiClaim);
        M3aArena.register(event, "village_detect_dissolved_second_bell", 200, -102_000, Z, VillageDetectorGameTests::dissolvedSecondBell);
        M3aArena.register(event, "village_detect_desk_far_from_dissolved", 200, -104_000, Z, VillageDetectorGameTests::deskFarFromDissolved);
        M3aArena.register(event, "village_detect_pending_second_bell", 200, -108_000, Z, VillageDetectorGameTests::pendingSecondBell);
        M3aArena.register(event, "village_detect_desk_inside_dissolved_clears_marks", 200, -106_000, Z, VillageDetectorGameTests::deskInsideDissolved);
    }

    private static BlockPos bell(M3aArena a) {
        return new BlockPos(((a.corner.getX() >> 4) << 4) + 8, 70, ((a.corner.getZ() >> 4) << 4) + 8);
    }

    /** A bell with a taken point of interest: the detector sees a village around it. */
    private static BlockPos placeVillage(M3aArena a) {
        BlockPos bell = bell(a);
        a.level.setBlockAndUpdate(bell, Blocks.BELL.defaultBlockState());
        SettlementDetector.clearNoVillageCache();
        a.check(a.level.getPoiManager().take(type -> type.is(PoiTypeTags.VILLAGE), (t, p) -> p.equals(bell), bell, 1).isPresent(),
                "setup: the bell's point of interest is taken");
        a.onRelease(() -> {
            a.level.removeBlock(bell, false);
            GarrisonData d = a.data();
            for (Settlement s : new ArrayList<>(d.settlements())) {
                if (s.dimension().equals(a.level.dimension()) && Math.abs(s.center().getX() - bell.getX()) < 400
                        && Math.abs(s.center().getZ() - bell.getZ()) < 400) {
                    d.removeSettlement(s.id());
                }
            }
            d.clearDissolved(a.level.dimension(), bell);
            SettlementDetector.clearNoVillageCache();
        });
        return bell;
    }

    private static int villagesNear(M3aArena a) {
        BlockPos bell = bell(a);
        int n = 0;
        for (Settlement s : a.data().settlements()) {
            if (s.dimension().equals(a.level.dimension()) && Math.abs(s.center().getX() - bell.getX()) < 400
                    && Math.abs(s.center().getZ() - bell.getZ()) < 400) n++;
        }
        return n;
    }

    /** Four chunks east of the bell chunk: outside the pending 3x3 and its padding, still within the village search. */
    private static BlockPos farEdge(BlockPos bell) {
        return bell.offset(56, 0, 0);
    }

    private static void guardAtOuterEdge(M3aArena a) {
        BlockPos bell = placeVillage(a);
        Settlement village = a.data().registerSettlement(SettlementKind.VILLAGE, a.level.dimension(), bell);
        a.check(a.data().land(village.id()).orElseThrow().footprintPending(), "setup: pending, 3x3 only");
        a.check(a.data().settlementAt(a.level.dimension(), farEdge(bell)).isEmpty(), "setup: the edge is unclaimed");
        Settlement found = SettlementDetector.findOrRegister(a.level, farEdge(bell)).orElse(null);
        a.check(found != null && found.id().equals(village.id()), "the guard path finds the registered village: " + found);
        a.check(villagesNear(a) == 1, "no second village was registered");
        a.finish();
    }

    private static void deskAtOuterEdge(M3aArena a) {
        BlockPos bell = placeVillage(a);
        Settlement village = a.data().registerSettlement(SettlementKind.VILLAGE, a.level.dimension(), bell);
        a.check(SettlementDetector.findOrRegisterFresh(a.level, farEdge(bell)).isEmpty(), "a desk beyond the padding joins nothing");
        a.check(villagesNear(a) == 1, "and registers no second village");
        BlockPos padding = bell.offset(24, 0, 0);
        a.check(a.data().paddingSettlementAt(a.level.dimension(), padding).isPresent(), "setup: in the padding");
        Settlement offered = SettlementDetector.findOrRegisterFresh(a.level, padding).orElse(null);
        a.check(offered != null && offered.id().equals(village.id()), "a desk in the padding gets the village (the resolver offers joining)");
        a.check(villagesNear(a) == 1, "still one village");
        a.finish();
    }

    private static void deskRegistersWithLand(M3aArena a) {
        BlockPos bell = placeVillage(a);
        Settlement s = SettlementDetector.findOrRegisterFresh(a.level, bell.offset(5, 0, 3)).orElse(null);
        a.check(s != null && s.kind() == SettlementKind.VILLAGE && s.center().equals(bell), "registered at the bell: " + s);
        SettlementLand land = a.data().land(s.id()).orElse(null);
        a.check(land != null && land.contains(LandGeometry.of(bell)) && !land.footprintPending(),
                "it has land and the footprint attempt ran (no structure: from the POIs)");
        a.check(SettlementDetector.findOrRegisterFresh(a.level, bell).orElseThrow().id().equals(s.id()), "second use finds it");
        a.check(villagesNear(a) == 1, "one village");
        a.finish();
    }

    private static void centreInPadding(M3aArena a) {
        BlockPos bell = placeVillage(a);
        // another settlement two chunks away: the bell chunk is in its padding
        BlockPos other = bell.offset(32, 0, 0);
        a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), other);
        a.check(a.data().paddingSettlementAt(a.level.dimension(), bell).isPresent(), "setup: the bell chunk is padding");
        a.check(SettlementDetector.findOrRegisterFresh(a.level, bell).isEmpty(), "a desk there registers nothing");
        a.check(SettlementDetector.findOrRegister(a.level, bell).isEmpty(), "nor does the guard path");
        a.check(a.data().settlements().stream().noneMatch(s -> s.kind() == SettlementKind.VILLAGE
                && s.dimension().equals(a.level.dimension()) && s.center().equals(bell)), "no village at the bell");
        a.finish();
    }

    private static void dissolvedComesBack(M3aArena a) {
        BlockPos bell = placeVillage(a);
        a.data().markDissolved(a.level.dimension(), bell.offset(3, 0, -2));
        a.check(SettlementDetector.findOrRegister(a.level, bell).isEmpty(), "the guard path does not bring it back");
        Settlement s = SettlementDetector.findOrRegisterFresh(a.level, bell).orElse(null);
        a.check(s != null && s.center().equals(bell), "a desk brings it back: " + s);
        a.check(a.data().land(s.id()).map(l -> !l.chunks().isEmpty()).orElse(false), "with land");
        a.check(!a.data().isDissolved(a.level.dimension(), bell), "the mark is cleared");
        a.finish();
    }

    /** A pending village without a structure: handling its centre chunk (tryNow, as the tick does) claims from the POIs. */
    private static void pendingGetsPoiClaim(M3aArena a) {
        BlockPos bell = placeVillage(a);
        BlockPos bed = bell.offset(40, 0, 0);
        a.level.setBlockAndUpdate(bed, Blocks.STRAW_BED.defaultBlockState().setValue(net.minecraft.world.level.block.BedBlock.PART,
                net.minecraft.world.level.block.state.properties.BedPart.HEAD));
        Settlement village = a.data().registerSettlement(SettlementKind.VILLAGE, a.level.dimension(), bell);
        a.onRelease(() -> a.level.removeBlock(bed, false));
        a.check(a.data().land(village.id()).orElseThrow().footprintPending(), "setup: pending without any structure start");
        VillageClaims.tryNow(a.level, a.data(), village);
        SettlementLand land = a.data().land(village.id()).orElseThrow();
        a.check(!land.footprintPending(), "resolved: no longer pending");
        a.check(land.contains(LandGeometry.of(bed)), "the bed's chunk is claimed from the POIs");
        a.finish();
    }

    private static void takeBell(M3aArena a, BlockPos bell) {
        a.level.setBlockAndUpdate(bell, Blocks.BELL.defaultBlockState());
        SettlementDetector.clearNoVillageCache();
        a.check(a.level.getPoiManager().take(type -> type.is(PoiTypeTags.VILLAGE), (t, p) -> p.equals(bell), bell, 1).isPresent(),
                "setup: the second bell's point of interest is taken");
        a.onRelease(() -> a.level.removeBlock(bell, false));
    }

    /** A village dissolved at bell A stays dissolved when a guard 40 blocks away finds bell B (no structure start). */
    private static void dissolvedSecondBell(M3aArena a) {
        BlockPos bell = placeVillage(a);
        BlockPos second = bell.offset(40, 0, 0);
        takeBell(a, second);
        a.data().markDissolved(a.level.dimension(), bell);
        a.check(SettlementDetector.findOrRegister(a.level, second).isEmpty(), "the guard path registers nothing near the second bell");
        a.check(villagesNear(a) == 0, "still no village");
        a.finish();
    }

    /** While a village's land is not known yet, a guard at its second bell finds that village and registers no other. */
    private static void pendingSecondBell(M3aArena a) {
        BlockPos bell = placeVillage(a);
        BlockPos second = bell.offset(40, 0, 0);
        takeBell(a, second);
        Settlement village = a.data().registerSettlement(SettlementKind.VILLAGE, a.level.dimension(), bell);
        a.check(a.data().land(village.id()).orElseThrow().footprintPending(), "setup: pending");
        Settlement found = SettlementDetector.findOrRegister(a.level, second).orElse(null);
        a.check(found != null && found.id().equals(village.id()), "the pending village is found: " + found);
        a.check(villagesNear(a) == 1, "no second village");
        a.finish();
    }

    /** A desk about 60 blocks from the dissolved village's bell, outside what it would claim and pad, changes nothing. */
    private static void deskFarFromDissolved(M3aArena a) {
        BlockPos bell = placeVillage(a);
        BlockPos mark = bell.offset(3, 0, -2);
        a.data().markDissolved(a.level.dimension(), mark);
        a.check(SettlementDetector.findOrRegisterFresh(a.level, bell.offset(60, 0, 0)).isEmpty(), "the desk joins nothing");
        a.check(villagesNear(a) == 0, "no village registered");
        a.check(a.data().isDissolved(a.level.dimension(), bell), "the mark is still there");
        a.finish();
    }

    /** A desk inside the dissolved village brings it back and leaves no old mark, also one 40 blocks off. */
    private static void deskInsideDissolved(M3aArena a) {
        BlockPos bell = placeVillage(a);
        a.data().markDissolved(a.level.dimension(), bell.offset(3, 0, -2));
        a.data().markDissolved(a.level.dimension(), bell.offset(40, 0, 0));
        Settlement s = SettlementDetector.findOrRegisterFresh(a.level, bell.offset(2, 0, 2)).orElse(null);
        a.check(s != null && s.center().equals(bell), "the village is back: " + s);
        a.check(a.data().dissolvedMarks(a.level.dimension(), bell, null, 64).isEmpty(), "no old mark is left");
        a.finish();
    }
}
