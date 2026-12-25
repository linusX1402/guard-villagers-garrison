package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.command.PostHolders;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.RosterEntry;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.model.Territory;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.GlobalPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;

/** Roster prune keeps the entry of an unloaded guard that holds an existing post, and its number; a free old one goes. */
// Dedicated-server dist only: the integrated server of runClient would otherwise sync these tests to the client and fail the join.
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class RosterPruneGameTests {
    private static final int Z = -152_000;

    private RosterPruneGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "roster_prune_keeps_post_holder", 300, -96_000, Z, RosterPruneGameTests::keepsPostHolder);
    }

    private static RosterEntry entry(M3aArena a, Settlement s, UUID id, UUID owner, Optional<UUID> territory, Optional<UUID> post) {
        RosterEntry e = new RosterEntry(id, "", Optional.of(owner), Optional.of(s.id()),
                post.isPresent() ? GuardRole.POST : GuardRole.HOME, territory, GlobalPos.of(a.level.dimension(), a.ground(4, 4)),
                0L, 10L, false, false, Optional.empty(), post, Optional.empty(), Optional.of(GlobalPos.of(s.dimension(), s.center())));
        a.data().putRoster(e);
        a.onRelease(() -> a.data().removeRoster(id));
        return e;
    }

    private static void keepsPostHolder(M3aArena a) {
        Settlement s = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.ground(0, 0));
        a.onRelease(() -> a.data().removeSettlement(s.id()));
        UUID owner = UUID.randomUUID();
        Post post = new Post(UUID.randomUUID(), a.ground(2, 2));
        Territory territory = Territory.create(UUID.randomUUID(), "T", s.id(), owner).withPosts(List.of(post));
        a.data().putTerritory(territory);
        a.onRelease(() -> a.data().removeTerritory(territory.id()));

        UUID holder = UUID.randomUUID();
        UUID gonePost = UUID.randomUUID();
        UUID free = UUID.randomUUID();
        entry(a, s, holder, owner, Optional.of(territory.id()), Optional.of(post.id()));
        entry(a, s, gonePost, owner, Optional.of(territory.id()), Optional.of(UUID.randomUUID()));
        entry(a, s, free, owner, Optional.empty(), Optional.empty());
        int number = a.data().guardNumber(holder);

        a.data().pruneRoster(Long.MAX_VALUE / 2, 1, uuid -> false);
        a.check(a.data().rosterEntry(holder).isPresent(), "the holder of an existing post is kept");
        a.check(a.data().guardNumber(holder) == number, "and keeps its number");
        a.check(a.data().rosterEntry(free).isEmpty(), "an old guard without a post is forgotten");
        a.check(a.data().rosterEntry(gonePost).isEmpty(), "an old guard whose post is gone is forgotten");
        long holders = PostHolders.claims(a.level.getServer(), java.util.stream.Stream.of(holder, gonePost, free).map(id -> a.data().rosterEntry(id)).flatMap(Optional::stream)
                .filter(e -> e.post().equals(Optional.of(post.id()))).toList()).size();
        a.check(holders == 1, "the post has one holder: " + holders);
        a.finish();
    }
}
