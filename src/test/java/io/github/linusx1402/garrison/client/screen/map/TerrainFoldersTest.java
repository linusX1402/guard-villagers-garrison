package io.github.linusx1402.garrison.client.screen.map;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class TerrainFoldersTest {
    private static void assertSafe(String raw) {
        String s = TerrainFolders.safeName(raw);
        assertFalse(s.isEmpty(), raw);
        assertTrue(s.matches("[a-z0-9._-]+"), s);
        assertFalse(s.startsWith(".") || s.endsWith("."), s);
        assertFalse(s.contains(".."), s);
        assertTrue(s.length() <= 60, s);
    }

    @Test
    void hostileInputsStayOneSafeSegment() {
        String[] raw = {"..", ".", "../../etc", "a/b", "a\\b", "C:\\x", "host:25565", "[::1]:25565", "", " ", "...",
                "x.", "CON", "con.txt", "NUL", "com1", "LPT9.log", "AUX.", "a".repeat(500), "é", "a\u0000b", "~", "/abs"};
        for (String s : raw) assertSafe(s);
        assertTrue(TerrainFolders.safeName("con").startsWith("_con"));
        assertTrue(TerrainFolders.safeName("COM1.example.com").startsWith("_com1"));
    }

    @Test
    void cleanNamesStayAndChangedOnesDoNotCollide() {
        assertEquals("play.example.com", TerrainFolders.safeName("play.example.com"));
        assertNotEquals(TerrainFolders.safeName("a:b"), TerrainFolders.safeName("a/b"));
        assertNotEquals(TerrainFolders.safeName("a".repeat(100)), TerrainFolders.safeName("a".repeat(101)));
        assertEquals(TerrainFolders.safeName("a:b"), TerrainFolders.safeName("a:b"));
    }
}
