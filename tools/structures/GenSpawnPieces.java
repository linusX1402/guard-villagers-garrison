import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

/**
 * Generates the spawn templates of the village stable: {@code village/common/spawn/horse}, {@code .../mounted_guard},
 * {@code .../camel} and {@code .../mounted_camel_guard}. Each is one {@code minecraft:jigsaw} block ({@code down_south}, name and target {@code minecraft:bottom}, pool
 * {@code minecraft:empty}, final state {@code structure_void}) and no entity. A stable jigsaw places such a piece through
 * the pools {@code village/common/horses}, {@code .../mounted_guards}, {@code .../camels} and
 * {@code .../mounted_camel_guards}; what spawns there is decided by code, since a
 * template can only hold fixed data.
 *
 * <p>Why 1x1x1: the child always fits inside the stable, whatever space the jigsaw has around it.
 *
 * <p>Run from the repository root (JDK 25, single-file source launch):
 * <pre>
 *     java tools/structures/GenSpawnPieces.java
 * </pre>
 * Writing is idempotent: gzip carries no timestamp, and a file whose bytes would not change is left alone. The NBT writer
 * is a copy of the one in {@code GenStreets}.
 */
public class GenSpawnPieces {
    static final Path OUT = Path.of("src/main/resources/data/guardvillagersgarrison/structure/village/common/spawn");
    static final int DATA_VERSION = 5141;
    static final List<String> PIECES = List.of("horse", "mounted_guard", "camel", "mounted_camel_guard");

    public static void main(String[] args) throws IOException {
        for (String piece : PIECES) write(OUT.resolve(piece + ".nbt"), build());
    }

    static Map<String, Object> build() {
        Map<String, Object> jigsaw = new LinkedHashMap<>();
        jigsaw.put("joint", "aligned");
        jigsaw.put("final_state", "minecraft:structure_void");
        jigsaw.put("name", "minecraft:bottom");
        jigsaw.put("pool", "minecraft:empty");
        jigsaw.put("id", "minecraft:jigsaw");
        jigsaw.put("target", "minecraft:bottom");

        Map<String, Object> block = new LinkedHashMap<>();
        block.put("pos", List.of(0, 0, 0));
        block.put("state", 0);
        block.put("nbt", jigsaw);

        Map<String, Object> state = new LinkedHashMap<>();
        state.put("id", "minecraft:jigsaw");
        state.put("properties", Map.of("orientation", "down_south"));

        Map<String, Object> root = new LinkedHashMap<>();
        root.put("size", List.of(1, 1, 1));
        root.put("entities", new ArrayList<>());
        root.put("blocks", List.of(block));
        root.put("palette", List.of(state));
        root.put("DataVersion", DATA_VERSION);
        return root;
    }

    static void write(Path file, Map<String, Object> root) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes))) {
            out.writeByte(10);
            out.writeUTF("");
            writePayload(out, root);
        }
        byte[] data = bytes.toByteArray();
        if (Files.exists(file) && Arrays.equals(Files.readAllBytes(file), data)) {
            System.out.println("unchanged " + file);
            return;
        }
        Files.createDirectories(file.getParent());
        Files.write(file, data);
        System.out.println("wrote " + file);
    }

    static int tagType(Object o) {
        if (o instanceof Integer) return 3;
        if (o instanceof String) return 8;
        if (o instanceof List) return 9;
        if (o instanceof Map) return 10;
        throw new IllegalArgumentException(String.valueOf(o));
    }

    @SuppressWarnings("unchecked")
    static void writePayload(DataOutputStream out, Object o) throws IOException {
        switch (o) {
            case Integer i -> out.writeInt(i);
            case String s -> out.writeUTF(s);
            case List<?> l -> {
                out.writeByte(l.isEmpty() ? 0 : tagType(l.get(0)));
                out.writeInt(l.size());
                for (Object e : l) writePayload(out, e);
            }
            case Map<?, ?> m -> {
                for (Map.Entry<String, Object> e : ((Map<String, Object>) m).entrySet()) {
                    out.writeByte(tagType(e.getValue()));
                    out.writeUTF(e.getKey());
                    writePayload(out, e.getValue());
                }
                out.writeByte(0);
            }
            default -> throw new IllegalArgumentException(String.valueOf(o));
        }
    }
}
