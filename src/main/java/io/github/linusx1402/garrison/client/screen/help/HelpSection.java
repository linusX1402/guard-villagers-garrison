package io.github.linusx1402.garrison.client.screen.help;

import io.github.linusx1402.garrison.client.screen.Host;
import java.util.function.Supplier;
import net.minecraft.world.item.ItemStack;

/** One foldable help section: its key (see {@link HelpKeys}), heading icon and body. */
record HelpSection(String key, Supplier<ItemStack> icon, Body body) {
    /** Adds the section's widgets from {@code y} down; returns the y below them. */
    @FunctionalInterface
    interface Body {
        int build(Host host, HelpContext ctx, int x, int y, int w);
    }
}
