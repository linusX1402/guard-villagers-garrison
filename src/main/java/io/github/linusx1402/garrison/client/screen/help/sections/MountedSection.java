package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.Ui;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpKeys;
import net.minecraft.network.chat.Component;

/** Help section "mounted". */
public final class MountedSection {
    private static final String K = HelpKeys.LANG_PREFIX;

    private MountedSection() {}

    public static int build(Host host, HelpContext c, int x, int y, int w) {
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.from", c.recruitMountedSurcharge()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.horses", c.mountSearchRadius()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.scroll", c.scrollOrderRange()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.command"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.remount", c.remountRadius(), c.remountSeconds()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.duties", c.detourFactor(), c.detourSlack()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.vanilla"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.follow",
                c.mountedFollowStart(), c.mountedFollowStop(), c.mountedCatchUp(), c.mountedTeleport()));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.lunge"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.camels"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.pair"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.pair.orders"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.pair.succession"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.player"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.donkeys"));
        y = Ui.text(host, x, y, w, Component.translatable(K + "mounted.stable", c.stableWeight()));
        return Ui.text(host, x, y, w, Component.translatable(K + "mounted.desert"));
    }
}
