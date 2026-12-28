package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.help.HelpKeys;
import io.github.linusx1402.garrison.client.screen.help.HelpRecipes;
import io.github.linusx1402.garrison.client.screen.widget.RecipeGrid;
import net.minecraft.network.chat.Component;

/** Small helpers shared by the section classes. */
final class SectionParts {
    private SectionParts() {}

    /** The help text with this key (below {@link HelpKeys#LANG_PREFIX}) and format arguments. */
    static Component t(String key, Object... args) {
        return Component.translatable(HelpKeys.LANG_PREFIX + key, args);
    }

    /** Adds a crafting recipe grid; returns the y below it. */
    static int recipe(Host host, int x, int y, int w, HelpRecipes.Def def) {
        host.add(new RecipeGrid(host.font(), x, y, w, def));
        return y + RecipeGrid.heightFor(host.font(), w, def) + 4;
    }
}
