package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.model.GuardNumber;
import io.github.linusx1402.garrison.network.Assigned;
import io.github.linusx1402.garrison.network.PersonalRow;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Who holds a post, for the assign page and the camp pick: a post is taken when another guard holds it. The guard's own
 * post stays free for it. Pure, so unit tests cover it.
 */
public final class PostSlots {
    private PostSlots() {}

    /**
     * The shown name of the guard that holds {@code post} (territory posts: from the server's per-shape list), empty when
     * it is free or the viewed guard holds it itself. A holder the server did not name gives {@code fallback}.
     */
    public static Optional<String> holder(UUID post, Optional<UUID> ownPost, List<Assigned> assigned, String fallback) {
        if (ownPost.isPresent() && ownPost.get().equals(post)) return Optional.empty();
        return Assigned.at(assigned, post).map(a -> a.holder().isEmpty() ? fallback : a.holder());
    }

    /** The same for the camp, from the viewer's own guard rows (loaded or not). {@code self} is the guard being ordered. */
    public static Optional<String> campHolder(UUID post, UUID self, List<PersonalRow> rows, String defaultName) {
        for (PersonalRow r : rows) {
            if (r.guard().equals(self) || r.assignment().post().filter(post::equals).isEmpty()) continue;
            return Optional.of(label(r, defaultName));
        }
        return Optional.empty();
    }

    /** "Ulf #2": the name (or the default name) and the fixed number. */
    public static String label(PersonalRow r, String defaultName) {
        return GuardNumber.label(r.name().isEmpty() ? defaultName : r.name(), r.assignment().number());
    }
}
