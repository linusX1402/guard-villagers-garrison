package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.block.BoardResolution;
import io.github.linusx1402.garrison.block.GarrisonBoardBlock;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.land.LandGeometry;
import io.github.linusx1402.garrison.land.SettlementLand;
import io.github.linusx1402.garrison.land.SettlementLevel;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.network.NetLimits;
import io.github.linusx1402.garrison.rules.LandRules;
import io.github.linusx1402.garrison.rules.LandRules.LandBatch;
import io.github.linusx1402.garrison.rules.LandRules.LandCheck;
import io.github.linusx1402.garrison.rules.LandRules.LandView;
import io.github.linusx1402.garrison.rules.SettlementLevels;
import io.github.linusx1402.garrison.rules.SettlementRule;
import io.github.linusx1402.garrison.rules.UpgradeCost;
import io.github.linusx1402.garrison.rules.UpgradeCosts;
import io.github.linusx1402.garrison.rules.UpgradeInventory;
import io.github.linusx1402.garrison.rules.UpgradeRefusal;
import io.github.linusx1402.garrison.rules.UpgradeRules;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/**
 * Claiming, releasing and upgrading at a scribe's desk. Everything the client sends is untrusted: the board, the
 * settlement, the right to manage it and every chunk are checked here. The rate limit sits in front of it, in the board
 * action handler. Nothing is loaded.
 */
public final class LandService {
    /** Chunk coordinates the world can have; anything beyond is refused before any arithmetic on it. */
    private static final int MAX_CHUNK = 1_875_000;

    private LandService() {}

    /**
     * @param key lang key after {@code message.guardvillagersgarrison.}; empty means "say nothing" (the settlement is gone)
     */
    public record LandResult(boolean ok, String key, List<String> args) {
        public LandResult {
            args = List.copyOf(args);
        }

        static LandResult fail(String key, String... args) {
            return new LandResult(false, key, List.of(args));
        }

        static LandResult success(String key) {
            return new LandResult(true, key, List.of());
        }

        public Component component() {
            if (key.isEmpty()) return Component.empty();
            return Component.translatable("message.guardvillagersgarrison." + key, args.toArray());
        }
    }

    /** The batch from the wire lists; duplicates collapse. */
    public static LandBatch batch(List<Long> claim, List<Long> release) {
        Set<ChunkPos> c = new HashSet<>();
        for (long l : claim) c.add(ChunkPos.unpack(l));
        Set<ChunkPos> r = new HashSet<>();
        for (long l : release) r.add(ChunkPos.unpack(l));
        return new LandBatch(c, r);
    }

    /** Claims and releases the chunks of the batch, all or nothing. The level stays. */
    public static LandResult apply(ServerPlayer player, BlockPos boardPos, LandBatch batch) {
        Context ctx = context(player, boardPos);
        if (ctx.refusal != null) return ctx.refusal;
        for (ChunkPos c : batch.claim()) if (outOfWorld(c)) return LandResult.fail("land.too_far");
        for (ChunkPos c : batch.release()) if (outOfWorld(c)) return LandResult.fail("land.too_far");

        LandView view = view(player, ctx.data, ctx.settlement, ctx.land, boardPos, batch.release());
        LandCheck check = LandRules.check(view, batch, LandGeometry.of(boardPos));
        if (check.refusal().isPresent()) {
            String name = check.refusal().get().name().toLowerCase(java.util.Locale.ROOT);
            return check.refusal().get() == LandRules.LandRefusal.BLOCKED
                    ? LandResult.fail("land." + name, check.detail()) : LandResult.fail("land." + name);
        }
        Set<ChunkPos> result = new HashSet<>(ctx.land.chunks());
        result.removeAll(batch.release());
        result.addAll(batch.claim());
        ctx.data.setLand(ctx.land.withChunks(result));
        return LandResult.success("land.applied");
    }

    /** Buys the next level: reputation and cost are checked, then the cost is taken, then the level is set. */
    public static LandResult upgrade(ServerPlayer player, BlockPos boardPos) {
        Context ctx = context(player, boardPos);
        if (ctx.refusal != null) return ctx.refusal;
        SettlementLevel current = ctx.land.level();
        Optional<SettlementLevel> next = current.next();
        if (next.isEmpty()) return LandResult.fail("land.upgrade_max");
        // The footprint may still fit a higher level for free; nobody pays for it just before.
        if (ctx.land.footprintPending()) return LandResult.fail("land.upgrade_pending");
        Optional<UpgradeCost> cost = UpgradeCosts.costFor(next.get());
        if (cost.isEmpty()) return LandResult.fail("land.upgrade_no_cost");

        boolean creative = player.isCreative();
        double reputation = ctx.data.standing(player.getUUID()).reputation();
        var table = SettlementLevels.table();
        Optional<UpgradeRefusal> refusal = UpgradeRules.check(current, reputation,
                UpgradeInventory.countAll(player, cost.get()), cost.get(), table, creative);
        if (refusal.isPresent()) {
            return switch (refusal.get()) {
                case MAX_LEVEL -> LandResult.fail("land.upgrade_max");
                case REPUTATION -> LandResult.fail("land.upgrade_reputation",
                        String.valueOf((int) Math.ceil(table.spec(next.get()).reputation())));
                case COST -> LandResult.fail("land.upgrade_cost");
            };
        }
        if (!creative && !UpgradeInventory.takeAll(player, cost.get())) return LandResult.fail("land.upgrade_cost");
        ctx.data.setLand(ctx.land.withLevel(next.get()));
        return LandResult.success("land.upgraded");
    }

    // ---- shared checks --------------------------------------------------------------------------------------

    private record Context(LandResult refusal, GarrisonData data, Settlement settlement, SettlementLand land) {
        static Context refuse(LandResult r) {
            return new Context(r, null, null, null);
        }
    }

    /** Board in reach and loaded, its settlement still has land and an owner, and the player manages it. */
    private static Context context(ServerPlayer player, BlockPos pos) {
        if (!Authority.isActing(player)) return Context.refuse(LandResult.fail(""));
        if (!(player.level() instanceof ServerLevel level) || !level.isInWorldBounds(pos)) return Context.refuse(LandResult.fail("net.no_board"));
        if (player.distanceToSqr(Vec3.atCenterOf(pos)) > NetLimits.BOARD_REACH * NetLimits.BOARD_REACH) {
            return Context.refuse(LandResult.fail("net.too_far"));
        }
        if (!level.isLoaded(pos) || !(level.getBlockState(pos).getBlock() instanceof GarrisonBoardBlock)) {
            return Context.refuse(LandResult.fail("net.no_board"));
        }
        if (!(GarrisonBoardBlock.resolve(level, pos, false) instanceof BoardResolution.Bound bound)) {
            return Context.refuse(LandResult.fail(""));
        }
        Settlement settlement = bound.settlement();
        GarrisonData data = GarrisonData.get(level.getServer());
        Optional<SettlementLand> land = data.land(settlement.id());
        if (land.isEmpty()) return Context.refuse(LandResult.fail(""));
        UUID id = settlement.id();
        if (SettlementRule.blacklisted(data.access(id), player.getUUID())) return Context.refuse(LandResult.fail("net.blacklisted"));
        if (data.access(id).owner().isEmpty()) return Context.refuse(LandResult.fail("land.unowned"));
        if (!Authority.manages(player, id)) return Context.refuse(LandResult.fail("land.not_manager"));
        return new Context(null, data, settlement, land.get());
    }

    private static boolean outOfWorld(ChunkPos c) {
        return Math.abs((long) c.x()) > MAX_CHUNK || Math.abs((long) c.z()) > MAX_CHUNK;
    }

    private static LandView view(ServerPlayer player, GarrisonData data, Settlement settlement, SettlementLand land, BlockPos board,
                                 Collection<ChunkPos> release) {
        Map<ChunkPos, String> shapes = LandBlockers.shapes(data, settlement);
        Set<ChunkPos> desks = LandBlockers.desks(data, settlement, board);
        if (player.level() instanceof ServerLevel sl) desks.addAll(LandBlockers.loadedDesks(sl, release));
        ChunkPos centre = LandGeometry.of(settlement.center());
        int max = SettlementLevels.spec(land.level()).maxChunks();
        return new LandView() {
            @Override
            public Set<ChunkPos> chunks() {
                return land.chunks();
            }

            @Override
            public ChunkPos centre() {
                return centre;
            }

            @Override
            public int maxChunks() {
                return max;
            }

            @Override
            public boolean freeFor(ChunkPos c) {
                return data.chunkFree(settlement.dimension(), c, settlement.id());
            }

            @Override
            public Optional<String> blockerIn(ChunkPos c) {
                return Optional.ofNullable(shapes.get(c));
            }

            @Override
            public boolean deskIn(ChunkPos c) {
                return desks.contains(c);
            }
        };
    }
}
