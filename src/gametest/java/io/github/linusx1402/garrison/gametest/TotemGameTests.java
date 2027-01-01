package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.ai.MainHandMeal;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.store.GuardStore;
import java.util.function.Consumer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** Totems of undying in a guard's pouch (and hands): used on lethal damage, one at a time, hands first. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class TotemGameTests {
    private static final int Z = -900_000;
    private static final int X0 = -960_000;

    private TotemGameTests() {}

    private record Case(String name, Consumer<M3aArena> body) {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        Case[] cases = {
                new Case("pouch_totem_saves", TotemGameTests::pouchSaves),
                new Case("two_totems_only_one_used", TotemGameTests::two),
                new Case("hand_totem_first", TotemGameTests::handFirst),
                new Case("no_totem_dies", TotemGameTests::none),
                new Case("bypassing_damage_kills_and_totem_drops", TotemGameTests::bypass),
                new Case("death_while_drinking_loses_nothing", TotemGameTests::drinking)};
        for (int i = 0; i < cases.length; i++) {
            M3aArena.register(event, "totem_" + cases[i].name(), 200, X0 - 2_000 * i, Z, cases[i].body());
        }
    }

    private static Guard guard(M3aArena a) {
        Guard g = a.guard(a.ground(0, 0), GuardDuty.UNASSIGNED, false);
        g.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20.0);
        g.setHealth(20.0F);
        g.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        return g;
    }

    private static void lethal(M3aArena a, Guard g) {
        g.hurtServer(a.level, a.level.damageSources().generic(), 1000.0F);
    }

    private static int totems(Guard g) {
        int n = 0;
        for (int i = 0; i < GuardStore.SIZE; i++) if (GuardStore.of(g).getItem(i).is(Items.TOTEM_OF_UNDYING)) n += GuardStore.of(g).getItem(i).getCount();
        for (EquipmentSlot s : new EquipmentSlot[] {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
            if (g.getItemBySlot(s).is(Items.TOTEM_OF_UNDYING)) n += g.getItemBySlot(s).getCount();
        }
        return n;
    }

    private static void pouchSaves(M3aArena a) {
        Guard g = guard(a);
        GuardStore.of(g).setItem(2, new ItemStack(Items.TOTEM_OF_UNDYING));
        a.later(2, () -> lethal(a, g));
        a.later(5, () -> {
            a.check(g.isAlive() && g.getHealth() > 0.0F, "alive, health " + g.getHealth());
            a.check(totems(g) == 0, "the totem is used up");
            a.check(g.hasEffect(MobEffects.REGENERATION), "regeneration active");
            a.check(g.hasEffect(MobEffects.ABSORPTION), "absorption active");
            a.finish();
        });
    }

    private static void two(M3aArena a) {
        Guard g = guard(a);
        GuardStore.of(g).setItem(0, new ItemStack(Items.TOTEM_OF_UNDYING));
        GuardStore.of(g).setItem(1, new ItemStack(Items.TOTEM_OF_UNDYING));
        a.later(2, () -> lethal(a, g));
        a.later(5, () -> {
            a.check(g.isAlive(), "alive");
            a.check(totems(g) == 1, "one totem left, has " + totems(g));
            a.finish();
        });
    }

    private static void handFirst(M3aArena a) {
        Guard g = guard(a);
        g.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        GuardStore.of(g).setItem(0, new ItemStack(Items.TOTEM_OF_UNDYING));
        a.later(2, () -> lethal(a, g));
        a.later(5, () -> {
            a.check(g.isAlive(), "alive");
            a.check(g.getOffhandItem().isEmpty(), "the hand totem was used, off hand " + g.getOffhandItem());
            a.check(GuardStore.of(g).getItem(0).is(Items.TOTEM_OF_UNDYING), "the pouch totem is kept");
            a.finish();
        });
    }

    private static void none(M3aArena a) {
        Guard g = guard(a);
        a.later(2, () -> lethal(a, g));
        a.later(5, () -> {
            a.check(!g.isAlive(), "dead without a totem");
            a.finish();
        });
    }

    private static void bypass(M3aArena a) {
        Guard g = guard(a);
        GuardStore.of(g).setItem(0, new ItemStack(Items.TOTEM_OF_UNDYING));
        a.later(2, () -> {
            DamageSource kill = a.level.damageSources().genericKill();
            g.hurtServer(a.level, kill, 1000.0F);
        });
        a.later(8, () -> {
            a.check(!g.isAlive(), "dead despite the totem");
            boolean dropped = !a.level.getEntitiesOfClass(ItemEntity.class, g.getBoundingBox().inflate(6.0),
                    e -> e.getItem().is(Items.TOTEM_OF_UNDYING)).isEmpty();
            a.check(dropped, "the totem dropped");
            a.finish();
        });
    }

    private static void drinking(M3aArena a) {
        Guard g = guard(a);
        GuardStore.of(g).setItem(0, PotionContents.createItemStack(Items.POTION, Potions.FIRE_RESISTANCE));
        GuardStore.of(g).setItem(1, new ItemStack(Items.TOTEM_OF_UNDYING));
        a.later(2, () -> a.check(MainHandMeal.begin(g, 0), "the drink starts"));
        a.later(6, () -> lethal(a, g));
        a.later(10, () -> {
            a.check(g.isAlive(), "alive");
            a.check(!MainHandMeal.isEating(g) && g.getMainHandItem().is(Items.IRON_SWORD), "sword back, has " + g.getMainHandItem());
            a.check(totems(g) == 0, "the totem is used up");
            boolean potion = false;
            for (int i = 0; i < GuardStore.SIZE; i++) potion |= GuardStore.of(g).getItem(i).is(Items.POTION);
            a.check(potion, "the potion is back in the pouch");
            a.finish();
        });
    }
}
