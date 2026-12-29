package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.Theme;
import io.github.linusx1402.garrison.client.screen.Ui;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpKeys;
import io.github.linusx1402.garrison.client.screen.help.HelpWidgets;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.ModList;

/** Help section "about". */
public final class AboutSection {
    private static final String K = HelpKeys.LANG_PREFIX;

    private AboutSection() {}

    public static int build(Host host, HelpContext c, int x, int y, int w) {
        y = HelpWidgets.lead(host, x, y, w, Component.translatable(K + "about.what"));
        Component version = ModList.get().getModContainerById(GarrisonMod.MOD_ID)
                .map(m -> Component.translatable(K + "about.version", m.getModInfo().getVersion().toString()))
                .orElse(null);
        if (version != null) y = Ui.text(host, x, y, w, version, Theme.MUTED);
        return Ui.text(host, x, y, w, Component.translatable(K + "about.requires"), Theme.MUTED);
    }
}
