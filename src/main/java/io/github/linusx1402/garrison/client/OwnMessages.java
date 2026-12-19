package io.github.linusx1402.garrison.client;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

/** Decides which overlay messages belong to this mod; everything else stays vanilla's (and other mods') business. */
public final class OwnMessages {
    private static final String[] PREFIXES = {"message.guardvillagersgarrison.", "garrison."};

    private OwnMessages() {}

    /**
     * True when the message is a translation of one of our keys. A refusal may be wrapped in an empty literal with
     * the real text appended, so an empty root is judged by its first sibling.
     */
    public static boolean isOurs(Component message) {
        if (message.getContents() instanceof TranslatableContents t) return ours(t.getKey());
        if (message.getContents().equals(net.minecraft.network.chat.contents.PlainTextContents.EMPTY) && !message.getSiblings().isEmpty()) {
            return isOurs(message.getSiblings().getFirst());
        }
        return false;
    }

    private static boolean ours(String key) {
        for (String p : PREFIXES) if (key.startsWith(p)) return true;
        return false;
    }
}
