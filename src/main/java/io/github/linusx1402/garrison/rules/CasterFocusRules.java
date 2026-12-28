package io.github.linusx1402.garrison.rules;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/** Which guards of a fighting group go for casters (witches, evokers). Pure: blocks and ticks. */
public final class CasterFocusRules {
    public static final double GROUP_RADIUS = 16;
    public static final int SECOND_FOCUS_AT = 6;
    public static final double MELEE_RADIUS = 8;
    public static final double SELF_DEFENCE_RADIUS = 3;
    public static final int CLAIM_TTL = 100;
    public static final int RENEW = 20;
    public static final int PAUSE = 60;
    public static final int LOST_SIGHT = 40;
    public static final int RECLAIM_COOLDOWN = 60;
    /** A hit this recent makes a close enemy a reason to pause the focus. */
    public static final int PAUSE_HIT_WINDOW = 40;

    /** {@code score}: higher = nearer and visible (the caller computes it). */
    public record CasterC(int id, double score) {}

    /**
     * {@code dist}: distance to each caster by caster id (missing = unreachable). {@code claim}: caster id this guard already
     * focuses, or null.
     */
    public record GuardC(int id, boolean ranged, boolean eligible, Map<Integer, Double> dist, @Nullable Integer claim) {}

    public record Assign(int guardId, int casterId) {}

    private CasterFocusRules() {}

    public static int slotsPerCaster(int group) {
        if (group < 2) return 0;
        return group >= SECOND_FOCUS_AT ? 2 : 1;
    }

    public static int maxFocusers(int group) {
        return group < 2 ? 0 : group / 2;
    }

    public static boolean mayClaim(boolean ranged, double dist, double rangedReach, boolean visible, boolean inZone,
                                   boolean hitRecently, int group) {
        if (group < 2) return false;
        if (ranged) return visible && dist <= rangedReach;
        return dist <= MELEE_RADIUS && inZone && !hitRecently;
    }

    /** Pause for a close enemy that hit the guard. Vexes never pause it. */
    public static boolean shouldPause(double enemyDist, int sinceHitMe, boolean enemyLowPriority) {
        return !enemyLowPriority && enemyDist <= SELF_DEFENCE_RADIUS && sinceHitMe <= PAUSE_HIT_WINDOW;
    }

    /**
     * Best caster first; per caster, guards that already hold it keep it, then free eligible guards fill the slots, ranged
     * before melee, nearer first. Total at most {@link #maxFocusers}, one caster per guard. Group = all guards passed in.
     */
    public static List<Assign> assign(List<CasterC> casters, List<GuardC> guards) {
        int group = guards.size();
        int slots = slotsPerCaster(group);
        int max = maxFocusers(group);
        List<CasterC> order = new ArrayList<>(casters);
        order.sort(Comparator.comparingDouble(CasterC::score).reversed().thenComparingInt(CasterC::id));
        List<Assign> out = new ArrayList<>();
        Set<Integer> used = new HashSet<>();
        // keepers first, so a stable claim is never stolen by a better placed guard
        for (CasterC c : order) {
            int n = 0;
            List<GuardC> keepers = new ArrayList<>();
            for (GuardC g : guards) if (g.eligible() && g.claim() != null && g.claim() == c.id()) keepers.add(g);
            keepers.sort(Comparator.comparingInt(GuardC::id));
            for (GuardC g : keepers) {
                if (n >= slots || out.size() >= max) break;
                out.add(new Assign(g.id(), c.id()));
                used.add(g.id());
                n++;
            }
        }
        for (CasterC c : order) {
            int n = (int) out.stream().filter(a -> a.casterId() == c.id()).count();
            while (n < slots && out.size() < max) {
                GuardC pick = null;
                for (GuardC g : guards) {
                    if (!g.eligible() || used.contains(g.id()) || !g.dist().containsKey(c.id())) continue;
                    if (pick == null || better(g, pick, c.id())) pick = g;
                }
                if (pick == null) break;
                out.add(new Assign(pick.id(), c.id()));
                used.add(pick.id());
                n++;
            }
        }
        return out;
    }

    private static boolean better(GuardC a, GuardC b, int caster) {
        if (a.ranged() != b.ranged()) return a.ranged();
        double da = a.dist().get(caster), db = b.dist().get(caster);
        if (da != db) return da < db;
        return a.id() < b.id();
    }
}
