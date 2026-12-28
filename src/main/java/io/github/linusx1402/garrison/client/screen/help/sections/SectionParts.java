package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.help.HelpRecipes;
import io.github.linusx1402.garrison.client.screen.widget.RecipeGrid;

/** Small helpers shared by the section classes. */
final class SectionParts {
    private SectionParts() {}

    /** Adds a crafting recipe grid; returns the y below it. */
    static int recipe(Host host, int x, int y, int w, HelpRecipes.Def def) {
        host.add(new RecipeGrid(host.font(), x, y, w, def));
        return y + RecipeGrid.heightFor(host.font(), w, def) + 4;
    }
}
