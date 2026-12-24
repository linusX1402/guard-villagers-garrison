package io.github.linusx1402.garrison.client.orders;

import io.github.linusx1402.garrison.model.AreaEntry;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.PatrolRoute;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.network.GuardFocus;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * What the guard mode draws: the selected guard's home with its roam circle and a line to the guard, always; the post,
 * route or areas a click would use, only while they are aimed at.
 */
final class GuardPreview {
    static final GuardPreview INSTANCE = new GuardPreview();

    private static final String LANG = "message.guardvillagersgarrison.orders.guard.";
    /** The line to the guard is drawn while it is this close to the player. */
    private static final double LINE_RANGE = 64;
    private static final double LABEL_Y = 3.2;

    private record HomeKey(BlockPos pos, int radius, boolean dim) {}

    /** The circle can be large, so the scene is kept until the home changes. */
    private @Nullable HomeKey homeKey;
    private Scene home = new Scene();

    private GuardPreview() {}

    void add(List<Scene> scenes, List<OrdersRenderer.Label> labels, float partial, Vec3 player) {
        GuardPick guards = OrdersClient.INSTANCE.guards;
        GuardFocus guard = guards.focus();
        if (guard == null) return;
        home(scenes, labels, guard, partial, player);
        GuardPick.Aim aim = guards.aim(partial);
        if (aim != null) place(scenes, aim, player);
    }

    private void home(List<Scene> scenes, List<OrdersRenderer.Label> labels, GuardFocus guard, float partial, Vec3 player) {
        Minecraft mc = Minecraft.getInstance();
        GlobalPos at = guard.assignment().home().orElse(null);
        if (at == null || !at.dimension().equals(mc.level.dimension())) return;
        BlockPos pos = at.pos();
        // A guard that holds its spot does not roam.
        int radius = guard.role() == GuardRole.STAY ? 0 : guard.homeRadius();
        if (Math.hypot(pos.getX() - player.x, pos.getZ() - player.z) > PreviewBuilder.DRAW_DISTANCE + radius) return;
        boolean spare = GuardClicks.homeIsSpare(guard.role());
        HomeKey key = new HomeKey(pos, radius, spare);
        if (!key.equals(homeKey)) {
            home = new Scene();
            PreviewBuilder.home(home, pos, radius, spare);
            homeKey = key;
        }
        scenes.add(home);
        Entity live = guard.loaded() ? mc.level.getEntity(guard.entityId()) : null;
        if (live != null && live.distanceToSqr(player) <= LINE_RANGE * LINE_RANGE) {
            Vec3 to = live.getPosition(partial);
            Scene line = new Scene();
            line.line(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, to.x, to.y + live.getBbHeight() / 2, to.z,
                    spare ? PreviewBuilder.dim(PreviewBuilder.BLUE, PreviewBuilder.SPARE) : PreviewBuilder.BLUE);
            scenes.add(line);
        }
        String text = guard.role() == GuardRole.STAY ? "label_stay" : spare ? "label_home_spare" : "label_home";
        labels.add(new OrdersRenderer.Label(pos.getX() + 0.5, pos.getY() + LABEL_Y, pos.getZ() + 0.5, Component.translatable(LANG + text, GuardPick.name(guard))));
    }

    /** White for a place that takes the guard, red for one that refuses it. */
    private static void place(List<Scene> scenes, GuardPick.Aim aim, Vec3 player) {
        if (aim.kind() == GuardClicks.Kind.MOVE_HOME) {
            boolean bad = aim.refusal() != null;
            Scene s = new Scene();
            PreviewBuilder.point(s, aim.homeSpot(), bad ? PreviewBuilder.RED : PreviewBuilder.BLUE, bad ? PreviewBuilder.RED_FILL : PreviewBuilder.BLUE_FILL);
            scenes.add(s);
            return;
        }
        boolean good = aim.kind().assigns();
        if (!good && aim.kind() != GuardClicks.Kind.POST_TAKEN && aim.kind() != GuardClicks.Kind.ROUTE_SHORT && aim.kind() != GuardClicks.Kind.DENIED) return;
        int line = good ? PreviewBuilder.HIGHLIGHT : PreviewBuilder.RED;
        int fill = good ? PreviewBuilder.HIGHLIGHT_FILL : PreviewBuilder.RED_FILL;
        Territory territory = aim.held().active();
        Scene s = new Scene();
        switch (aim.target().place()) {
            case POST -> territory.posts().stream().filter(p -> p.id().equals(aim.target().id())).findFirst()
                    .ifPresent(p -> PreviewBuilder.post(s, p.pos(), line, fill));
            case ROUTE -> {
                for (PatrolRoute route : territory.routes()) {
                    if (route.id().equals(aim.target().id())) PreviewBuilder.route(s, route, line, fill, player.x, player.y, player.z);
                }
            }
            case AREA -> {
                // A guard guards all areas of the territory, so all of them light up.
                if (good) scenes.add(PreviewScenes.INSTANCE.hoverScene(territory.areas().stream().map(AreaEntry::area).toList(), StandableCache.INSTANCE.generation()));
            }
            case NONE -> {}
        }
        if (!s.isEmpty()) scenes.add(s);
    }
}
