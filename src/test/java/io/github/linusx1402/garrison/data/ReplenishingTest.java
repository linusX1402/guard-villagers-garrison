package io.github.linusx1402.garrison.data;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.github.linusx1402.garrison.rules.ReplenishRules;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ReplenishingTest {
    private static Replenishing decode(String json) {
        return Replenishing.CODEC.parse(JsonOps.INSTANCE, JsonParser.parseString(json)).getOrThrow();
    }

    @Test
    void roundTrip() {
        UUID settlement = UUID.randomUUID(), a = UUID.randomUUID(), b = UUID.randomUUID();
        Replenishing data = new Replenishing();
        data.put(new Replenishing.Entry(settlement, 4242, true, true, Set.of(a, b)));
        JsonElement json = Replenishing.CODEC.encodeStart(JsonOps.INSTANCE, data).getOrThrow();
        Replenishing back = Replenishing.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        Replenishing.Entry e = back.entry(settlement);
        assertEquals(4242, e.nextDue());
        assertTrue(e.seen());
        assertEquals(Set.of(a, b), e.tracked());
    }

    @Test
    void badEntryIsDroppedTheRestKept() {
        UUID good = UUID.randomUUID();
        Replenishing data = decode("{\"entries\":[{\"settlement\":\"not a uuid\"},5,{\"next_due\":3},"
                + "{\"settlement\":" + uuidJson(good) + ",\"next_due\":\"soon\",\"seen\":7,\"tracked\":[\"x\"],\"extra\":1}],\"other\":2}");
        assertEquals(1, data.size());
        Replenishing.Entry e = data.entry(good);
        assertEquals(ReplenishRules.NONE, e.nextDue());
        assertFalse(e.seen());
        assertTrue(e.tracked().isEmpty());
    }

    @Test
    void emptyAndMissingAreFine() {
        assertEquals(0, decode("{}").size());
        assertEquals(0, decode("{\"entries\":[]}").size());
        assertEquals(0, decode("{\"entries\":\"junk\"}").size());
        UUID id = UUID.randomUUID();
        assertEquals(Replenishing.Entry.fresh(id), new Replenishing().entry(id));
    }

    private static String uuidJson(UUID id) {
        long m = id.getMostSignificantBits(), l = id.getLeastSignificantBits();
        JsonArray array = new JsonArray();
        array.add((int) (m >> 32));
        array.add((int) m);
        array.add((int) (l >> 32));
        array.add((int) l);
        return array.toString();
    }
}
