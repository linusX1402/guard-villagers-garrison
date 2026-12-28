package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.ai.Seats;
import io.github.linusx1402.garrison.model.GuardKind;
import io.github.linusx1402.garrison.rules.CommandPolicy.Order;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import tallestegg.guardvillagers.GuardVillagers;
import tallestegg.guardvillagers.common.entities.Guard;
import tallestegg.guardvillagers.common.entities.GuardContainer;
import tallestegg.guardvillagers.networking.GuardFollowPacket;
import tallestegg.guardvillagers.networking.GuardSetPatrolPosPacket;

/**
 * Decisions for the base mod's unprotected entry points. The mixins only call these methods, so the rules live
 * in one testable place and always go through {@link Authority} and {@link GuardOrders}.
 */
public final class Gates {
    private Gates() {}

    /** How a follow toggle by a player is handled. */
    enum FollowRoute { ORDERS, BASE, DENY }

    static FollowRoute routeFollow(ServerPlayer player, Guard guard, boolean baseAllows) {
        // The base route does not check the mode, and a bell or an open menu outlives a mode change.
        if (!Authority.isActing(player)) return FollowRoute.DENY;
        if (Authority.mayOrder(player, guard, Order.FOLLOW)) return FollowRoute.ORDERS;
        // Only strays keep the base behaviour: whoever passes the base check (Hero of the Village) may call them.
        // Village guards stay in their village, so they ignore the bell and the follow button.
        if (baseAllows && Authority.kindOf(guard) == GuardKind.STRAY) return FollowRoute.BASE;
        return FollowRoute.DENY;
    }

    /**
     * Bell: replaces the result of the base {@code canFollow} for one guard. The base mod toggles following right
     * after a true result, so the leader is recorded to match that toggle.
     */
    public static boolean bellMayFollow(Player player, Guard guard, boolean baseAllows) {
        if (!(player instanceof ServerPlayer serverPlayer)) return baseAllows;
        if (!GuardOrders.loaded(guard)) return false;
        if (pairBlocksBell(serverPlayer, guard)) return false;
        return switch (routeFollow(serverPlayer, guard, baseAllows)) {
            case ORDERS -> {
                GuardOrders.recordBaseToggle(guard, serverPlayer, !guard.isFollowing());
                yield true;
            }
            case BASE -> {
                GuardOrders.clearLeader(guard);
                yield true;
            }
            case DENY -> false;
        };
    }

    /**
     * The pair of a camel follows as one, through its driver: the bell skips the gunner (it has no follow state of its own),
     * and moves a driver only when the player may make the other rider follow too (as the Follow order demands).
     */
    private static boolean pairBlocksBell(ServerPlayer player, Guard guard) {
        var partner = Seats.pairOf(guard);
        if (partner.isEmpty()) return false;
        if (Seats.isGunner(guard) || Seats.steersForDriver(guard)) return true;
        return !Authority.mayOrder(player, partner.get(), Order.FOLLOW);
    }

    /** @return true when the base handler may run (only a stray, through Hero of the Village) */
    public static boolean followPacket(GuardFollowPacket packet, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return false;
        Guard guard = target(player, packet.entityId());
        if (guard == null) return false;
        if (!inventoryOpen(player, guard)) return refuse(player, "no_inventory");
        switch (routeFollow(player, guard, GuardVillagers.canFollow(player))) {
            case ORDERS -> {
                var result = guard.isFollowing() ? GuardOrders.stopFollowing(player, guard) : GuardOrders.follow(player, guard);
                tell(player, result);
                return false;
            }
            case BASE -> {
                GuardOrders.clearLeader(guard);
                return true;
            }
            default -> {
                return refuse(player, "denied");
            }
        }
    }

    /** @return true when the base handler may run (only for a stray, which keeps the base mod behaviour) */
    public static boolean patrolPacket(GuardSetPatrolPosPacket packet, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return false;
        Guard guard = target(player, packet.entityId());
        if (guard == null) return false;
        if (!Authority.isActing(player)) return false;
        if (!inventoryOpen(player, guard)) return refuse(player, "no_inventory");
        if (Authority.kindOf(guard) == GuardKind.STRAY) return true;
        // Press means "stand here", release means "back to the home spot", both as ordinary orders.
        var result = packet.pressed() ? GuardOrders.stay(player, guard, player.blockPosition())
                : GuardOrders.setHome(player, guard);
        tell(player, result);
        return false;
    }

    /** The menu must be this guard's own inventory: slot 0 sits in {@code guard.guardInventory}. */
    static boolean inventoryOpen(ServerPlayer player, Guard guard) {
        return player.containerMenu instanceof GuardContainer menu && !menu.slots.isEmpty()
                && menu.getSlot(0).container == guard.guardInventory;
    }

    private static Guard target(ServerPlayer player, int entityId) {
        Entity entity = player.level().getEntity(entityId);
        return entity instanceof Guard guard && GuardOrders.loaded(guard) ? guard : null;
    }

    private static boolean refuse(ServerPlayer player, String key) {
        tell(player, GuardOrders.Result.refuse(key));
        return false;
    }

    private static void tell(ServerPlayer player, GuardOrders.Result result) {
        Component refusal = result.refusal();
        if (refusal != null) player.sendSystemMessage(refusal, true);
    }
}
