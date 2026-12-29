package io.github.linusx1402.garrison.client.screen.help.sections;

import io.github.linusx1402.garrison.client.screen.Host;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpEnchantCard;
import io.github.linusx1402.garrison.client.screen.help.HelpEnchantValues;
import io.github.linusx1402.garrison.client.screen.help.HelpKeys;
import io.github.linusx1402.garrison.client.screen.help.HelpWidgets;
import java.util.List;
import java.util.Map;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

/** Help section "enchantments": one card per custom enchantment. */
public final class EnchantmentsSection {
    private static final String K = HelpKeys.LANG_PREFIX;

    /** The item type line of each card (lang {@code ench.type.<type>}). */
    private static final Map<String, String> TYPES = Map.of(
            "brace", "spear", "impaling_charge", "spear",
            "forceful", "crossbow", "heavy_draw", "crossbow", "armour_piercing", "crossbow",
            "concussive_guard", "shield",
            "galloping", "horse", "leaping", "horse", "fording", "horse", "war_barding", "horse");

    private EnchantmentsSection() {}

    public static int build(Host host, HelpContext c, int x, int y, int w) {
        y = HelpWidgets.lead(host, x, y, w, Component.translatable(K + "ench.intro", HelpKeys.ENCHANTMENT_ENTRIES.size()));
        for (String key : HelpKeys.ENCHANTMENT_ENTRIES) {
            Object[] args = HelpEnchantValues.args(key);
            String base = K + "ench." + key;
            y = HelpEnchantCard.add(host, x, y, w,
                    Component.translatable("enchantment.guardvillagersgarrison." + key),
                    Component.translatable(K + "ench.type." + TYPES.get(key)),
                    Component.translatable(base),
                    Component.translatable(base + ".values", args),
                    Language.getInstance().has(base + ".tip") ? List.of(Component.translatable(base + ".tip", args)) : List.of());
        }
        return y;
    }
}
