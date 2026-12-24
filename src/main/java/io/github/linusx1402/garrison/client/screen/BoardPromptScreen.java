package io.github.linusx1402.garrison.client.screen;

import io.github.linusx1402.garrison.block.GarrisonBoardBlock;
import io.github.linusx1402.garrison.network.BoardPromptAnswerPayload;
import io.github.linusx1402.garrison.network.BoardPromptPayload;
import io.github.linusx1402.garrison.network.NetLimits;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/**
 * The question a board asks when it stands outside every settlement but near one (spec Phase 2.3): join that
 * settlement, or found a new one here. Closing it (Escape, walking away, breaking the board) sends nothing, so
 * nothing is founded and the next use asks again. The server answers by opening the board.
 */
public final class BoardPromptScreen extends GarrisonScreen {
    private static final String K = "screen.guardvillagersgarrison.board.prompt.";
    private final BoardPromptPayload prompt;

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
        Component name = Component.literal(prompt.candidateName()).withStyle(ChatFormatting.BOLD);
        y = Ui.text(this, x, y, w, Component.translatable(K + "question", name, prompt.distance()));
        y += 4;
        y = Ui.buttons(this, x, y, w, List.of(new Ui.Btn(Component.translatable(K + "join", prompt.candidateName()),
                b -> send(new BoardPromptAnswerPayload(prompt.board(), prompt.candidate(), true)))));
        y = Ui.text(this, x, y, w, Component.translatable(K + "join_desc", prompt.candidateName()), Theme.MUTED);
        y += 4;
        y = Ui.buttons(this, x, y, w, List.of(new Ui.Btn(Component.translatable(K + "found"),
                b -> send(new BoardPromptAnswerPayload(prompt.board(), prompt.candidate(), false)))));
        y = Ui.text(this, x, y, w, Component.translatable(K + "found_desc"), Theme.MUTED);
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
