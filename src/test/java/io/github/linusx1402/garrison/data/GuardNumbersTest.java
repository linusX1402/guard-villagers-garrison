package io.github.linusx1402.garrison.data;

import static org.junit.jupiter.api.Assertions.*;

import com.mojang.serialization.JsonOps;
import io.github.linusx1402.garrison.model.GuardNumber;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.RosterEntry;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

class GuardNumbersTest {
    private static final UUID S1 = UUID.randomUUID();
    private static final UUID S2 = UUID.randomUUID();
    private static final UUID A = UUID.randomUUID();
    private static final UUID B = UUID.randomUUID();
    private static final UUID C = UUID.randomUUID();
    private static final GlobalPos POS = GlobalPos.of(Level.OVERWORLD, new BlockPos(1, 64, 2));

    @Test
    void onlyDuplicatesAreNumberedFirstHolderFirst() {
        GuardNumbers n = new GuardNumbers();
        assertFalse(n.put(A, S1, "Ulf"));
        assertEquals(0, n.number(A), "one Ulf needs no number");
        n.put(C, S1, "Hilde");
        assertTrue(n.put(B, S1, " uLF "), "compared like Names.folded");
        assertEquals(1, n.number(A));
        assertEquals(2, n.number(B));
        assertEquals(0, n.number(C));
        assertEquals(0, n.number(UUID.randomUUID()));
    }

    @Test
    void unnamedGuardsAreAlwaysNumbered() {
        GuardNumbers n = new GuardNumbers();
        assertTrue(n.put(A, S1, ""));
        assertEquals(1, n.number(A));
        n.put(B, S1, "Guard");
        assertEquals(2, n.number(B), "a guard called Guard looks the same");
        n.put(C, S2, "");
        assertEquals(1, n.number(C), "another group counts on its own");
    }

    @Test
    void aNumberStaysWhenTheOtherIsGoneAndTheFreeOneIsReused() {
        GuardNumbers n = new GuardNumbers();
        n.put(A, S1, "Ulf");
        n.put(B, S1, "Ulf");
        assertTrue(n.remove(A));
        assertEquals(2, n.number(B), "never reshuffled");
        n.put(B, S1, "Ulf");
        assertEquals(2, n.number(B));
        n.put(C, S1, "Ulf");
        assertEquals(1, n.number(C), "the lowest free number");
        assertEquals(2, n.number(B));
    }

    @Test
    void renameOrAnotherGroupDropsIt() {
        GuardNumbers n = new GuardNumbers();
        n.put(A, S1, "Ulf");
        n.put(B, S1, "Ulf");
        assertTrue(n.put(B, S1, "Rex"));
        assertEquals(0, n.number(B));
        assertEquals(1, n.number(A), "the other keeps its number");
        n.put(A, S1, "ULF");
        assertEquals(1, n.number(A), "the same name in other letters is no rename");
        assertTrue(n.put(A, S2, "ULF"));
        assertEquals(0, n.number(A));
        n.put(A, null, "ULF");
        assertEquals(0, n.number(A));
        n.put(B, S1, "Ulf");
        assertEquals(0, n.number(B), "nobody else is called Ulf there now");
    }

    private static RosterEntry entry(UUID guard, String name, UUID owner, UUID settlement) {
        return new RosterEntry(guard, name, Optional.ofNullable(owner), Optional.ofNullable(settlement), GuardRole.HOME, Optional.empty(),
                POS, 5L, 0L, false, false);
    }

    @Test
    void rosterGroupsBySettlementElseOwner() {
        UUID owner = UUID.randomUUID();
        Roster roster = new Roster();
        roster.put(entry(A, "Ulf", owner, S1));
        roster.put(entry(B, "Ulf", owner, null));
        assertEquals(0, roster.number(A));
        assertEquals(0, roster.number(B), "a member and a personal guard of one owner are different groups");
        roster.put(entry(C, "Ulf", null, S1));
        assertEquals(1, roster.number(A));
        assertEquals(2, roster.number(C));
        roster.removeSettlement(S1);
        assertEquals(1, roster.number(B), "A became personal: B was there first");
        assertEquals(2, roster.number(A));
        assertEquals(0, roster.number(C), "a stray has none");
        roster.put(entry(A, "Ulf", null, null));
        assertEquals(0, roster.number(A));
    }

    @Test
    void numbersSurviveSavingAndOldSavesGetThemOnce() {
        GarrisonData data = new GarrisonData();
        UUID owner = UUID.randomUUID();
        data.putRoster(entry(C, "Ulf", owner, null));
        data.putRoster(entry(A, "Ulf", owner, null));
        data.putRoster(entry(B, "Ulf", owner, null));
        data.removeRoster(C);
        assertEquals(List.of(2, 3), List.of(data.guardNumber(A), data.guardNumber(B)));

        var json = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow().getAsJsonObject();
        GarrisonData back = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(List.of(2, 3), List.of(back.guardNumber(A), back.guardNumber(B)));
        assertFalse(back.isDirty(), "nothing new to save");

        // One damaged entry: only that guard gets a new number, the other one keeps its own.
        json.getAsJsonArray("guard_numbers").set(0, new com.google.gson.JsonPrimitive("junk"));
        GarrisonData partly = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(List.of(1, 3), List.of(partly.guardNumber(A), partly.guardNumber(B)));

        json.remove("guard_numbers");
        GarrisonData old = GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        assertEquals(List.of(1, 2), List.of(old.guardNumber(A), old.guardNumber(B)));
        assertTrue(old.isDirty(), "the new numbers are saved");
    }

    @Test
    void aSavedNumberUsedTwiceIsRepaired() {
        UUID owner = UUID.randomUUID();
        Roster roster = new Roster(List.of(entry(A, "Ulf", owner, null), entry(B, "Ulf", owner, null)),
                List.of(new GuardNumber(A, 4), new GuardNumber(B, 4)));
        assertEquals(4, roster.number(A));
        assertEquals(1, roster.number(B));
    }

    @Test
    void label() {
        assertEquals("Ulf #2", GuardNumber.label("Ulf", 2));
        assertEquals("Ulf", GuardNumber.label("Ulf", 0));
    }
}
