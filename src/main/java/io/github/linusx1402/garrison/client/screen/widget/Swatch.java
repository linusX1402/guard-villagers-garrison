package io.github.linusx1402.garrison.client.screen.widget;

import io.github.linusx1402.garrison.client.screen.TerritoryColours;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

/** An 8x8 coloured shape with a dark outline: square (rectangle area), circle (circle area) or flag (post). Not interactive. */
public class Swatch extends AbstractWidget {
    public static final int SIZE = 8;

    public enum Shape {
        SQUARE(
                "########",
                "########",
                "########",
                "########",
                "########",
                "########",
                "########",
                "########"),
        CIRCLE(
                "..####..",
                ".######.",
                "########",
                "########",
                "########",
                "########",
                ".######.",
                "..####.."),
        ROUTE(
                "...##...",
                "..####..",
                ".######.",
                "########",
                "########",
                ".######.",
                "..####..",
                "...##..."),
        FLAG(
                ".######.",
                ".######.",
                ".######.",
                ".######.",
                ".#......",
                ".#......",
                ".#......",
                ".#......");

        private final String[] mask;

        Shape(String... mask) {
            this.mask = mask;
        }

        boolean on(int col, int row) {
            return col >= 0 && row >= 0 && col < SIZE && row < SIZE && mask[row].charAt(col) == '#';
        }
    }

    private final Shape shape;
    private final int colour;

    public Swatch(Shape shape, int x, int y, int colour, Component description) {
        super(x, y, SIZE, SIZE, description);
        this.shape = shape;
        this.colour = colour;
        this.active = false;
    }

    /** Draws the shape with its top-left corner at (x, y). Outline pixels are the ones that touch the outside. */
    public static void draw(GuiGraphicsExtractor graphics, Shape shape, int x, int y, int colour) {
        for (int row = 0; row < SIZE; row++) {
            for (int col = 0; col < SIZE; col++) {
                if (!shape.on(col, row)) continue;
                boolean edge = !shape.on(col - 1, row) || !shape.on(col + 1, row) || !shape.on(col, row - 1) || !shape.on(col, row + 1);
                graphics.fill(x + col, y + row, x + col + 1, y + row + 1, edge ? TerritoryColours.OUTLINE : colour);
            }
        }
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
        draw(graphics, shape, getX(), getY(), colour);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        defaultButtonNarrationText(output);
    }
}
