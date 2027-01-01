package io.github.linusx1402.garrison.naming;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.settlement.Memberships;
import java.util.Optional;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Gives every unnamed guard a generated name as its real custom name (like a name tag). Guards from garrison buildings carry
 * {@link #BUILDING_TAG} and get an epithet too. The naming waits {@link #NAME_DELAY_TICKS} ticks so that a name set by the player
 * or by a villager-names style mod wins, and it never overwrites or changes a name. {@code tickCount} restarts after a load, so
 * unnamed guards from older worlds are named shortly after they load.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class GuardNaming {
    /** Vanilla entity tag (saved with the entity) marking a guard that a garrison building spawned. */
    public static final String BUILDING_TAG = "guardvillagersgarrison.building_guard";
    /** Set on the two foot guards of a garrison stable ({@code stableGuardMounted} off); the replenisher neither counts nor replaces them. */
    public static final String STABLE_TAG = "guardvillagersgarrison.stable_guard";
    public static final int NAME_DELAY_TICKS = 40;

    private GuardNaming() {}

    @SubscribeEvent
    static void onTick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof Guard guard) || !(guard.level() instanceof ServerLevel)) return;
        if (guard.tickCount < NAME_DELAY_TICKS) return;
        if (guard.hasCustomName()) {
            // Named by another mod or a name tag after it joined: settle the gender once, before a second rename can change it.
            if (guard.tickCount == NAME_DELAY_TICKS) GuardGenders.of(guard);
            return;
        }
        nameIfUnnamed(guard);
    }

    /** A guard that already has a name when it loads (an older world, a saved name tag, another mod) settles its gender now, before anything can rename it. */
    @SubscribeEvent
    static void onJoin(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent event) {
        if (!(event.getEntity() instanceof Guard guard) || !(event.getLevel() instanceof ServerLevel)) return;
        if (guard.hasCustomName()) GuardGenders.of(guard);
    }

    /**
     * Sets the generated name unless the guard already has a custom name. Returns true when it named the guard. The style is the
     * one of the guard's settlement (its membership, else a known settlement where it stands), else the biome where it stands.
     */
    public static boolean nameIfUnnamed(Guard guard) {
        if (guard.hasCustomName() || !(guard.level() instanceof ServerLevel level)) return false;
        return nameIfUnnamed(guard, styleOf(level, guard));
    }

    /** Same, for a caller that knows the style (a guard that replenishes a village). */
    public static boolean nameIfUnnamed(Guard guard, NameStyle style) {
        if (guard.hasCustomName()) return false;
        long seed = GuardNames.seedOf(guard.getUUID());
        String name = guard.entityTags().contains(BUILDING_TAG) ? GuardNames.withEpithet(seed, style) : GuardNames.firstName(seed, style);
        guard.setCustomName(Component.literal(name));
        // A stored gender always wins (the owner picked it, then cleared the name): only a guard without one takes it from the name.
        if (guard.getData(ModAttachments.GUARD_GENDER).isEmpty()) GuardGenders.set(guard, GuardNames.genderOf(name));
        return true;
    }

    /** The style for a guard: settlement style if any, else the biome style at its position. */
    static NameStyle styleOf(ServerLevel level, Guard guard) {
        GarrisonData data = GarrisonData.get(level.getServer());
        Optional<Settlement> settlement = Memberships.settlementOf(data, guard.getData(ModAttachments.GUARD_DUTY));
        if (settlement.isEmpty()) settlement = data.settlementAt(level.dimension(), guard.blockPosition());
        // The centre is a position in the settlement's own dimension, which the guard may have left with its owner.
        Optional<NameStyle> settlementStyle = settlement.flatMap(s -> Optional.ofNullable(level.getServer().getLevel(s.dimension()))
                .map(home -> NameStyles.ofSettlement(home, s.center())));
        return NamingChoice.styleFor(settlementStyle, NameStyles.at(level, guard.blockPosition()));
    }
}
