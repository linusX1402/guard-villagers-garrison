package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.client.screen.help.HelpBook;
import io.github.linusx1402.garrison.client.screen.help.HelpContext;
import io.github.linusx1402.garrison.client.screen.help.HelpKeys;
import io.github.linusx1402.garrison.client.screen.help.HelpState;
import net.minecraft.network.chat.Component;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/**
 * The guide on its own screen: the shared {@link HelpBook} under a title bar. The back arrow (and Escape) return to
 * {@code parent}; with no parent they close the screen. Scrolls like every {@link GarrisonScreen}.
 */
public final class HelpScreen extends GarrisonScreen {
    private final @Nullable Screen parent;
    private final HelpContext context;
    private final HelpState state = new HelpState();

    public HelpScreen(@Nullable Screen parent, HelpContext context) {
        this(parent, context, null);
    }

    /** Opens with the section {@code openSection} (a {@link HelpKeys} key) unfolded; null leaves all folded. */
    public HelpScreen(@Nullable Screen parent, HelpContext context, @Nullable String openSection) {
        super(Component.translatable("screen.guardvillagersgarrison.board.menu.help"), 340, 360);
        this.parent = parent;
        this.context = context;
        if (openSection != null) state.open(openSection);
    }

    public HelpScreen(@Nullable Screen parent) {
        this(parent, HelpContext.EMPTY);
    }

    @Override
    protected int buildHeader() {
        return py + Theme.BELOW_TITLE;
    }

    @Override
    protected void buildContent() {
        HelpBook.build(this, state, context, cx, contentTop, cw);
    }

    @Override
    protected boolean hasBack() {
        return parent != null;
    }

    @Override
    protected void onBack() {
        onClose();
    }

    /** Back to the screen that opened the help, or close. */
    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    protected boolean isGone() {
        return minecraft.level == null || minecraft.player == null;
    }
}
