package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.settlement.Memberships;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Players of very bad reputation ({@code hostileReputation}) who hit a settlement's guard: for a while all its guards
 * nearby attack them, blacklisted or not, PvP on or off, the owner and whitelist included. Personal guards have no
 * settlement and never take part. {@link BlacklistTargets#applies} asks here. Server only, not saved.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class Outlaws {
    /** How long one hit counts (30 seconds); every further hit starts it again. */
    public static final int TICKS = 600;

    private record Key(UUID settlement, UUID player) {}

    /** The server tick at which the hostility ends. */
    private static final Map<Key, Integer> UNTIL = new HashMap<>();

    private Outlaws() {}

    /** After the reputation loss of the hit, so the hit that crosses the line counts. */
    public static void onGuardHurt(ServerPlayer player, Guard guard) {
        MinecraftServer server = player.level().getServer();
        GarrisonData data = GarrisonData.get(server);
        if (data.standing(player.getUUID()).reputation() > GarrisonConfig.HOSTILE_REPUTATION.get()) return;
        int now = server.getTickCount();
        UNTIL.values().removeIf(until -> now >= until);
        Memberships.settlementOf(data, guard.getData(ModAttachments.GUARD_DUTY))
                .ifPresent(s -> UNTIL.put(new Key(s.id(), player.getUUID()), now + TICKS));
    }

    static boolean hostile(MinecraftServer server, UUID settlement, UUID player) {
        if (UNTIL.isEmpty()) return false;
        Integer until = UNTIL.get(new Key(settlement, player));
        return until != null && server.getTickCount() < until;
    }

    /** Dying settles it: nobody is hunted after the respawn. */
    @SubscribeEvent
    static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) UNTIL.keySet().removeIf(k -> k.player().equals(player.getUUID()));
    }

    @SubscribeEvent
    static void onStopped(ServerStoppedEvent event) {
        UNTIL.clear();
    }
}
