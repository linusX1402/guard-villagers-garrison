package io.github.linusx1402.garrison.gametestselect;

import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.gametest.framework.GameTestInstance;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

/**
 * Dev only: picks the GameTests of this run out of all registered ones, so test classes need no code for it.
 * GARRISON_ONLY (a regex) keeps the tests whose whole name matches. GARRISON_SHARD=k/n keeps part k of n; the n parts together
 * are all tests, each exactly once.
 */
@Mod("garrison_gametest_select")
public final class GameTestSelect {
    private static final Logger LOGGER = LogUtils.getLogger();

    public static Collection<Holder.Reference<GameTestInstance>> select(Collection<Holder.Reference<GameTestInstance>> all) {
        String only = System.getenv("GARRISON_ONLY");
        String shard = System.getenv("GARRISON_SHARD");
        boolean filter = only != null && !only.isBlank();
        boolean split = shard != null && !shard.isBlank();
        if (!filter && !split) return all;

        // Sorted, so every part of a split run sees the same order. Neighbours, often equally slow, land in different parts.
        List<Holder.Reference<GameTestInstance>> tests = all.stream()
                .filter(test -> !filter || test.key().identifier().getPath().matches(only))
                .sorted(Comparator.comparing(test -> test.key().identifier().toString()))
                .toList();
        int matching = tests.size();
        if (split) tests = part(tests, shard);
        // Passing without having run anything would look like success.
        if (tests.isEmpty()) throw new IllegalStateException("No GameTests for GARRISON_ONLY=" + only + " GARRISON_SHARD=" + shard);
        LOGGER.info("Selected {} of {} GameTests (GARRISON_ONLY={}, matching {}, GARRISON_SHARD={})", tests.size(), all.size(), only, matching, shard);
        return tests;
    }

    private static <T> List<T> part(List<T> tests, String shard) {
        if (!shard.matches("[1-9]\\d?/[1-9]\\d?")) throw new IllegalArgumentException("GARRISON_SHARD must be k/n, is " + shard);
        int slash = shard.indexOf('/');
        int k = Integer.parseInt(shard.substring(0, slash));
        int n = Integer.parseInt(shard.substring(slash + 1));
        if (k > n) throw new IllegalArgumentException("GARRISON_SHARD must be k/n with k <= n, is " + shard);
        List<T> part = new ArrayList<>();
        for (int i = k - 1; i < tests.size(); i += n) part.add(tests.get(i));
        return part;
    }
}
