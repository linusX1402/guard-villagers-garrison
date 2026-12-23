package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.settlement.Memberships;
import io.github.linusx1402.garrison.settlement.RosterLookup;
import io.github.linusx1402.garrison.model.Names;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.network.OrdersSync;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import io.github.linusx1402.garrison.settlement.SettlementNaming;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/** Board actions on the settlement itself. The caller has checked the board (reach, level, its settlement). */
public final class SettlementService {
    private static final String KEY = "message.guardvillagersgarrison.settlement.";

    private SettlementService() {}

    /**
     * Renames the settlement: needs the rank; the name is cleaned like a territory name and may not look like another
     * settlement's name ({@link Names#key}). A blank name drops the custom name, so the waystone name (looked up again)
     * or the generated one shows.
     */
    public static GuardOrders.Result rename(ServerPlayer player, Settlement settlement, @Nullable String raw) {
        MinecraftServer server = player.level().getServer();
        if (!Authority.isActing(player) || !Authority.hasRank(server, player.getUUID())) return refuse("no_rank");
        GarrisonData data = GarrisonData.get(server);
        if (raw == null || raw.isBlank()) {
            data.setCustomName(settlement.id(), "");
            SettlementNaming.refresh(server, settlement);
            return GuardOrders.Result.OK;
        }
        String name = TerritoryService.cleanName(raw);
        if (name == null) return refuse("bad_name");
        if (data.nameTaken(Names.key(name), settlement.id())) return refuse("name_taken");
        data.setCustomName(settlement.id(), name);
        return GuardOrders.Result.OK;
    }

    /** What a dissolve removed: the shown name it had and how many territories went. */
    public record Dissolved(String name, int territories) {}

    /**
     * Board action: any rank holder may dissolve the board's own settlement (proposed default, DECISIONS.md). The
     * caller has checked the board; {@code id} must be that board's settlement, so a stale or foreign id changes nothing.
     */
    public static GuardOrders.Result dissolve(ServerPlayer player, Settlement boardSettlement, UUID id) {
        MinecraftServer server = player.level().getServer();
        if (!Authority.isActing(player) || !Authority.hasRank(server, player.getUUID())) return refuse("no_rank");
        if (!boardSettlement.id().equals(id) || GarrisonData.get(server).settlement(id).isEmpty()) return refuse("foreign_settlement");
        dissolve(server, boardSettlement);
        return GuardOrders.Result.OK;
    }

    /**
     * The one dissolve path (board button and operator command; the callers check who may). Territories go through
     * the territory removal, so every guard assigned to one goes home to the old centre (interim rule until M3c:
     * every guard of the settlement goes home; DECISIONS.md) and tombstones keep that centre for unloaded guards.
     * Then the loaded members leave the settlement: owned ones become personal, unowned ones strays (interim until M3c-S3).
     * Unloaded members leave when they load (DutyState.repair); the roster drops them with the settlement.
     * Then the settlement itself goes: record, name, board bindings, activity entries. Standings, trust and
     * tombstones stay. A dissolved village is marked so detection does not register it again on the next guard tick.
     * Open board screens of the settlement are closed; open guard screens get a fresh view.
     */
    public static Dissolved dissolve(MinecraftServer server, Settlement settlement) {
        GarrisonData data = GarrisonData.get(server);
        String name = data.name(settlement.id());
        ServerLevel level = server.getLevel(settlement.dimension());
        List<Territory> territories = List.copyOf(data.territoriesOf(settlement.id()));
        for (Territory t : territories) TerritoryService.remove(server, level, settlement, t.id());
        for (RosterEntry entry : List.copyOf(data.members(settlement.id()))) {
            RosterLookup.loaded(server, entry)
                    .filter(g -> Memberships.isMemberOf(g.getData(io.github.linusx1402.garrison.registry.ModAttachments.GUARD_DUTY), settlement.id()))
                    .ifPresent(Memberships::leave);
        }
        if (settlement.kind() == SettlementKind.VILLAGE) data.markDissolved(settlement.dimension(), settlement.center());
        OrdersSync.closeBoards(server, settlement.id(), Component.translatable(KEY + "dissolved", name));
        data.removeSettlement(settlement.id());
        OrdersSync.pushAllGuardViews(server);
        OrdersSync.refreshAll(server);
        return new Dissolved(name, territories.size());
    }

    private static GuardOrders.Result refuse(String key) {
        return new GuardOrders.Result(Component.translatable(KEY + key));
    }
}
