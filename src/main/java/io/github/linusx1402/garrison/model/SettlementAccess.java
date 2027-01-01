package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.linusx1402.garrison.network.NetLimits;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;

/**
 * Who owns a settlement and who may or may not manage it. Invariants, enforced here and nowhere else: no owner and an empty whitelist means
 * both lists are empty (an abandoned settlement keeps its whitelist and then its blacklist); the owner is on neither list; nobody is on both lists (the blacklist wins); each list holds at
 * most {@link NetLimits#TRUSTED_PLAYERS} players; the sets are immutable and keep their order.
 *
 * @param owner     the owner, empty for an unowned settlement
 * @param whitelist players who manage the settlement together with the owner
 * @param blacklist players who are shut out of the settlement
 */
public record SettlementAccess(Optional<UUID> owner, Set<UUID> whitelist, Set<UUID> blacklist) {
    /** Unowned, no lists. */
    public static final SettlementAccess NONE = new SettlementAccess(Optional.empty(), Set.of(), Set.of());

    private static final Codec<List<UUID>> UUIDS = UUIDUtil.CODEC.listOf();

    public static final Codec<SettlementAccess> CODEC = RecordCodecBuilder.create(i -> i.group(
            UUIDUtil.CODEC.optionalFieldOf("owner").forGetter(SettlementAccess::owner),
            UUIDS.optionalFieldOf("whitelist", List.of()).forGetter(a -> List.copyOf(a.whitelist)),
            UUIDS.optionalFieldOf("blacklist", List.of()).forGetter(a -> List.copyOf(a.blacklist)))
            .apply(i, (owner, white, black) -> new SettlementAccess(owner, new LinkedHashSet<>(white), new LinkedHashSet<>(black))));

    public SettlementAccess {
        owner = owner == null ? Optional.empty() : owner;
        UUID o = owner.orElse(null);
        Set<UUID> black = capped(blacklist, o, Set.of());
        whitelist = capped(whitelist, o, black);
        blacklist = whitelist.isEmpty() && owner.isEmpty() ? Set.of() : black;
    }

    private static Set<UUID> capped(Set<UUID> in, UUID owner, Set<UUID> exclude) {
        List<UUID> out = new ArrayList<>();
        for (UUID id : in) {
            if (out.size() >= NetLimits.TRUSTED_PLAYERS) break;
            if (!id.equals(owner) && !exclude.contains(id)) out.add(id);
        }
        return Collections.unmodifiableSet(new LinkedHashSet<>(out));
    }

    /** True when nobody owns it and the whitelist is empty: anyone with the rank may claim it. */
    public boolean openToRank() {
        return owner.isEmpty() && whitelist.isEmpty();
    }

    /** A new owner. The new owner leaves both lists; no owner and an empty whitelist clears the blacklist too. */
    public SettlementAccess withOwner(Optional<UUID> newOwner) {
        return new SettlementAccess(newOwner, whitelist, blacklist);
    }

    /** Puts the player on the whitelist (and off the blacklist). Unchanged when unowned, for the owner, or when the list is full. */
    public SettlementAccess withWhitelisted(UUID player) {
        if (owner.isEmpty() || owner.get().equals(player) || whitelist.contains(player)) return this;
        if (full(false)) return this;
        Set<UUID> white = new LinkedHashSet<>(whitelist);
        white.add(player);
        Set<UUID> black = new LinkedHashSet<>(blacklist);
        black.remove(player);
        return new SettlementAccess(owner, white, black);
    }

    /** Puts the player on the blacklist (and off the whitelist). Unchanged when unowned, for the owner, or when the list is full. */
    public SettlementAccess withBlacklisted(UUID player) {
        if (owner.isEmpty() || owner.get().equals(player) || blacklist.contains(player)) return this;
        if (full(true)) return this;
        Set<UUID> white = new LinkedHashSet<>(whitelist);
        white.remove(player);
        Set<UUID> black = new LinkedHashSet<>(blacklist);
        black.add(player);
        return new SettlementAccess(owner, white, black);
    }

    /** Takes the player off both lists. The owner stays. */
    public SettlementAccess without(UUID player) {
        if (!whitelist.contains(player) && !blacklist.contains(player)) return this;
        Set<UUID> white = new LinkedHashSet<>(whitelist);
        white.remove(player);
        Set<UUID> black = new LinkedHashSet<>(blacklist);
        black.remove(player);
        return new SettlementAccess(owner, white, black);
    }

    /** True when the whitelist (or the blacklist) already holds the most players it may. */
    public boolean full(boolean blacklist) {
        return (blacklist ? this.blacklist : whitelist).size() >= NetLimits.TRUSTED_PLAYERS;
    }
}
