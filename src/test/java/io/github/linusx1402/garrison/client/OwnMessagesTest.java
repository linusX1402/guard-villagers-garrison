package io.github.linusx1402.garrison.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class OwnMessagesTest {
    @Test
    void ownTranslationsAreOurs() {
        assertTrue(OwnMessages.isOurs(Component.translatable("message.guardvillagersgarrison.net.assigned")));
        assertTrue(OwnMessages.isOurs(Component.translatable("message.guardvillagersgarrison.territory.no_rank", 3)));
        assertTrue(OwnMessages.isOurs(Component.translatable("garrison.reputation.rank_ready")));
    }

    @Test
    void wrappedOwnTranslationIsOurs() {
        assertTrue(OwnMessages.isOurs(Component.empty().append(Component.translatable("message.guardvillagersgarrison.net.assigned"))));
    }

    @Test
    void foreignTranslationsAreNot() {
        assertFalse(OwnMessages.isOurs(Component.translatable("record.nowPlaying", "x")));
        assertFalse(OwnMessages.isOurs(Component.translatable("mount.onboard", "Shift")));
        assertFalse(OwnMessages.isOurs(Component.translatable("othermod.garrison.x")));
    }

    @Test
    void literalsAreNot() {
        assertFalse(OwnMessages.isOurs(Component.literal("message.guardvillagersgarrison.net.assigned")));
        assertFalse(OwnMessages.isOurs(Component.literal("hello")));
        assertFalse(OwnMessages.isOurs(Component.empty()));
    }
}
