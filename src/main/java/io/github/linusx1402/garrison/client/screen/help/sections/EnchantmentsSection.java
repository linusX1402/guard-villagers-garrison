package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.Ui;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpKeys;
import net.minecraft.network.chat.Component;

/** Help section "enchantments". */
public final class EnchantmentsSection {
    private static final String K = HelpKeys.LANG_PREFIX;

    private EnchantmentsSection() {}

    public static int build(Host host, HelpContext c, int x, int y, int w) {
        y = Ui.text(host, x, y, w, Component.translatable(K + "ench.intro"));
        for (String key : HelpKeys.ENCHANTMENT_ENTRIES) {
            y = Ui.text(host, x, y, w, Component.translatable(K + "ench." + key));
        }
        return y;
    }
}
