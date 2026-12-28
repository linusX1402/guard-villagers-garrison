package io.github.linusx1402.garrison.store;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class GuardStoreCodecTest {
    private static RegistryAccess access;
    private final GuardStore.Serializer serializer = new GuardStore.Serializer();

    @BeforeAll
    static void boot() {
        StoreTestBoot.boot();
        access = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    }

    private GuardStore read(CompoundTag tag) {
        return serializer.read(null, TagValueInput.create(ProblemReporter.DISCARDING, access, tag));
    }

    @Test
    void roundTripOfFourStacks() {
        GuardStore store = new GuardStore();
        store.setItem(0, new ItemStack(Items.BREAD, 5));
        store.setItem(1, new ItemStack(Items.SHIELD));
        store.setItem(2, new ItemStack(Items.ARROW, 64));
        store.setItem(3, new ItemStack(Items.STONE, 99));
        var out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, access);
        assertTrue(serializer.write(store, out));
        GuardStore back = read(out.buildResult());
        for (int i = 0; i < 4; i++) assertTrue(ItemStack.matches(store.getItem(i), back.getItem(i)), "slot " + i);
        assertEquals(99, back.getItem(3).getCount(), "an oversize stack is kept");
    }

    @Test
    void emptyStoreWritesNothing() {
        var out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, access);
        assertFalse(serializer.write(new GuardStore(), out));
    }

    @Test
    void garbageInOneSlotLosesOnlyThatSlot() {
        GuardStore store = new GuardStore();
        store.setItem(0, new ItemStack(Items.BREAD, 5));
        store.setItem(2, new ItemStack(Items.SHIELD));
        var out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, access);
        serializer.write(store, out);
        CompoundTag tag = out.buildResult();
        tag.put("s1", StringTag.valueOf("garbage"));
        tag.put("s3", new CompoundTag());
        GuardStore back = read(tag);
        assertEquals(Items.BREAD, back.getItem(0).getItem());
        assertTrue(back.getItem(1).isEmpty());
        assertEquals(Items.SHIELD, back.getItem(2).getItem());
        assertTrue(back.getItem(3).isEmpty());
    }

    @Test
    void missingKeysLoadEmptyAndExtraDataIsIgnored() {
        assertTrue(read(new CompoundTag()).isEmpty());
        CompoundTag extra = new CompoundTag();
        extra.putInt("s9", 3);
        assertTrue(read(extra).isEmpty());
    }
}
