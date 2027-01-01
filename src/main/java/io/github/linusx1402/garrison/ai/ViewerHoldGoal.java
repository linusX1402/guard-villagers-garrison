package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.command.Authority;
import io.github.linusx1402.garrison.command.GuardAccess;
import io.github.linusx1402.garrison.menu.GuardMenu;
import java.util.EnumSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.goal.Goal;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Keeps a guard in place while someone who may use its screen has it open, so it does not walk out of reach in the
 * middle of a gear swap or while a new name is typed. Priority 1 (see {@link DutyEvents#onJoin}): above duty, repair and
 * drift, below nothing that matters because it only runs while the guard has no target and is not eating or drawing.
 *
 * <p>Nothing is stored and nothing is released: the goal reads the open {@link GuardMenu}s, so a closed screen, a
 * disconnect or a dead viewer ends it by itself. A read-only viewer (no orders, no gear access) never holds a guard,
 * so a stranger cannot freeze one.
 */
final class ViewerHoldGoal extends Goal {
    private final Guard guard;

    ViewerHoldGoal(Guard guard) {
        this.guard = guard;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        return guard.getTarget() == null && !guard.isUsingItem() && !RetreatState.isRetreating(guard) && heldByViewer(guard);
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void start() {
        guard.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    /** Someone who may use this guard's screen has it open. A retreating guard runs anyway; {@link RetreatGoal} holds it once it is safe. */
    static boolean heldByViewer(Guard guard) {
        if (!(guard.level() instanceof ServerLevel level) || !guard.isAlive()) return false;
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator() || !player.isAlive()) continue;
            if (!(player.containerMenu instanceof GuardMenu menu) || menu.guard() != guard) continue;
            if (GuardAccess.mayEditGear(player, guard) || Authority.allowed(player, guard) != 0) return true;
        }
        return false;
    }
}
