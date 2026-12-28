package io.github.linusx1402.garrison.model;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;

/** One player's global reputation, rank and trust list. {@code commander} is permanent. */
public record PlayerStanding(double reputation, boolean commander, int defenceKills, boolean raidWon,
                             Map<Activity, RepeatCounter> activity, Map<UUID, RepeatCounter> helpBySettlement, Map<UUID, RepeatCounter> raidsBySettlement,
                             Set<UUID> trusted, String lastKnownName) {
    public static final PlayerStanding EMPTY =
            new PlayerStanding(0, false, 0, false, Map.of(), Map.of(), Map.of(), Set.of(), "");

    public static final Codec<PlayerStanding> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.DOUBLE.optionalFieldOf("reputation", 0.0).forGetter(PlayerStanding::reputation),
            Codec.BOOL.optionalFieldOf("commander", false).forGetter(PlayerStanding::commander),
            Codec.INT.optionalFieldOf("defence_kills", 0).forGetter(PlayerStanding::defenceKills),
            Codec.BOOL.optionalFieldOf("raid_won", false).forGetter(PlayerStanding::raidWon),
            Codec.unboundedMap(Activity.CODEC, RepeatCounter.CODEC).optionalFieldOf("activity", Map.of()).forGetter(PlayerStanding::activity),
            Codec.unboundedMap(UUIDUtil.STRING_CODEC, RepeatCounter.CODEC).optionalFieldOf("help_by_settlement", Map.of()).forGetter(PlayerStanding::helpBySettlement),
            Codec.unboundedMap(UUIDUtil.STRING_CODEC, RepeatCounter.CODEC).optionalFieldOf("raids_by_settlement", Map.of()).forGetter(PlayerStanding::raidsBySettlement),
            UUIDUtil.CODEC_SET.optionalFieldOf("trusted", Set.of()).forGetter(PlayerStanding::trusted),
            Codec.STRING.optionalFieldOf("last_known_name", "").forGetter(PlayerStanding::lastKnownName)).apply(i, PlayerStanding::new));

    public PlayerStanding {
        activity = Map.copyOf(activity);
        helpBySettlement = Map.copyOf(helpBySettlement);
        raidsBySettlement = Map.copyOf(raidsBySettlement);
        trusted = Set.copyOf(trusted);
    }

    public RepeatCounter activity(Activity type) {
        return activity.getOrDefault(type, RepeatCounter.ZERO);
    }

    public RepeatCounter help(UUID settlementId) {
        return helpBySettlement.getOrDefault(settlementId, RepeatCounter.ZERO);
    }

    public RepeatCounter raids(UUID settlementId) {
        return raidsBySettlement.getOrDefault(settlementId, RepeatCounter.ZERO);
    }

    /** Replaces the whole per-village raid map (the caller has already dropped counters that recovered to 0). */
    public PlayerStanding withRaids(Map<UUID, RepeatCounter> raids) {
        return new PlayerStanding(reputation, commander, defenceKills, raidWon, activity, helpBySettlement, raids, trusted, lastKnownName);
    }

    public boolean trusts(UUID player) {
        return trusted.contains(player);
    }

    public PlayerStanding withReputation(double reputation) {
        return new PlayerStanding(reputation, commander, defenceKills, raidWon, activity, helpBySettlement, raidsBySettlement, trusted, lastKnownName);
    }

    public PlayerStanding withCommander(boolean commander) {
        return new PlayerStanding(reputation, commander, defenceKills, raidWon, activity, helpBySettlement, raidsBySettlement, trusted, lastKnownName);
    }

    public PlayerStanding withDefenceKills(int defenceKills) {
        return new PlayerStanding(reputation, commander, defenceKills, raidWon, activity, helpBySettlement, raidsBySettlement, trusted, lastKnownName);
    }

    public PlayerStanding withRaidWon(boolean raidWon) {
        return new PlayerStanding(reputation, commander, defenceKills, raidWon, activity, helpBySettlement, raidsBySettlement, trusted, lastKnownName);
    }

    public PlayerStanding withActivity(Activity type, RepeatCounter counter) {
        Map<Activity, RepeatCounter> map = new HashMap<>(activity);
        map.put(type, counter);
        return new PlayerStanding(reputation, commander, defenceKills, raidWon, map, helpBySettlement, raidsBySettlement, trusted, lastKnownName);
    }

    public PlayerStanding withHelp(UUID settlementId, RepeatCounter counter) {
        Map<UUID, RepeatCounter> map = new HashMap<>(helpBySettlement);
        map.put(settlementId, counter);
        return new PlayerStanding(reputation, commander, defenceKills, raidWon, activity, map, raidsBySettlement, trusted, lastKnownName);
    }

    public PlayerStanding withTrusted(UUID player, boolean trusted) {
        Set<UUID> set = new HashSet<>(this.trusted);
        if (trusted) set.add(player); else set.remove(player);
        return new PlayerStanding(reputation, commander, defenceKills, raidWon, activity, helpBySettlement, raidsBySettlement, set, lastKnownName);
    }

    public PlayerStanding withLastKnownName(String lastKnownName) {
        return new PlayerStanding(reputation, commander, defenceKills, raidWon, activity, helpBySettlement, raidsBySettlement, trusted, lastKnownName);
    }
}
