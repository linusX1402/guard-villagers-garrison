package io.github.linusx1402.garrison.ai;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.pathfinder.PathfindingContext;

/** Read access to the protected state of a node evaluator; implemented on NodeEvaluator by a mixin. */
public interface NodeEvaluatorAccess {
    Mob guardvillagersgarrison$mob();

    PathfindingContext guardvillagersgarrison$context();

    int guardvillagersgarrison$height();

    int guardvillagersgarrison$width();
}
