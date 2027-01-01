package io.github.linusx1402.garrison.config;

import com.electronwill.nightconfig.core.UnmodifiableConfig;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Decides which values of the old LOCAL config file move into the new SYNCED config. Pure: it takes parsed values and
 * returns what to set, so it is tested without a server or files ({@link ConfigMigrationFiles} does the file work).
 *
 * <p>Rules: a value is carried over when its path still exists in the new spec and it differs from the default. Paths
 * that no longer exist are dropped. Numbers outside the range are clamped into it. Values of the wrong type are skipped.
 * A value the new file already holds and that differs from the default is kept (the new file wins).
 */
public final class ConfigMigration {
    /** One value of the new spec: dotted path, default, and range bounds (null when the value has no range). */
    public record Entry(String path, Object def, Comparable<?> min, Comparable<?> max) {}

    /** What to set in the new config, and what was dropped, clamped, skipped or kept, for the log. */
    public record Result(Map<String, Object> toSet, List<String> dropped, List<String> clamped, List<String> skipped,
            List<String> kept) {
        public boolean isEmpty() {
            return toSet.isEmpty();
        }
    }

    /** Defaults that changed: dotted path to {old default, new default}. A value that still is the old default moves once. */
    public static final Map<String, int[]> OLD_DEFAULTS = Map.of("distances.homeRadius", new int[] {32, 16});

    private ConfigMigration() {}

    /**
     * What to set so values that still hold an old default get the new one. A value other than the old default (a number
     * somebody chose, or a missing key) stays untouched. The caller applies this once per config file, see
     * {@link ConfigMigrationFiles#moveOldDefaults}.
     */
    public static Map<String, Object> movedDefaults(Map<String, Object> target) {
        Map<String, Object> toSet = new LinkedHashMap<>();
        OLD_DEFAULTS.forEach((path, change) -> {
            if (target.get(path) instanceof Number n && !(n instanceof Double) && !(n instanceof Float)
                    && n.longValue() == change[0]) {
                toSet.put(path, change[1]);
            }
        });
        return toSet;
    }

    /**
     * @param oldValues dotted path to value, as read from the old file
     * @param target dotted path to value of the new file as it is now (empty when it does not exist yet)
     * @param entries the new spec's values by dotted path
     */
    public static Result plan(Map<String, Object> oldValues, Map<String, Object> target, Map<String, Entry> entries) {
        Map<String, Object> toSet = new LinkedHashMap<>();
        List<String> dropped = new ArrayList<>();
        List<String> clamped = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        List<String> kept = new ArrayList<>();
        for (Map.Entry<String, Object> e : oldValues.entrySet()) {
            String path = e.getKey();
            Entry entry = entries.get(path);
            if (entry == null) {
                dropped.add(path);
                continue;
            }
            Converted c = convert(e.getValue(), entry);
            if (c == null) {
                skipped.add(path);
                continue;
            }
            if (c.clamped) clamped.add(path);
            if (Objects.equals(c.value, entry.def())) continue;
            Object now = target.get(path);
            if (now != null) {
                Converted current = convert(now, entry);
                if (current != null && Objects.equals(current.value, c.value)) continue;
                if (current != null && !Objects.equals(current.value, entry.def())) {
                    kept.add(path);
                    continue;
                }
            }
            toSet.put(path, c.value);
        }
        return new Result(toSet, dropped, clamped, skipped, kept);
    }

    private record Converted(Object value, boolean clamped) {}

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Converted convert(Object raw, Entry entry) {
        Object def = entry.def();
        if (raw == null || def == null) return null;
        if (def instanceof Integer || def instanceof Long) {
            if (!(raw instanceof Number n)) return null;
            if (raw instanceof Double || raw instanceof Float) {
                double d = n.doubleValue();
                if (Double.isNaN(d) || d != Math.rint(d)) return null;
            }
            long v = n.longValue();
            long min = entry.min() instanceof Number m ? m.longValue() : (def instanceof Integer ? Integer.MIN_VALUE : Long.MIN_VALUE);
            long max = entry.max() instanceof Number m ? m.longValue() : (def instanceof Integer ? Integer.MAX_VALUE : Long.MAX_VALUE);
            long c = Math.max(min, Math.min(max, v));
            Object value = def instanceof Integer ? (Object) (int) c : (Object) c;
            return new Converted(value, c != v);
        }
        if (def instanceof Double || def instanceof Float) {
            if (!(raw instanceof Number n)) return null;
            double v = n.doubleValue();
            if (Double.isNaN(v)) return null;
            double min = entry.min() instanceof Number m ? m.doubleValue() : -Double.MAX_VALUE;
            double max = entry.max() instanceof Number m ? m.doubleValue() : Double.MAX_VALUE;
            double c = Math.max(min, Math.min(max, v));
            return new Converted(c, c != v);
        }
        if (!def.getClass().isInstance(raw)) return null;
        if (entry.min() != null && entry.max() != null && raw instanceof Comparable cmp) {
            if (cmp.compareTo(entry.min()) < 0) return new Converted(entry.min(), true);
            if (cmp.compareTo(entry.max()) > 0) return new Converted(entry.max(), true);
        }
        return new Converted(raw, false);
    }

    /** Every value of a built spec, by dotted path. */
    public static Map<String, Entry> entriesOf(ModConfigSpec spec) {
        Map<String, Entry> out = new LinkedHashMap<>();
        collect(spec.getSpec(), "", out);
        return out;
    }

    private static void collect(UnmodifiableConfig config, String prefix, Map<String, Entry> out) {
        for (Map.Entry<String, Object> e : config.valueMap().entrySet()) {
            String path = prefix.isEmpty() ? e.getKey() : prefix + "." + e.getKey();
            if (e.getValue() instanceof UnmodifiableConfig sub) {
                collect(sub, path, out);
            } else if (e.getValue() instanceof ModConfigSpec.ValueSpec vs) {
                ModConfigSpec.Range<?> range = vs.getRange();
                out.put(path, new Entry(path, vs.getDefault(), range == null ? null : range.getMin(), range == null ? null : range.getMax()));
            }
        }
    }

    /** A parsed config flattened to dotted paths. */
    public static Map<String, Object> flatten(UnmodifiableConfig config) {
        Map<String, Object> out = new LinkedHashMap<>();
        flatten(config, "", out);
        return out;
    }

    private static void flatten(UnmodifiableConfig config, String prefix, Map<String, Object> out) {
        for (Map.Entry<String, Object> e : config.valueMap().entrySet()) {
            String path = prefix.isEmpty() ? e.getKey() : prefix + "." + e.getKey();
            if (e.getValue() instanceof UnmodifiableConfig sub) flatten(sub, path, out);
            else out.put(path, e.getValue());
        }
    }
}
