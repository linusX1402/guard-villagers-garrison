package io.github.linusx1402.garrison.gametest;

import com.mojang.serialization.JsonOps;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.DutyState;
import io.github.linusx1402.garrison.ai.DutyZone;
import io.github.linusx1402.garrison.ai.Rosters;
import io.github.linusx1402.garrison.command.CampService;
import io.github.linusx1402.garrison.command.GuardOrders;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Area;
import io.github.linusx1402.garrison.model.Camp;
import io.github.linusx1402.garrison.model.CircleArea;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.Post;
import io.github.linusx1402.garrison.model.RectArea;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.network.ActionResultPayload;
import io.github.linusx1402.garrison.network.CampAction;
import io.github.linusx1402.garrison.network.CampActionPayload;
import io.github.linusx1402.garrison.network.GarrisonNetwork;
import io.github.linusx1402.garrison.network.ServerHandlers;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.settlement.Memberships;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/** Phase 4 (M4-S2): the player's camp, its limits, the camp guard roles and the camp action packet. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class CampGameTests {
    private static final int Z = -164_000;
    private static final String CAMP = "message.guardvillagersgarrison.camp.";
    private static final String TERRITORY = "message.guardvillagersgarrison.territory.";

    private CampGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "camp_setup_and_break", 200, 0, Z, CampGameTests::setupAndBreak);
        M3aArena.register(event, "camp_area_limits", 200, 2_000, Z, CampGameTests::areaLimits);
        M3aArena.register(event, "camp_post_limits", 200, 4_000, Z, CampGameTests::postLimits);
        M3aArena.register(event, "camp_assign_area_and_post", 200, 6_000, Z, CampGameTests::assignAreaAndPost);
        M3aArena.register(event, "camp_guard_walks_to_camp", 1500, 8_000, Z, CampGameTests::guardWalksToCamp);
        M3aArena.register(event, "camp_break_sends_guards_home", 300, 10_000, Z, CampGameTests::breakSendsGuardsHome);
        M3aArena.register(event, "camp_owner_offline_keeps_duty", 300, 12_000, Z, CampGameTests::ownerOfflineKeepsDuty);
        M3aArena.register(event, "camp_other_dimension_holds", 400, 14_000, Z, CampGameTests::otherDimensionHolds);
        M3aArena.register(event, "camp_persists_across_data_reload", 100, 16_000, Z, CampGameTests::persistsAcrossReload);
        M3aArena.register(event, "camp_action_rejects_foreign_and_garbage", 200, 18_000, Z, CampGameTests::rejectsForeignAndGarbage);
        M3aArena.register(event, "camp_route_edit_and_limits", 200, 20_000, Z, CampGameTests::routeEditAndLimits);
        M3aArena.register(event, "camp_route_assign_and_zone", 300, 22_000, Z, CampGameTests::routeAssignAndZone);
        M3aArena.register(event, "camp_route_guard_keeps_role_after_repair", 300, 24_000, Z, CampGameTests::routeGuardKeepsRole);
        M3aArena.register(event, "camp_route_beyond_lowered_radius", 200, 26_000, Z, CampGameTests::routeBeyondLoweredRadius);
        M3aArena.register(event, "camp_names_unique", 200, 28_000, Z, CampGameTests::namesUnique);
    }

    // ---- helpers ------------------------------------------------------------------------------------------------

    /** A mock player standing on the ground at {@code at}; with the rank only when asked (the camp needs none). */
    private static ServerPlayer camper(M3aArena a, BlockPos at, boolean rank) {
        ServerPlayer player = a.player(at, rank);
        player.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        player.setOnGround(true);
        return player;
    }

    private static Camp camp(M3aArena a, ServerPlayer owner) {
        return a.data().camp(owner.getUUID()).orElseThrow(() -> new AssertionError("camp exists"));
    }

    private static void dropCampAfter(M3aArena a, ServerPlayer owner) {
        a.onRelease(() -> a.data().removeCamp(owner.getUUID()));
    }

    private static Guard personal(M3aArena a, BlockPos pos, ServerPlayer owner, boolean noAi) {
        Guard guard = a.guard(pos, GuardDuty.UNASSIGNED.withCommander(Optional.of(owner.getUUID())), noAi);
        Rosters.update(guard);
        return guard;
    }

    private static String key(GuardOrders.Result result) {
        if (result.success()) return "ok";
        return result.refusal().getContents() instanceof TranslatableContents t ? t.getKey() : "?";
    }

    private static void refused(M3aArena a, GuardOrders.Result result, String want, String what) {
        a.check(want.equals(key(result)), what + ": want " + want + ", got " + key(result));
    }

    private static void ok(M3aArena a, GuardOrders.Result result, String what) {
        a.check(result.success(), what + ": refused " + key(result));
    }

    private static int restoreRadius(M3aArena a, int value) {
        int before = GarrisonConfig.CAMP_MAX_RADIUS.get();
        GarrisonConfig.CAMP_MAX_RADIUS.set(value);
        a.onRelease(() -> GarrisonConfig.CAMP_MAX_RADIUS.set(before));
        return before;
    }

    private static CircleArea circle(BlockPos centre, int dx, int dz, int radius) {
        return CircleArea.of(centre.getX() + dx, centre.getZ() + dz, radius, centre.getY() - 2, centre.getY() + 6);
    }

    private static RectArea rect(BlockPos centre, int x1, int z1, int x2, int z2) {
        return RectArea.of(centre.getX() + x1, centre.getY() - 2, centre.getZ() + z1, centre.getX() + x2, centre.getY() + 6, centre.getZ() + z2);
    }

    /** Saves the guard and removes it, as a chunk unload does; {@link #join} puts the saved copy back. */
    private static Guard unload(M3aArena a, Guard old) {
        var access = a.level.registryAccess();
        var out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, access);
        old.saveWithoutId(out);
        old.discard();
        Guard loaded = GuardEntityType.GUARD.get().create(a.level, EntitySpawnReason.LOAD);
        loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, access, out.buildResult()));
        return loaded;
    }

    private static Guard join(M3aArena a, Guard guard) {
        a.level.addFreshEntity(guard);
        a.track(guard);
        return guard;
    }

    private static boolean inArea(Area area, Guard guard) {
        BlockPos p = guard.blockPosition();
        return area.distance(p.getX(), p.getY(), p.getZ()) <= 0 || area.distance(p.getX(), p.getY() - 1, p.getZ()) <= 0;
    }

    // ---- tests ----------------------------------------------------------------------------------------------------

    private static void setupAndBreak(M3aArena a) {
        BlockPos feet = a.ground(2, 2);
        ServerPlayer owner = camper(a, feet, false);
        dropCampAfter(a, owner);
        owner.setOnGround(false);
        refused(a, CampService.setUp(owner), CAMP + "not_on_ground", "in the air");
        a.check(a.data().camp(owner.getUUID()).isEmpty(), "a refusal creates nothing");
        owner.setOnGround(true);
        ok(a, CampService.setUp(owner), "set up without the rank");
        Camp camp = camp(a, owner);
        a.check(camp.centre().equals(GlobalPos.of(a.level.dimension(), owner.blockPosition())), "centre at the feet: " + camp.centre());
        a.check(camp.area() instanceof CircleArea c && c.radius() == Math.min(12, GarrisonConfig.CAMP_MAX_RADIUS.get())
                && c.centerX() == feet.getX() && c.centerZ() == feet.getZ(), "starting circle of radius 12: " + camp.area());
        a.check(camp.posts().isEmpty(), "no posts yet");
        refused(a, CampService.setUp(owner), CAMP + "camp_exists", "second set up");
        a.check(camp(a, owner).equals(camp), "the second set up changed nothing");
        ok(a, CampService.breakCamp(owner), "break");
        a.check(a.data().camp(owner.getUUID()).isEmpty(), "camp deleted");
        refused(a, CampService.breakCamp(owner), CAMP + "no_camp", "break without a camp");
        a.finish();
    }

    private static void areaLimits(M3aArena a) {
        restoreRadius(a, 24);
        BlockPos feet = a.ground(2, 2);
        ServerPlayer owner = camper(a, feet, false);
        dropCampAfter(a, owner);
        ok(a, CampService.setUp(owner), "set up");
        BlockPos c = camp(a, owner).centre().pos();
        Area before = camp(a, owner).area();
        refused(a, CampService.setArea(owner, circle(c, 0, 0, 25)), CAMP + "too_far", "circle of radius 25");
        refused(a, CampService.setArea(owner, circle(c, 10, 0, 15)), CAMP + "too_far", "circle 10 off with radius 15");
        refused(a, CampService.setArea(owner, rect(c, -15, -20, 15, 20)), CAMP + "too_far", "rectangle with a corner at 25");
        a.check(camp(a, owner).area().equals(before), "refusals change nothing");
        ok(a, CampService.setArea(owner, circle(c, 0, 0, 24)), "circle of radius 24");
        a.check(camp(a, owner).area().equals(circle(c, 0, 0, 24)), "redrawing replaces the area");
        ok(a, CampService.setArea(owner, rect(c, -16, -17, 16, 17)), "rectangle with corners at 23.3");
        a.check(camp(a, owner).area() instanceof RectArea, "the single area is now the rectangle");
        refused(a, CampService.setArea(owner, CircleArea.of(c.getX(), c.getZ(), 4, c.getY() - 40, c.getY() + 40)),
                TERRITORY + "shape_size", "taller than the shape height");
        // Lowering the limit keeps the camp; the next edit is checked against the new value.
        GarrisonConfig.CAMP_MAX_RADIUS.set(10);
        a.check(camp(a, owner).area() instanceof RectArea, "a lower limit keeps the camp as it is");
        refused(a, CampService.setArea(owner, circle(c, 0, 0, 11)), CAMP + "too_far", "11 under a limit of 10");
        a.finish();
    }

    private static void postLimits(M3aArena a) {
        restoreRadius(a, 24);
        int posts = GarrisonConfig.CAMP_MAX_POSTS.get();
        GarrisonConfig.CAMP_MAX_POSTS.set(2);
        a.onRelease(() -> GarrisonConfig.CAMP_MAX_POSTS.set(posts));
        ServerPlayer owner = camper(a, a.ground(2, 2), false);
        dropCampAfter(a, owner);
        ok(a, CampService.setUp(owner), "set up");
        BlockPos c = camp(a, owner).centre().pos();
        ok(a, CampService.addPost(owner, a.ground(5, 2), ""), "first post");
        a.check(camp(a, owner).posts().getFirst().name().equals("Camp post 1"), "default name: " + camp(a, owner).posts().getFirst().name());
        refused(a, CampService.addPost(owner, c.offset(25, 0, 0), ""), CAMP + "too_far", "a post 25 blocks away");
        refused(a, CampService.addPost(owner, a.ground(5, 2), "Gate"), CAMP + "duplicate_spot", "same spot twice");
        refused(a, CampService.addPost(owner, a.ground(2, 6), "bad\u00a7name"), TERRITORY + "bad_name", "section sign in the name");
        ok(a, CampService.addPost(owner, a.ground(2, 6), "Gate"), "second post");
        refused(a, CampService.addPost(owner, a.ground(6, 6), ""), CAMP + "limit_posts", "third post");
        a.check(camp(a, owner).posts().size() == 2, "two posts: " + camp(a, owner).posts());
        UUID gate = camp(a, owner).posts().get(1).id();
        ok(a, CampService.removePost(owner, gate), "remove a post");
        refused(a, CampService.removePost(owner, gate), CAMP + "unknown_post", "remove it again");
        a.check(camp(a, owner).posts().size() == 1, "one post left");
        a.finish();
    }

    private static void assignAreaAndPost(M3aArena a) {
        ServerPlayer owner = camper(a, a.ground(2, 2), false);
        dropCampAfter(a, owner);
        Guard guard = personal(a, a.ground(4, 4), owner, true);
        refused(a, CampService.assign(owner, guard, Optional.empty()), CAMP + "no_camp_for_guard", "no camp yet");
        ok(a, CampService.setUp(owner), "set up");
        ok(a, CampService.addPost(owner, a.ground(5, 2), ""), "post");
        Camp camp = camp(a, owner);
        UUID post = camp.posts().getFirst().id();

        guard.setFollowing(true);
        ok(a, CampService.assign(owner, guard, Optional.empty()), "camp area, owner without the rank");
        GuardDuty d = M3aArena.duty(guard);
        a.check(d.role() == GuardRole.CAMP && d.postId().isEmpty() && d.home().equals(Optional.of(camp.centre()))
                && d.territoryId().isEmpty() && d.leader().isEmpty() && !guard.isFollowing(), "CAMP, home at the centre, follow ended: " + d);
        ok(a, CampService.assign(owner, guard, Optional.of(post)), "camp post");
        d = M3aArena.duty(guard);
        a.check(d.role() == GuardRole.CAMP_POST && d.postId().equals(Optional.of(post)), "CAMP_POST on the post: " + d);
        a.check(a.data().rosterEntry(guard.getUUID()).map(e -> e.role() == GuardRole.CAMP_POST).orElse(false), "the roster has the role");
        refused(a, CampService.assign(owner, guard, Optional.of(UUID.randomUUID())), CAMP + "unknown_post", "a post the camp lacks");
        // Removing the post: its guard guards the camp area.
        ok(a, CampService.removePost(owner, post), "remove the post");
        a.check(M3aArena.duty(guard).role() == GuardRole.CAMP && M3aArena.duty(guard).postId().isEmpty(), "back to the area: " + M3aArena.duty(guard));

        // Another player (no trust) may not.
        ServerPlayer stranger = camper(a, a.ground(3, 3), true);
        refused(a, CampService.assign(stranger, guard, Optional.empty()), "message.guardvillagersgarrison.order.denied", "a stranger");

        // A settlement-owned member and a stray are refused.
        Settlement s = a.data().registerSettlement(SettlementKind.BOARD, a.level.dimension(), a.ground(0, 0), 1);
        a.onRelease(() -> a.data().removeSettlement(s.id()));
        Guard member = a.guard(a.ground(6, 4), Memberships.joined(GuardDuty.UNASSIGNED.withCommander(Optional.of(owner.getUUID())),
                s.id(), Rosters.now(a.level.getServer())), true);
        refused(a, CampService.assign(owner, member, Optional.empty()), CAMP + "not_personal", "settlement-owned member");
        Guard stray = a.guard(a.ground(6, 6), GuardDuty.UNASSIGNED, true);
        refused(a, CampService.assign(owner, stray, Optional.empty()), CAMP + "not_personal", "stray");
        a.check(M3aArena.duty(member).role() != GuardRole.CAMP && M3aArena.duty(stray).role() != GuardRole.CAMP, "refusals change nothing");
        a.finish();
    }

    private static void guardWalksToCamp(M3aArena a) {
        ServerPlayer owner = camper(a, a.ground(0, 0), false);
        dropCampAfter(a, owner);
        ok(a, CampService.setUp(owner), "set up");
        BlockPos c = camp(a, owner).centre().pos();
        ok(a, CampService.setArea(owner, circle(c, 0, 0, 3)), "small area");
        Area area = camp(a, owner).area();
        Guard guard = personal(a, a.ground(14, 0), owner, false);
        ok(a, CampService.assign(owner, guard, Optional.empty()), "assign");
        a.check(!inArea(area, guard), "starts outside");
        a.helper.startSequence()
                .thenWaitUntil(() -> a.check(inArea(area, guard), "walks into the camp area, at " + guard.blockPosition()))
                .thenExecuteFor(100, () -> a.check(inArea(area, guard) || area.distance(guard.getBlockX(), guard.getBlockY(), guard.getBlockZ()) <= 1.5,
                        "stays in the camp area"))
                .thenExecute(() -> {
                    a.check(!DutyState.of(guard).isStuck(), "not stuck");
                    a.finish();
                });
    }

    private static void breakSendsGuardsHome(M3aArena a) {
        ServerPlayer owner = camper(a, a.ground(2, 2), false);
        dropCampAfter(a, owner);
        ok(a, CampService.setUp(owner), "set up");
        ok(a, CampService.addPost(owner, a.ground(5, 2), ""), "post");
        Camp camp = camp(a, owner);
        Guard loaded = personal(a, a.ground(4, 4), owner, true);
        Guard later = personal(a, a.ground(3, 5), owner, true);
        ok(a, CampService.assign(owner, loaded, Optional.of(camp.posts().getFirst().id())), "assign post");
        ok(a, CampService.assign(owner, later, Optional.empty()), "assign area");
        Guard saved = unload(a, later);
        ok(a, CampService.breakCamp(owner), "break");
        GuardDuty d = M3aArena.duty(loaded);
        a.check(d.role() == GuardRole.HOME && d.home().equals(Optional.of(camp.centre())) && d.postId().isEmpty(),
                "loaded guard goes home at the old centre: " + d);
        a.check(M3aArena.duty(saved).role() == GuardRole.CAMP, "the unloaded guard still has its saved role");
        join(a, saved);
        a.later(10, () -> {
            GuardDuty r = M3aArena.duty(saved);
            a.check(r.role() == GuardRole.HOME && r.home().equals(Optional.of(camp.centre())), "repaired to HOME at the old centre on load: " + r);
            a.finish();
        });
    }

    /** Names are unique in a camp: posts and the route share one case-insensitive set; renaming to its own name is fine. */
    private static void namesUnique(M3aArena a) {
        restoreRadius(a, 24);
        ServerPlayer owner = camper(a, a.ground(2, 2), false);
        dropCampAfter(a, owner);
        ok(a, CampService.setUp(owner), "set up");
        ok(a, CampService.addPost(owner, a.ground(5, 2), "Gate"), "first post");
        refused(a, CampService.addPost(owner, a.ground(2, 6), " gate "), CAMP + "duplicate_name", "add with a used name, other case");
        a.check(camp(a, owner).posts().size() == 1, "nothing saved by the refusal");
        refused(a, CampService.addPost(owner, a.ground(2, 6), "Camp route 1"), CAMP + "duplicate_name", "add with the route name");
        ok(a, CampService.startRoute(owner, a.ground(3, 3)), "route");
        refused(a, CampService.addPost(owner, a.ground(2, 6), "camp ROUTE 1"), CAMP + "duplicate_name", "add with the route name, once it exists");
        ok(a, CampService.addPost(owner, a.ground(2, 6), "Tower"), "second post");
        UUID gate = camp(a, owner).posts().get(0).id();
        refused(a, CampService.renamePost(owner, gate, "TOWER"), CAMP + "duplicate_name", "rename to a used name");
        ok(a, CampService.renamePost(owner, gate, "Gate"), "rename to its own name");
        ok(a, CampService.renamePost(owner, gate, "GATE"), "change only the capitals");
        a.check(camp(a, owner).posts().get(0).name().equals("GATE"), "renamed: " + camp(a, owner).posts());
        a.finish();
    }

    /** P3: start, extend and finish the camp route; a point outside the radius, a second route and stale edits are refused. */
    private static void routeEditAndLimits(M3aArena a) {
        restoreRadius(a, 24);
        ServerPlayer owner = camper(a, a.ground(2, 2), false);
        dropCampAfter(a, owner);
        refused(a, CampService.startRoute(owner, a.ground(3, 3)), CAMP + "no_camp", "no camp yet");
        ok(a, CampService.setUp(owner), "set up");
        BlockPos c = camp(a, owner).centre().pos();
        refused(a, CampService.insertRoutePoint(owner, 0, a.ground(3, 3), a.ground(4, 4)), CAMP + "no_route", "extend a route that is not there");
        refused(a, CampService.startRoute(owner, c.offset(25, 0, 0)), CAMP + "too_far", "start 25 blocks out");
        a.check(camp(a, owner).routes().isEmpty(), "a refused start changes nothing");

        BlockPos p0 = a.ground(3, 3);
        BlockPos p1 = a.ground(6, 3);
        BlockPos p2 = a.ground(6, 6);
        ok(a, CampService.startRoute(owner, p0), "start the route");
        a.check(camp(a, owner).routes().size() == 1 && camp(a, owner).routes().getFirst().points().equals(List.of(p0)), "one route, one point");
        refused(a, CampService.startRoute(owner, p1), CAMP + "limit_routes", "a second route");
        a.check(camp(a, owner).routes().getFirst().name().isEmpty(), "a new route is stored without a name");
        a.check(io.github.linusx1402.garrison.model.CampRoutes.shown(camp(a, owner).routes().getFirst().name(), 0).equals("Camp route 1"), "shown as Camp route 1");
        var limit = CampService.startRoute(owner, p1).refusal().getContents();
        a.check(limit instanceof TranslatableContents lt && lt.getArgs().length == 1 && Integer.valueOf(1).equals(lt.getArgs()[0]), "limit_routes carries the limit: " + limit);
        ok(a, CampService.insertRoutePoint(owner, 0, p0, p1), "second point");
        refused(a, CampService.insertRoutePoint(owner, 0, p2, a.ground(3, 6)), TERRITORY + "stale_patrol", "stale: the point at 0 is not p2");
        refused(a, CampService.insertRoutePoint(owner, 5, p0, a.ground(3, 6)), TERRITORY + "bad_index", "index past the end");
        refused(a, CampService.insertRoutePoint(owner, 1, p1, p1), TERRITORY + "duplicate_spot", "the same point twice");
        refused(a, CampService.insertRoutePoint(owner, 1, p1, c.offset(25, 0, 0)), CAMP + "too_far", "a point outside the camp radius");
        ok(a, CampService.insertRoutePoint(owner, 1, p1, p2), "third point");
        a.check(camp(a, owner).routes().getFirst().points().equals(List.of(p0, p1, p2)), "points: " + camp(a, owner).routes());
        refused(a, CampService.finishRoute(owner, 0, p1), TERRITORY + "stale_patrol", "finish with a stale point");
        ok(a, CampService.finishRoute(owner, 0, p0), "finish: link the last point back to point 0");
        a.check(camp(a, owner).routes().getFirst().join().equals(Optional.of(0)), "joined to point 0");
        ok(a, CampService.removeRoutePoint(owner, 2, p2), "remove the last point");
        ok(a, CampService.removeRoutePoint(owner, 1, p1), "remove another");
        ok(a, CampService.removeRoutePoint(owner, 0, p0), "remove the last point of the route takes the route");
        a.check(camp(a, owner).routes().isEmpty(), "no route left");
        ok(a, CampService.startRoute(owner, p0), "a new route can be started again");
        ok(a, CampService.removeRoute(owner), "remove the route");
        refused(a, CampService.removeRoute(owner), CAMP + "no_route", "remove it again");
        a.finish();
    }

    /** P3: a personal guard on the camp route has role CAMP_ROUTE and a PATROL zone; removing the route sends it to CAMP, breaking the camp HOME. */
    private static void routeAssignAndZone(M3aArena a) {
        ServerPlayer owner = camper(a, a.ground(2, 2), false);
        dropCampAfter(a, owner);
        Guard guard = personal(a, a.ground(4, 4), owner, true);
        ok(a, CampService.setUp(owner), "set up");
        refused(a, CampService.assignRoute(owner, guard), CAMP + "no_route", "no route yet");
        BlockPos p0 = a.ground(3, 3);
        BlockPos p1 = a.ground(7, 3);
        ok(a, CampService.startRoute(owner, p0), "start");
        refused(a, CampService.assignRoute(owner, guard), "message.guardvillagersgarrison.order.route_too_short", "a one-point route");
        ok(a, CampService.insertRoutePoint(owner, 0, p0, p1), "second point");
        Camp camp = camp(a, owner);
        UUID routeId = camp.routes().getFirst().id();

        guard.setFollowing(true);
        ok(a, CampService.assignRoute(owner, guard), "assign the route, owner without the rank");
        GuardDuty d = M3aArena.duty(guard);
        a.check(d.role() == GuardRole.CAMP_ROUTE && d.routeId().equals(Optional.of(routeId)) && d.territoryId().isEmpty()
                && d.home().equals(Optional.of(camp.centre())) && !guard.isFollowing(), "CAMP_ROUTE on the route, follow ended: " + d);
        a.check(a.data().rosterEntry(guard.getUUID()).map(e -> e.role() == GuardRole.CAMP_ROUTE).orElse(false), "the roster has the role");
        DutyZone zone = DutyZone.of(d, a.data()).orElse(null);
        a.check(zone != null && zone.role() == GuardRole.PATROL && zone.route() != null && zone.route().id().equals(routeId),
                "the zone is the camp route as a PATROL zone: " + zone);

        // A stranger may not.
        ServerPlayer stranger = camper(a, a.ground(3, 5), true);
        refused(a, CampService.assignRoute(stranger, guard), "message.guardvillagersgarrison.order.denied", "a stranger");

        // Removing the route sends the guard to the camp area.
        ok(a, CampService.removeRoute(owner), "remove the route");
        d = M3aArena.duty(guard);
        a.check(d.role() == GuardRole.CAMP && d.routeId().isEmpty(), "back to the camp area: " + d);

        // Re-assign, then break the camp: HOME at the old centre.
        ok(a, CampService.startRoute(owner, p0), "new route");
        ok(a, CampService.insertRoutePoint(owner, 0, p0, p1), "its second point");
        ok(a, CampService.assignRoute(owner, guard), "assign again");
        a.check(M3aArena.duty(guard).role() == GuardRole.CAMP_ROUTE, "on the route again");
        ok(a, CampService.breakCamp(owner), "break the camp");
        d = M3aArena.duty(guard);
        a.check(d.role() == GuardRole.HOME && d.routeId().isEmpty() && d.home().equals(Optional.of(camp.centre())), "HOME at the old centre: " + d);
        a.finish();
    }

    /** Review M1: the duty repair (runs after the assignment and every 20 ticks) must keep CAMP_ROUTE and its route id; a vanished route gives CAMP. */
    private static void routeGuardKeepsRole(M3aArena a) {
        ServerPlayer owner = camper(a, a.ground(2, 2), false);
        dropCampAfter(a, owner);
        Guard guard = personal(a, a.ground(4, 4), owner, false);
        ok(a, CampService.setUp(owner), "set up");
        BlockPos p0 = a.ground(3, 3);
        BlockPos p1 = a.ground(7, 3);
        ok(a, CampService.startRoute(owner, p0), "start");
        ok(a, CampService.insertRoutePoint(owner, 0, p0, p1), "second point");
        UUID routeId = camp(a, owner).routes().getFirst().id();
        ok(a, CampService.assignRoute(owner, guard), "assign");
        a.later(60, () -> {
            GuardDuty d = M3aArena.duty(guard);
            a.check(d.role() == GuardRole.CAMP_ROUTE && d.routeId().equals(Optional.of(routeId)), "still CAMP_ROUTE with its route after the repair ran: " + d);
            DutyZone zone = DutyZone.of(d, a.data()).orElse(null);
            a.check(zone != null && zone.role() == GuardRole.PATROL && zone.route() != null && zone.route().id().equals(routeId), "PATROL zone: " + zone);
            // The route vanishes behind the guard's back (as for an unloaded one): the repair makes it a camp guard.
            a.data().putCamp(owner.getUUID(), camp(a, owner).withRoutes(List.of()));
            a.later(60, () -> {
                GuardDuty r = M3aArena.duty(guard);
                a.check(r.role() == GuardRole.CAMP && r.routeId().isEmpty(), "route gone: back to CAMP: " + r);
                a.finish();
            });
        });
    }

    /** Review S1: a route with a point outside a lowered radius cannot be extended or closed, but points and the route can be removed. */
    private static void routeBeyondLoweredRadius(M3aArena a) {
        restoreRadius(a, 24);
        ServerPlayer owner = camper(a, a.ground(2, 2), false);
        dropCampAfter(a, owner);
        ok(a, CampService.setUp(owner), "set up");
        BlockPos p0 = a.ground(3, 3);
        BlockPos p1 = a.ground(7, 3);
        ok(a, CampService.startRoute(owner, p0), "start");
        ok(a, CampService.insertRoutePoint(owner, 0, p0, p1), "second point");
        BlockPos c = camp(a, owner).centre().pos();
        int dist = (int) Math.ceil(Math.max(Math.hypot(p0.getX() - c.getX(), p0.getZ() - c.getZ()), Math.hypot(p1.getX() - c.getX(), p1.getZ() - c.getZ())));
        GarrisonConfig.CAMP_MAX_RADIUS.set(Math.max(1, dist - 1));
        refused(a, CampService.insertRoutePoint(owner, 1, p1, a.ground(4, 4)), CAMP + "route_beyond_radius", "extend");
        refused(a, CampService.finishRoute(owner, 0, p0), CAMP + "route_beyond_radius", "close");
        ok(a, CampService.removeRoutePoint(owner, 1, p1), "removing a point stays possible");
        ok(a, CampService.removeRoute(owner), "removing the route stays possible");
        a.finish();
    }

    private static void ownerOfflineKeepsDuty(M3aArena a) {
        ServerPlayer owner = camper(a, a.ground(2, 2), false);
        dropCampAfter(a, owner);
        ok(a, CampService.setUp(owner), "set up");
        Guard guard = personal(a, a.ground(4, 4), owner, false);
        ok(a, CampService.assign(owner, guard, Optional.empty()), "assign");
        owner.discard();
        a.later(100, () -> {
            GuardDuty d = M3aArena.duty(guard);
            a.check(d.role() == GuardRole.CAMP, "keeps the camp role with its owner gone: " + d);
            DutyZone zone = DutyZone.of(d, a.data()).orElse(null);
            a.check(zone != null && zone.role() == GuardRole.AREA && zone.dimension().equals(a.level.dimension()), "keeps its camp zone: " + zone);
            a.check(zone.territory() != null && zone.territory().id().equals(camp(a, owner).id()), "the zone is the camp's");
            a.finish();
        });
    }

    private static void otherDimensionHolds(M3aArena a) {
        ServerPlayer owner = camper(a, a.ground(2, 2), false);
        dropCampAfter(a, owner);
        BlockPos netherCentre = new BlockPos(a.corner.getX() / 8, 70, a.corner.getZ() / 8);
        Camp nether = new Camp(UUID.randomUUID(), GlobalPos.of(Level.NETHER, netherCentre),
                CircleArea.of(netherCentre.getX(), netherCentre.getZ(), 12, 68, 76), List.of());
        a.data().putCamp(owner.getUUID(), nether);
        Guard guard = personal(a, a.ground(5, 5), owner, false);
        BlockPos start = guard.blockPosition();
        ok(a, CampService.assign(owner, guard, Optional.empty()), "assign from another dimension");
        a.later(200, () -> {
            DutyState state = DutyState.of(guard);
            a.check(M3aArena.duty(guard).role() == GuardRole.CAMP, "keeps the camp role: " + M3aArena.duty(guard));
            a.check(!state.isStuck(), "not stuck");
            a.check(state.isAway(), "waits where it is (away from a camp it cannot reach)");
            a.check(Math.hypot(guard.getBlockX() - start.getX(), guard.getBlockZ() - start.getZ()) <= 3, "holds near its spot, at " + guard.blockPosition());
            DutyZone zone = state.activeZone(guard);
            a.check(zone != null && zone.dimension().equals(a.level.dimension()) && zone.role() == GuardRole.STAY, "holds a spot here: " + zone);
            a.finish();
        });
    }

    private static void persistsAcrossReload(M3aArena a) {
        ServerPlayer owner = camper(a, a.ground(2, 2), false);
        dropCampAfter(a, owner);
        ok(a, CampService.setUp(owner), "set up");
        ok(a, CampService.addPost(owner, a.ground(5, 2), "Gate"), "post");
        Camp camp = camp(a, owner);
        var nbt = GarrisonData.CODEC.encodeStart(NbtOps.INSTANCE, a.data()).getOrThrow();
        GarrisonData back = GarrisonData.CODEC.parse(NbtOps.INSTANCE, nbt).getOrThrow();
        a.check(back.camp(owner.getUUID()).equals(Optional.of(camp)), "NBT round trip keeps the camp");
        var json = GarrisonData.CODEC.encodeStart(JsonOps.INSTANCE, a.data()).getOrThrow();
        a.check(GarrisonData.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow().camp(owner.getUUID()).equals(Optional.of(camp)), "JSON round trip");
        a.check(back.campView(owner.getUUID()).map(t -> t.posts().size() == 1).orElse(false), "the reloaded camp gives guards a zone");
        a.finish();
    }

    private static void rejectsForeignAndGarbage(M3aArena a) {
        ServerPlayer owner = camper(a, a.ground(2, 2), false);
        ServerPlayer other = camper(a, a.ground(3, 3), true);
        ServerPlayer flooder = camper(a, a.ground(4, 4), false);
        dropCampAfter(a, owner);
        dropCampAfter(a, other);
        dropCampAfter(a, flooder);
        List<CustomPacketPayload> ownerBox = new ArrayList<>();
        List<CustomPacketPayload> otherBox = new ArrayList<>();
        List<CustomPacketPayload> floodBox = new ArrayList<>();
        GarrisonNetwork.intercept(owner.getUUID(), ownerBox::add);
        GarrisonNetwork.intercept(other.getUUID(), otherBox::add);
        GarrisonNetwork.intercept(flooder.getUUID(), floodBox::add);

        ServerHandlers.onCampAction(owner, new CampActionPayload(new CampAction.SetUp()));
        a.check(lastSuccess(ownerBox), "set up answered with success");
        ServerHandlers.onCampAction(owner, new CampActionPayload(new CampAction.AddPost(a.ground(5, 2), "")));
        Camp camp = camp(a, owner);
        // The other player has no camp: every edit is refused, the owner's camp is untouched.
        ServerHandlers.onCampAction(other, new CampActionPayload(new CampAction.SetArea(circle(camp.centre().pos(), 0, 0, 4))));
        a.check((CAMP + "no_camp").equals(lastKey(otherBox)), "foreign area edit refused: " + lastKey(otherBox));
        ServerHandlers.onCampAction(other, new CampActionPayload(new CampAction.RemovePost(camp.posts().getFirst().id())));
        a.check((CAMP + "no_camp").equals(lastKey(otherBox)), "foreign post removal refused: " + lastKey(otherBox));
        ServerHandlers.onCampAction(other, new CampActionPayload(new CampAction.Break()));
        a.check((CAMP + "no_camp").equals(lastKey(otherBox)), "foreign break refused");
        a.check(camp(a, owner).equals(camp), "the owner's camp is unchanged");
        // Garbage shapes from the owner.
        ServerHandlers.onCampAction(owner, new CampActionPayload(new CampAction.SetArea(CircleArea.of(camp.centre().pos().getX(),
                camp.centre().pos().getZ(), 500, 60, 70))));
        a.check((TERRITORY + "shape_size").equals(lastKey(ownerBox)), "huge circle refused: " + lastKey(ownerBox));
        ServerHandlers.onCampAction(owner, new CampActionPayload(new CampAction.SetArea(RectArea.of(40_000_000, 60, 0, 40_000_010, 70, 10))));
        a.check((TERRITORY + "shape_bounds").equals(lastKey(ownerBox)), "rectangle outside the world refused: " + lastKey(ownerBox));
        ServerHandlers.onCampAction(owner, new CampActionPayload(new CampAction.SetArea(circle(camp.centre().pos(), 100, 0, 5))));
        a.check((CAMP + "too_far").equals(lastKey(ownerBox)), "far circle refused: " + lastKey(ownerBox));
        ServerHandlers.onCampAction(owner, new CampActionPayload(new CampAction.SetUp()));
        a.check((CAMP + "camp_exists").equals(lastKey(ownerBox)), "second set up packet refused");
        a.check(camp(a, owner).equals(camp), "garbage changes nothing");
        // A flood hits the rate limiter.
        for (int i = 0; i < 100; i++) ServerHandlers.onCampAction(flooder, new CampActionPayload(new CampAction.Break()));
        a.check(("message.guardvillagersgarrison.net.rate_limited").equals(lastKey(floodBox)), "flood is rate limited: " + lastKey(floodBox));
        a.finish();
    }

    private static ActionResultPayload last(List<CustomPacketPayload> box) {
        for (int i = box.size() - 1; i >= 0; i--) if (box.get(i) instanceof ActionResultPayload r) return r;
        return null;
    }

    private static boolean lastSuccess(List<CustomPacketPayload> box) {
        ActionResultPayload r = last(box);
        return r != null && r.success();
    }

    private static String lastKey(List<CustomPacketPayload> box) {
        ActionResultPayload r = last(box);
        if (r == null) return null;
        return r.message().getContents() instanceof TranslatableContents t ? t.getKey() : "?";
    }
}
