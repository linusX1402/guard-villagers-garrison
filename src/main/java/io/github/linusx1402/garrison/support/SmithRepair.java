package io.github.linusx1402.garrison.support;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * Smith repair of guard gear (the base mod's RepairGuardEquipment task, see its mixin): one visit restores a share of the
 * item's maximum durability by the smith's level, a smith helps a set number of guards per day.
 */
public final class SmithRepair {
    /** The guards a smith repaired on one day (the overworld clock day). */
    public record Day(long day, int count) {
        public static final Day NONE = new Day(-1L, 0);
        public static final Codec<Day> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.LONG.fieldOf("day").forGetter(Day::day),
                Codec.INT.fieldOf("count").forGetter(Day::count)).apply(i, Day::new));

        /** The count for {@code today}: a count of an earlier day is gone. */
        public int countOn(long today) {
            return day == today ? count : 0;
        }
    }

    /** The guard a smith helped last (not saved: only for taking turns). */
    private static final Map<Villager, java.util.UUID> LAST = new WeakHashMap<>();

    private SmithRepair() {}

    public static long dayOf(long clockTime) {
        return Math.floorDiv(clockTime, 24000L);
    }

    /** The share of the maximum durability a smith of this villager level (1 to 5) restores. */
    public static double share(int level) {
        return switch (Math.max(1, Math.min(5, level))) {
            case 1 -> GarrisonConfig.SMITH_SHARE_NOVICE.get();
            case 2 -> GarrisonConfig.SMITH_SHARE_APPRENTICE.get();
            case 3 -> GarrisonConfig.SMITH_SHARE_JOURNEYMAN.get();
            case 4 -> GarrisonConfig.SMITH_SHARE_EXPERT.get();
            default -> GarrisonConfig.SMITH_SHARE_MASTER.get();
        };
    }

    /** Durability points restored to an item with {@code max} durability by a smith share: at least one. */
    public static int amount(int max, double share) {
        return Math.max(1, (int) Math.round(max * share));
    }

    /** True for an item at or below half its durability (the base mod's rule for a smith to come). */
    public static boolean needsRepair(ItemStack stack) {
        return stack.isDamaged() && needsRepair(stack.getDamageValue(), stack.getMaxDamage());
    }

    public static boolean needsRepair(int damage, int max) {
        return max > 0 && damage >= max / 2;
    }

    /** The new damage value of an item after a repair of {@code amount} points. */
    public static int repaired(int damage, int amount) {
        return Math.max(0, damage - amount);
    }

    /** True while the smith may help another guard on {@code today}. */
    public static boolean mayHelp(Day day, long today, int perDay) {
        return day.countOn(today) < perDay;
    }

    public static boolean mayHelp(LivingEntity smith) {
        long today = dayOf(smith.level().getOverworldClockTime());
        return mayHelp(smith.getData(ModAttachments.SMITH_DAY), today, GarrisonConfig.SMITH_GUARDS_PER_DAY.get());
    }

    /** The value for the base gate "a day has not passed since the last visit" (0: no wait; else a stamp for all of today). */
    public static long gate(LivingEntity smith, long baseValue) {
        if (mayHelp(smith)) return 0L;
        return dayOf(smith.level().getOverworldClockTime()) * 24000L + 1L;
    }

    /** True when the smith should skip {@code guard}: it helped it last and another guard needs help too. */
    public static boolean skipRepeat(Villager smith, Guard guard, boolean otherNeedsHelp) {
        return otherNeedsHelp && guard.getUUID().equals(LAST.get(smith));
    }

    /** One visit: repairs the worn items that need it (slots {@code from} to {@code to}: armour for an armourer, the hand items for other smiths), counts the guard. */
    public static void visit(Villager smith, Guard guard, int from, int to, java.util.function.Predicate<ItemStack> kind) {
        double share = share(smith.getVillagerData().level());
        for (int slot = from; slot <= to; slot++) {
            ItemStack stack = guard.guardInventory.getItem(slot);
            if (!kind.test(stack) || !needsRepair(stack)) continue;
            stack.setDamageValue(repaired(stack.getDamageValue(), amount(stack.getMaxDamage(), share)));
        }
        long today = dayOf(smith.level().getOverworldClockTime());
        Day day = smith.getData(ModAttachments.SMITH_DAY);
        smith.setData(ModAttachments.SMITH_DAY, new Day(today, day.countOn(today) + 1));
        LAST.put(smith, guard.getUUID());
    }
}
