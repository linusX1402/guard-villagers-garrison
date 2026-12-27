package io.github.linusx1402.garrison.store;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class StowedWeaponCodecTest {
    private static RegistryAccess access;
    private final StowedWeapon.Serializer serializer = new StowedWeapon.Serializer();

    @BeforeAll
    static void boot() {
        StoreTestBoot.boot();
        access = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
    }

    private StowedWeapon read(CompoundTag tag) {
        return serializer.read(null, TagValueInput.create(ProblemReporter.DISCARDING, access, tag));
    }

    private CompoundTag write(StowedWeapon value) {
        var out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, access);
        boolean wrote = serializer.write(value, out);
        assertEquals(!out.buildResult().isEmpty(), wrote);
        return out.buildResult();
    }

    @Test
    void idleWritesNothing() {
        assertTrue(write(StowedWeapon.NONE).isEmpty());
        assertFalse(read(new CompoundTag()).active());
    }

    @Test
    void roundTripKeepsNameAndDamage() {
        ItemStack sword = new ItemStack(Items.IRON_SWORD);
        sword.set(DataComponents.CUSTOM_NAME, Component.literal("Old Faithful"));
        sword.setDamageValue(17);
        StowedWeapon back = read(write(new StowedWeapon(true, sword)));
        assertTrue(back.active());
        assertTrue(ItemStack.matches(sword, back.weapon()));
    }

    @Test
    void unarmedMealStaysActive() {
        StowedWeapon back = read(write(new StowedWeapon(true, ItemStack.EMPTY)));
        assertTrue(back.active());
        assertTrue(back.weapon().isEmpty());
    }

    @Test
    void badWeaponKeepsTheMealFlag() {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("active", true);
        tag.put("weapon", StringTag.valueOf("garbage"));
        StowedWeapon back = assertDoesNotThrow(() -> read(tag));
        assertTrue(back.active());
        assertTrue(back.weapon().isEmpty());
    }
}
