package io.github.linusx1402.garrison.client.orders;

import io.github.linusx1402.garrison.model.Limits;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/** A small prompt for the name of a post or route: one text box, Done (Enter) and Cancel (Esc). Does not pause the game. */
final class NameScreen extends Screen {
    private static final int W = 180;
    private static final int H = 74;

    private final String initial;
    private final Consumer<String> onDone;
    private EditBox box;

    NameScreen(Component title, String initial, Consumer<String> onDone) {
        super(title);
        this.initial = initial;
        this.onDone = onDone;
    }

    @Override
    protected void init() {
        int x = (width - W) / 2;
        int y = (height - H) / 2;
        box = new EditBox(font, x + 8, y + 22, W - 16, 20, title);
        box.setMaxLength(Limits.NAME_LENGTH);
        box.setValue(initial);
        box.setHighlightPos(0); // the whole text selected: typing replaces the default
        addRenderableWidget(box);
        setInitialFocus(box);
        int half = (W - 16 - 4) / 2;
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> done()).bounds(x + 8, y + 48, half, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose()).bounds(x + 8 + half + 4, y + 48, half, 20).build());
    }

    private void done() {
        String value = box.getValue().trim();
        onClose();
        onDone.accept(value);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (event.isConfirmation()) {
            done();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        // No dimming: the world stays visible behind the prompt.
        int x = (width - W) / 2;
        int y = (height - H) / 2;
        graphics.fill(x - 2, y - 2, x + W + 2, y + H + 2, 0xE0101010);
        graphics.outline(x - 2, y - 2, W + 4, H + 4, 0xFFC8B070);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        graphics.centeredText(font, title, width / 2, (height - H) / 2 + 8, 0xFFFFFFFF);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
