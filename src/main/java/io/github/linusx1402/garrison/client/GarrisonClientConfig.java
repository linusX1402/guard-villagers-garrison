package io.github.linusx1402.garrison.client;

import io.github.linusx1402.garrison.GarrisonConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Personal display preferences, a NeoForge CLIENT config (one file for all worlds, never synced). Values are read at use
 * time with {@code .get()}. Registered by {@link GarrisonClientMod}; shown in the same config screen as the others.
 */
public final class GarrisonClientConfig {
    /** Config file name; also the key of its page title in the lang file. */
    public static final String FILE = "guardvillagersgarrison-client.toml";

    public static final ModConfigSpec SPEC;

    public static final ModConfigSpec.IntValue HIGHLIGHT_SECONDS;
    public static final ModConfigSpec.BooleanValue FOLLOW_MARKER;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        HIGHLIGHT_SECONDS = b.translation(GarrisonConfig.translationKey("highlightSeconds", null))
                .comment("How many seconds a guard stays outlined after you pick it from a list or screen.")
                .defineInRange("highlightSeconds", 10, 1, 60);
        FOLLOW_MARKER = b.translation(GarrisonConfig.translationKey("followMarker", null))
                .comment("Show a small icon above the head of guards that follow you.")
                .define("followMarker", true);
        SPEC = b.build();
    }

    private GarrisonClientConfig() {}
}
