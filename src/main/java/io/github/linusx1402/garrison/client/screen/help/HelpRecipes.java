package io.github.linusx1402.garrison.client.screen.help;

import java.util.List;

/**
 * The mod's two crafting recipes, written out for the help pages. The client doesn't reliably get full recipes (they are
 * server data), so the help draws these. They hold plain ids, not item stacks, so they load without Minecraft's bootstrap;
 * a unit test compares them with the recipe JSON files.
 */
public final class HelpRecipes {
    private HelpRecipes() {}

    /**
     * One recipe. {@code cells} is row by row, {@code width * height} entries: an item id, a tag as {@code #id}, or "" for an
     * empty slot. A shapeless recipe is laid out left to right, top to bottom, three to a row, padded with empty slots to full rows; {@link #ingredients()} lists only the items.
     */
    public record Def(String id, boolean shapeless, int width, int height, List<String> cells, String result, int count) {
        public Def {
            cells = List.copyOf(cells);
            if (cells.size() != width * height) throw new IllegalArgumentException("cells do not fill " + width + "x" + height);
        }

        public static Def shaped(String id, int width, int height, List<String> cells, String result, int count) {
            return new Def(id, false, width, height, cells, result, count);
        }

        public static Def shapeless(String id, List<String> ingredients, String result, int count) {
            int height = (ingredients.size() + 2) / 3;
            List<String> cells = new java.util.ArrayList<>(ingredients);
            while (cells.size() < 3 * height) cells.add("");
            return new Def(id, true, 3, height, cells, result, count);
        }

        public List<String> ingredients() {
            return cells.stream().filter(c -> !c.isEmpty()).toList();
        }

        public boolean tag(int index) {
            return cells.get(index).startsWith("#");
        }
    }

    /** The desk: writable book, red carpet and book over bookshelf, crafting table, bookshelf over a row of planks. */
    public static final Def BOARD = Def.shaped("guardvillagersgarrison:garrison_board", 3, 3, List.of(
            "minecraft:writable_book", "minecraft:red_carpet", "minecraft:book",
            "minecraft:bookshelf", "minecraft:crafting_table", "minecraft:bookshelf",
            "#minecraft:planks", "#minecraft:planks", "#minecraft:planks"),
            "guardvillagersgarrison:garrison_board", 1);

    public static final Def ORDERS_SCROLL = Def.shapeless("guardvillagersgarrison:orders_scroll",
            List.of("minecraft:paper", "minecraft:paper", "minecraft:string", "minecraft:ink_sac"),
            "guardvillagersgarrison:orders_scroll", 1);

    public static final List<Def> ALL = List.of(BOARD, ORDERS_SCROLL);
}
