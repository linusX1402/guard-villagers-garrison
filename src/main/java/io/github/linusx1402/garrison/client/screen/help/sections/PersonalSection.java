package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.PersonalClient;
import io.github.linusx1402.garrison.client.screen.Ui;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpKeys;
import net.minecraft.network.chat.Component;

/** Help section "personal". */
public final class PersonalSection {
    private static final String K = HelpKeys.LANG_PREFIX;

    private PersonalSection() {}

    public static int build(Host host, HelpContext c, int x, int y, int w) {
        y = Ui.text(host, x, y, w, Component.translatable(K + "personal.screen", PersonalClient.OPEN_KEY.getTranslatedKeyMessage(), c.personalGuardCap()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "personal.rows"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "personal.orders"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "personal.recall"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "personal.camp", c.campMaxRadius(), c.campMaxPosts()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "personal.camp_draw"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "personal.camp_guards"));
        return Ui.text(host, x, y, w, Component.translatable(K + "personal.camp_route"));
    }
}
