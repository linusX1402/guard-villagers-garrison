package io.github.linusx1402.garrison.ai;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.store.GuardStore;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.InstrumentTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Instrument;
import net.minecraft.world.item.InstrumentItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;
import tallestegg.guardvillagers.common.entities.Guard;

/** The goat horns of guards: who carries one, and the horn at spawn. The call itself is {@link HornCall}. */
public final class GuardHorns {
    private GuardHorns() {}

    /** True when the stack is a goat horn. */
    public static boolean isHorn(ItemStack stack) {
        return stack.is(Items.GOAT_HORN);
    }

    /** A goat horn anywhere in the guard's pouch or hands; null if there is none. */
    public static @Nullable ItemStack find(Guard guard) {
        if (isHorn(guard.getMainHandItem())) return guard.getMainHandItem();
        if (isHorn(guard.getOffhandItem())) return guard.getOffhandItem();
        GuardStore store = GuardStore.of(guard);
        for (int i = 0; i < GuardStore.SIZE; i++) if (isHorn(store.getItem(i))) return store.getItem(i);
        return null;
    }

    /** The pouch slot of a goat horn, or -1 (a horn in a hand is not in the pouch). */
    public static int storeSlot(Guard guard) {
        GuardStore store = GuardStore.of(guard);
        for (int i = 0; i < GuardStore.SIZE; i++) if (isHorn(store.getItem(i))) return i;
        return -1;
    }

    /** The instrument of a horn: its own, else the first regular goat horn. */
    public static @Nullable Instrument instrumentOf(ItemStack horn, RegistryAccess access) {
        var component = horn.get(net.minecraft.core.component.DataComponents.INSTRUMENT);
        if (component != null) return component.instrument().value();
        return access.lookupOrThrow(Registries.INSTRUMENT).get(InstrumentTags.REGULAR_GOAT_HORNS)
                .flatMap(set -> set.stream().findFirst()).map(Holder::value).orElse(null);
    }

    /** Spawn roll with the configured chance. */
    public static boolean rollSpawn(Guard guard, RegistryAccess access, RandomSource random) {
        return rollSpawn(guard, access, random, GarrisonConfig.HORN_SPAWN_CHANCE.get());
    }

    /**
     * Gives a new guard a goat horn with a random regular instrument with {@code chance}, in a free pouch slot. Never replaces
     * anything and never adds a second horn. True if one was given. Only for guards that just spawned.
     */
    public static boolean rollSpawn(Guard guard, RegistryAccess access, RandomSource random, double chance) {
        if (chance <= 0 || random.nextDouble() >= chance || find(guard) != null) return false;
        var set = access.lookupOrThrow(Registries.INSTRUMENT).get(InstrumentTags.REGULAR_GOAT_HORNS);
        if (set.isEmpty()) return false;
        var pick = set.get().getRandomElement(random);
        if (pick.isEmpty()) return false;
        ItemStack horn = InstrumentItem.create(Items.GOAT_HORN, pick.get());
        GuardStore store = GuardStore.of(guard);
        if (!store.canInsert(horn)) return false;
        return store.insert(horn).isEmpty();
    }
}
