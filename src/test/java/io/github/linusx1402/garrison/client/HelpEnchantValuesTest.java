package io.github.linusx1402.garrison.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.github.linusx1402.garrison.client.screen.help.HelpEnchantValues;
import io.github.linusx1402.garrison.client.screen.help.HelpKeys;
import io.github.linusx1402.garrison.enchant.EnchantConfig;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.junit.jupiter.api.Test;

/** The numbers on the enchantment cards: the formatting, the config-fed values, and the lang texts that quote the data files. */
class HelpEnchantValuesTest {
    private static final String LANG = "/assets/guardvillagersgarrison/lang/en_us.json";

    @Test
    void formatting() {
        assertEquals("20% / 40% / 60%", HelpEnchantValues.percentPerLevel(0.2));
        assertEquals("3 / 6 / 9", HelpEnchantValues.amountPerLevel(3.0));
        assertEquals("25% / 40% / 55%", HelpEnchantValues.percentSteps(0.25, 0.15));
        assertEquals("0.4 / 0.7 / 1", HelpEnchantValues.secondsSteps(8, 6));
        assertEquals("0% / 10% / 20%", HelpEnchantValues.levels(0, 0.1, 100, "%"));
    }

    @Test
    void defaultsGiveTheDocumentedValues() {
        assertEquals("3 / 6 / 9", HelpEnchantValues.args("brace")[0]);
        assertEquals("25% / 50% / 75%", HelpEnchantValues.args("impaling_charge")[0]);
        assertEquals("20% / 40% / 60%", HelpEnchantValues.args("forceful")[0]);
        assertEquals("2 / 4 / 6", HelpEnchantValues.args("armour_piercing")[0]);
        Object[] c = HelpEnchantValues.args("concussive_guard");
        assertEquals("25% / 40% / 55%", c[0]);
        assertEquals("0.4 / 0.7 / 1", c[1]);
        assertEquals("2", c[2]);
        assertEquals("1.5", c[3]);
        Object[] w = HelpEnchantValues.args("war_barding");
        assertEquals("20% / 40% / 60%", w[0]);
        assertEquals("0% / 10% / 20%", w[1]);
    }

    @Test
    void argsFollowTheConfigDefaults() {
        // the cards read these exact config values; a changed default changes the card
        assertEquals(HelpEnchantValues.num(EnchantConfig.STUN_IMMUNITY_SECONDS.getDefault()), HelpEnchantValues.args("concussive_guard")[3]);
        assertEquals(HelpEnchantValues.amountPerLevel(EnchantConfig.BRACE_CAP_PER_LEVEL.getDefault()), HelpEnchantValues.args("brace")[0]);
    }

    @Test
    void configFedTextsKeepTheirPlaceholders() throws Exception {
        // Hard-coding "3 / 6 / 9" in a text would still pass the default tests above; the placeholder is what makes the card follow the config.
        try (InputStream in = HelpEnchantValuesTest.class.getResourceAsStream(LANG)) {
            JsonObject lang = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            assertTrue(text(lang, "ench.brace.values").contains("%s"), "brace values");
            assertTrue(text(lang, "ench.impaling_charge.values").contains("%s"), "impaling charge values");
            assertTrue(text(lang, "ench.forceful.values").contains("%s"), "forceful values");
            assertTrue(text(lang, "ench.armour_piercing.values").contains("%s"), "armour piercing values");
            String concussive = text(lang, "ench.concussive_guard.values") + " " + text(lang, "ench.concussive_guard.tip");
            for (String p : new String[] {"%1$s", "%2$s", "%3$s", "%4$s"}) assertTrue(concussive.contains(p), "concussive guard needs " + p);
            String barding = text(lang, "ench.war_barding.values");
            for (String p : new String[] {"%1$s", "%2$s"}) assertTrue(barding.contains(p), "war barding needs " + p);
        }
        assertEquals(1, HelpEnchantValues.args("brace").length);
        assertEquals(4, HelpEnchantValues.args("concussive_guard").length);
        assertEquals(2, HelpEnchantValues.args("war_barding").length);
    }

    @Test
    void textsThatQuoteTheDataFilesMatchThem() throws Exception {
        try (InputStream in = HelpEnchantValuesTest.class.getResourceAsStream(LANG)) {
            JsonObject lang = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            check(lang);
        }
    }

    private static JsonObject data(String name) throws Exception {
        Path root = Paths.get("").toAbsolutePath();
        while (!Files.isDirectory(root.resolve("src/main/resources/data")) && root.getParent() != null) root = root.getParent();
        return JsonParser.parseString(Files.readString(root.resolve("src/main/resources/data/guardvillagersgarrison/enchantment/" + name + ".json"))).getAsJsonObject();
    }

    private static String text(JsonObject lang, String key) {
        return lang.get(HelpKeys.LANG_PREFIX + key).getAsString();
    }

    private static JsonObject attr(String name) throws Exception {
        return data(name).getAsJsonObject("effects").getAsJsonArray("minecraft:attributes").get(0).getAsJsonObject().getAsJsonObject("amount");
    }

    private static void check(JsonObject lang) throws Exception {
        for (String key : HelpKeys.ENCHANTMENT_ENTRIES) {
            assertEquals(3, data(key).get("max_level").getAsInt(), key + ": the intro says level III");
        }
        for (String key : new String[] {"galloping", "leaping", "fording"}) {
            JsonObject a = attr(key);
            double base = a.get("base").getAsDouble();
            double step = a.get("per_level_above_first").getAsDouble();
            assertEquals(base, step, key + ": levels grow evenly");
            String expected = "+" + HelpEnchantValues.levels(base, step, 100, "%").replace(" / ", " / +");
            assertTrue(text(lang, "ench." + key + ".values").contains(expected), key + " values text must contain " + expected);
        }
        JsonObject hd = data("heavy_draw").getAsJsonObject("effects");
        JsonObject factor = hd.getAsJsonArray("minecraft:damage").get(0).getAsJsonObject().getAsJsonObject("effect").getAsJsonObject("factor");
        double fb = factor.get("base").getAsDouble() - 1;
        double fs = factor.get("per_level_above_first").getAsDouble();
        String damage = "+" + HelpEnchantValues.levels(fb, fs, 100, "%").replace(" / ", " / +");
        String charge = Double.toString(hd.getAsJsonObject("minecraft:crossbow_charge_time").getAsJsonObject("value").get("base").getAsDouble());
        String heavy = text(lang, "ench.heavy_draw.values");
        assertTrue(heavy.contains(damage), "heavy draw damage " + damage + " in " + heavy);
        assertTrue(heavy.contains("+" + charge + " s"), "heavy draw load time +" + charge + " s in " + heavy);
        assertTrue(text(lang, "ench.intro").contains("level III"));
    }
}
