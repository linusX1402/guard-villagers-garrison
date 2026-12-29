package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpKeys;
import io.github.linusx1402.garrison.client.screen.help.HelpWidgets;
import io.github.linusx1402.garrison.network.NetLimits;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Help section "trust". */
public final class TrustSection {
    private static final String K = HelpKeys.LANG_PREFIX;

    private TrustSection() {}

    private static Component t(String key, Object... args) {
        return Component.translatable(K + key, args);
    }

    public static int build(Host host, HelpContext c, int x, int y, int w) {
        y = HelpWidgets.lead(host, x, y, w, t("trust.what"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.PLAYER_HEAD), t("trust.limit.label"), t("trust.limit", NetLimits.TRUSTED_PLAYERS));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.WRITABLE_BOOK), t("trust.manage.label"), t("trust.manage"));
        y = HelpWidgets.iconRow(host, x, y, w, new ItemStack(Items.BARRIER), t("trust.remove.label"), t("trust.remove"));
        return HelpWidgets.inset(host, x, y, w, t("good"), List.of(t("trust.dismiss"), t("trust.all"), t("trust.settlement")));
    }
}
