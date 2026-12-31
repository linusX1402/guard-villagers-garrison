package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.ai.Seats;
import io.github.linusx1402.garrison.rules.CommandPolicy.Order;
import java.util.Optional;
import net.minecraft.server.level.ServerPlayer;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Both guards of one camel get off with one order. The gunner leaves first, so the driver is never handed over to a
 * gunner that is leaving too and keeps its duty. Each one leaves through {@link GuardOrders#dismount}, the single
 * dismount of today.
 */
public final class PairDismount {
    private PairDismount() {}

    /** Refuses {@code dismount_no_pair} for a guard without a partner; refuses both when the player may not command both. */
    public static GuardOrders.Result dismountBoth(ServerPlayer player, Guard guard) {
        Optional<Guard> partner = Seats.partner(guard);
        if (partner.isEmpty()) return GuardOrders.Result.refuse("dismount_no_pair");
        // Both checked before anyone moves, so a refusal changes nothing.
        if (!Authority.mayOrder(player, guard, Order.MOUNT) || !Authority.mayOrder(player, partner.get(), Order.MOUNT)) {
            return GuardOrders.Result.refuse("denied");
        }
        Guard gunner = Seats.isGunner(guard) ? guard : partner.get();
        Guard driver = gunner == guard ? partner.get() : guard;
        GuardOrders.Result first = GuardOrders.dismount(player, gunner);
        if (!first.success()) return first;
        return GuardOrders.dismount(player, driver);
    }
}
