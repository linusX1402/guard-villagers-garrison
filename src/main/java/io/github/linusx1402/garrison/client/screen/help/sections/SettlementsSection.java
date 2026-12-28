package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.Ui;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpKeys;
import io.github.linusx1402.garrison.client.screen.help.HelpRecipes;
import net.minecraft.network.chat.Component;

/** Help section "settlements". */
public final class SettlementsSection {
    private static final String K = HelpKeys.LANG_PREFIX;

    private SettlementsSection() {}

    public static int build(Host host, HelpContext c, int x, int y, int w) {
        y = Ui.text(host, x, y, w, Component.translatable(K + "settlements.craft"));
        y = SectionParts.recipe(host, x, y, w, HelpRecipes.BOARD);
        y = Ui.text(host, x, y, w, Component.translatable(K + "settlements.names"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "settlements.rename"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "settlements.reach", c.villageReach(), c.boardReach()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "settlements.place", c.promptNear(), c.promptFar()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "settlements.break", c.promptNear()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "settlements.dissolve"));
        return Ui.text(host, x, y, w, Component.translatable(K + (c.autoDetectVillages() ? "settlements.detect_on" : "settlements.detect_off")));
    }
}
