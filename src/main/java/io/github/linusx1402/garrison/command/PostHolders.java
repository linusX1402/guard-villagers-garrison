package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardNumber;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.rules.PostRules;
import io.github.linusx1402.garrison.settlement.RosterLookup;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import org.jetbrains.annotations.Nullable;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Who holds a post, for territories and camps. The saved roster names the candidates (members of the settlement, or the
 * camp owner's guards); a loaded one counts by its live duty, because its entry may lag behind within a tick, an unloaded one
 * by its entry, so it keeps its post. Never loads a chunk.
 */
public final class PostHolders {
    private PostHolders() {}

    /** The guard other than {@code except} that holds this post of the territory. */
    public static Optional<UUID> ofTerritory(MinecraftServer server, Territory territory, UUID post, @Nullable UUID except) {
        return PostRules.holder(claims(server, GarrisonData.get(server).members(territory.settlementId())), post, except);
    }

    /** The guard other than {@code except} that holds this post of {@code owner}'s camp. */
    public static Optional<UUID> ofCamp(MinecraftServer server, UUID owner, UUID post, @Nullable UUID except) {
        return PostRules.holder(claims(server, GarrisonData.get(server).ownedGuards(owner)), post, except);
    }

    /** What each guard on the list is assigned to now. */
    public static List<PostRules.Claim> claims(MinecraftServer server, List<RosterEntry> roster) {
        GarrisonData data = GarrisonData.get(server);
        List<PostRules.Claim> out = new ArrayList<>(roster.size());
        for (RosterEntry e : roster) {
            Optional<Guard> live = RosterLookup.loaded(server, e);
            if (live.isPresent()) {
                GuardDuty d = live.get().getData(ModAttachments.GUARD_DUTY);
                out.add(new PostRules.Claim(e.guard(), d.role(), d.territoryId(), d.postId(), walked(data, d.role(), d.territoryId(), d.routeId())));
            } else {
                out.add(new PostRules.Claim(e.guard(), e.role(), e.territory(), e.post(), walked(data, e.role(), e.territory(), e.route())));
            }
        }
        return out;
    }

    private static Optional<UUID> walked(GarrisonData data, GuardRole role, Optional<UUID> territory, Optional<UUID> route) {
        if (role == GuardRole.CAMP_ROUTE) return route;
        return territory.flatMap(data::territory).flatMap(t -> t.walkedRoute(route)).map(r -> r.id());
    }

    /**
     * The name screens and scroll texts show for a guard: its name (the live one when it is loaded), the plain "Guard"
     * when it has none, with its fixed number.
     */
    public static String shownName(MinecraftServer server, UUID guard) {
        Optional<RosterEntry> entry = GarrisonData.get(server).rosterEntry(guard);
        Component live = entry.flatMap(e -> RosterLookup.loaded(server, e)).map(Guard::getCustomName).orElse(null);
        String name = live != null ? live.getString() : entry.map(RosterEntry::name).orElse("");
        return GuardNumber.label(name.isBlank() ? GuardEntityType.GUARD.get().getDescription().getString() : name,
                GarrisonData.get(server).guardNumber(guard));
    }
}
