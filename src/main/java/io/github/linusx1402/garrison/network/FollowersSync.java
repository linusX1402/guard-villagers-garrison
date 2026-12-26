package io.github.linusx1402.garrison.network;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Tells each player which loaded guards follow them now (for the marker above the head). Twice a second one pass over the
 * guards of every level with players finds all of them; a payload goes out only when a player's list changed.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class FollowersSync {
    private static final int CHECK_INTERVAL = 10;
    private static final Map<UUID, List<Integer>> LAST = new HashMap<>();

    private FollowersSync() {}

    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % CHECK_INTERVAL == 0) refresh(event.getServer());
    }

    public static void refresh(MinecraftServer server) {
        Map<UUID, List<Integer>> now = new HashMap<>();
        for (ServerLevel level : server.getAllLevels()) {
            if (level.players().isEmpty()) continue;
            for (Guard guard : level.getEntities(GuardEntityType.GUARD.get(), g -> g.isAlive() && g.isFollowing())) {
                ServerPlayer leader = leader(guard, level);
                if (leader != null) now.computeIfAbsent(leader.getUUID(), k -> new ArrayList<>()).add(guard.getId());
            }
        }
        for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
            List<Integer> ids = now.getOrDefault(player.getUUID(), List.of()).stream().sorted().toList();
            if (ids.equals(LAST.getOrDefault(player.getUUID(), List.of()))) continue;
            if (ids.isEmpty()) LAST.remove(player.getUUID()); else LAST.put(player.getUUID(), ids);
            GarrisonNetwork.send(player, new FollowersPayload(ids));
        }
    }

    /** The player in this level whom the guard follows; without a leader it is a base mod follow (Hero of the Village). */
    private static @Nullable ServerPlayer leader(Guard guard, ServerLevel level) {
        Optional<UUID> leader = guard.getData(ModAttachments.GUARD_DUTY).leader();
        if (leader.isPresent()) {
            return !DutyState.isHoldingForLeader(guard) && level.getPlayerByUUID(leader.get()) instanceof ServerPlayer p ? p : null;
        }
        return guard.getOwner() instanceof ServerPlayer p && p.level() == level ? p : null;
    }

    @SubscribeEvent
    static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST.remove(event.getEntity().getUUID());
    }
}
