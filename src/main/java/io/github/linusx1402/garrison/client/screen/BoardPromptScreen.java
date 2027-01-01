package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.block.GarrisonBoardBlock;
import io.github.linusx1402.garrison.network.BoardPromptAnswerPayload;
import io.github.linusx1402.garrison.network.BoardPromptPayload;
import io.github.linusx1402.garrison.network.NetLimits;
import io.github.linusx1402.garrison.client.screen.widget.FocusEditBox;
import io.github.linusx1402.garrison.client.screen.widget.SpriteButton;
import io.github.linusx1402.garrison.model.Limits;
import io.github.linusx1402.garrison.rules.FoundState;
import io.github.linusx1402.garrison.settlement.SettlementNames;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/**
 * The question a board asks when it is not bound yet: in the padding of a settlement only joining it is offered, on free land a name to found a new settlement.

 * Closing it (Escape, walking away, breaking the board) sends nothing, so
 * nothing is founded and the next use asks again. The server answers by opening the board.
 */
public final class BoardPromptScreen extends GarrisonScreen {
    private static final String K = "screen.guardvillagersgarrison.board.prompt.";
    private final BoardPromptPayload prompt;
    /** What the player typed; kept across a rebuild of the screen. */
    private String typed = "";

    BoardPromptScreen(BoardPromptPayload prompt) {
        super(Component.translatable("screen.guardvillagersgarrison.board.title"), 300, 220);
        this.prompt = prompt;
    }

    public net.minecraft.core.BlockPos boardPos() {
        return prompt.board();
    }

    @Override
    protected int buildHeader() {
        return py + Theme.BELOW_TITLE;
    }

    @Override
    protected void buildContent() {
        int x = cx;
        int w = cw;
        int y = contentTop;
        if (prompt.candidate().isPresent()) {
            // Just outside a settlement: only joining is possible, the server refuses founding here.
            Component name = Component.literal(prompt.candidateName()).withStyle(ChatFormatting.BOLD);
            y = Ui.text(this, x, y, w, Component.translatable(K + "padding", name));
            y += 4;
            y = Ui.buttons(this, x, y, w, List.of(new Ui.Btn(Component.translatable(K + "join", prompt.candidateName()),
                    b -> send(new BoardPromptAnswerPayload(prompt.board(), prompt.candidate(), true, "")))));
            y = Ui.text(this, x, y, w, Component.translatable(K + "join_desc", prompt.candidateName()), Theme.MUTED);
            y += 4;
            Ui.text(this, x, y, w, Component.translatable(K + "later_join"), Theme.MUTED);
            return;
        }
        y = Ui.text(this, x, y, w, Component.translatable(K + "intro"));
        y += 4;
        Component randomLabel = Component.translatable(K + "random");
        int randomW = Ui.widthFor(font(), randomLabel);
        FocusEditBox field = new FocusEditBox(font(), x, y, w - randomW - 3, Ui.BUTTON_H, Component.translatable(K + "name"));
        field.setMaxLength(Limits.NAME_LENGTH);
        field.setHint(Component.translatable(K + "name"));
        field.setValue(typed);
        field.setResponder(v -> typed = v);
        add(field);
        add(new SpriteButton(font(), x + w - randomW, y, randomW, Ui.BUTTON_H, randomLabel,
                b -> field.setValue(SettlementNames.generate(UUID.randomUUID(), 0))));
        y += Ui.ROW_PITCH + 2;
        boolean may = prompt.found() == FoundState.OK;
        Component whyNot = switch (prompt.found()) {
            case OK -> null;
            case NO_RANK -> Component.translatable(K + "no_rank");
            case LIMIT -> Component.translatable(K + "limit", prompt.limit());
        };
        y = Ui.buttons(this, x, y, w, List.of(new Ui.Btn(Component.translatable(K + "found"), may, whyNot,
                b -> send(new BoardPromptAnswerPayload(prompt.board(), prompt.candidate(), false, Limits.clampName(typed))))));
        y = Ui.text(this, x, y, w, whyNot != null ? whyNot : Component.translatable(K + "found_desc"), whyNot != null ? Theme.WARNING : Theme.MUTED);
        y += 4;
        Ui.text(this, x, y, w, Component.translatable(K + "later"), Theme.MUTED);
    }

    @Override
    protected boolean isGone() {
        var mc = minecraft;
        if (mc.level == null || mc.player == null) return true;
        if (!(mc.level.getBlockState(prompt.board()).getBlock() instanceof GarrisonBoardBlock)) return true;
        return mc.player.distanceToSqr(Vec3.atCenterOf(prompt.board())) > NetLimits.BOARD_REACH * NetLimits.BOARD_REACH;
    }
}
