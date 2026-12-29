package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.GarrisonMod;
import net.minecraft.client.gui.components.WidgetSprites;
import net.minecraft.resources.Identifier;

/**
 * The one place that names GUI sprites, ink colours and frame metrics. Sprites live in the GUI atlas under
 * {@code textures/gui/sprites/}; their {@code .mcmeta} files decide how they scale.
 */
public final class Theme {
    private Theme() {}

    public static Identifier sprite(String path) {
        return Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, path);
    }

    // Frame
    /** Empty pixels between the bottom of a button and the text or widget that follows it. */
    public static final int GAP_AFTER_BUTTON = 4;

    public static final Identifier PANEL = sprite("frame/panel");
    public static final Identifier INSET = sprite("frame/inset");
    public static final Identifier TITLE_BAR = sprite("frame/title_bar");
    public static final Identifier BANNER = sprite("frame/banner");

    // Buttons and cards
    public static final WidgetSprites BUTTON = pair("widget/button", "widget/button_disabled", "widget/button_highlighted");
    public static final WidgetSprites BUTTON_GREEN = pair("widget/button_green", "widget/button_disabled", "widget/button_green_highlighted");
    public static final WidgetSprites BUTTON_RED = pair("widget/button_red", "widget/button_disabled", "widget/button_red_highlighted");
    public static final WidgetSprites BUTTON_GREY = pair("widget/button_grey", "widget/button_disabled", "widget/button_grey_highlighted");
    public static final WidgetSprites CARD = pair("widget/card", "widget/card", "widget/card_highlighted");

    // Icon buttons
    public static final WidgetSprites CLOSE = icon("widget/close");
    public static final WidgetSprites BACK = icon("widget/back");
    public static final WidgetSprites SCROLL_UP = icon("widget/scroll_up");
    public static final WidgetSprites SCROLL_DOWN = icon("widget/scroll_down");
    public static final WidgetSprites TRASH = icon("widget/trash");

    // Bars and marks
    public static final Identifier BAR_BACKGROUND = sprite("bar/background");
    public static final Identifier BAR_FILL = sprite("bar/fill");
    public static final Identifier CHECK = sprite("icon/check");
    public static final Identifier EMPTY = sprite("icon/empty");
    public static final Identifier LOCK = sprite("icon/lock");

    // Map markers (used from M4)
    public static final Identifier MAP_POST = sprite("map/post");
    public static final Identifier MAP_PATROL = sprite("map/patrol");
    public static final Identifier MAP_CENTRE = sprite("map/centre");

    // Ink (text on parchment is drawn without shadow)
    public static final int TEXT = 0xFF3B2A1A;
    public static final int MUTED = 0xFF6B5B45;
    /** Guide headings: a deep amber-brown that stands out from body ink. */
    public static final int HEADING = 0xFF8A4B14;
    public static final int TITLE = 0xFFF2E6C8;
    public static final int POSITIVE = 0xFF2E7D32;
    public static final int NEGATIVE = 0xFFB5413A;
    /** Warnings such as a stuck guard: amber ink, darker than the selection gold so it reads on parchment. */
    public static final int WARNING = 0xFFB0620A;
    /** A shape beyond the settlement's reach: a bright amber frame on the map (and its legend sample) that stands out from the territory colours. */
    public static final int BEYOND_REACH = 0xFFFF9A1F;
    /** Outline of the selected row. */
    public static final int SELECTED = 0xFFD9A441;
    /** Claimed land on the maps, the same gold as the border at the orders scroll: line, fill, and the ring of outskirts. */
    public static final int LAND_LINE = 0xFFF2C94C;
    public static final int LAND_FILL = 0x50F2C94C;
    public static final int LAND_PADDING = 0x80C9A23C;
    /** Chunks marked to be claimed and to be released. */
    public static final int LAND_CLAIM = 0xFF3FA34D;
    public static final int LAND_RELEASE = 0xFFD0473A;
    /** Dim of the world behind the panel. */
    public static final int DIM = 0x90000000;

    // Frame metrics
    public static final int PANEL_BORDER = 6;
    public static final int TITLE_BAR_H = 18;
    /** The title bar sits inside the panel border. */
    public static final int TITLE_BAR_Y = 5;
    public static final int BANNER_W = 18;
    public static final int BANNER_H = 30;
    public static final int BANNER_X = 8;
    /** The banner hangs this far above the panel's top edge. */
    public static final int BANNER_Y = -3;
    /** First y (relative to the panel top) below the title bar and the banner tail where content may start. */
    public static final int BELOW_TITLE = 31;
    public static final int CLOSE_SIZE = 12;

    private static WidgetSprites pair(String enabled, String disabled, String highlighted) {
        return new WidgetSprites(sprite(enabled), sprite(disabled), sprite(highlighted));
    }

    /** Icon buttons have a normal and a {@code _highlighted} sprite; inactive ones draw the normal one dimmed. */
    private static WidgetSprites icon(String path) {
        return new WidgetSprites(sprite(path), sprite(path), sprite(path + "_highlighted"));
    }
}
