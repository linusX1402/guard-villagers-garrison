package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.mixin.basemod.GuardAccessor;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.GuardRole;
import io.github.linusx1402.garrison.model.MountLink;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.LootParams;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;
import tallestegg.guardvillagers.loot_tables.GuardLootTables;

/**
 * Round 3: a camel keeps its own right-click with a guard on it, the bell changes no guard's following, and the spear of a
 * mounted guard often has Knockback. The clicks go through the real interaction path of the player.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class CamelClickGameTests {
    private CamelClickGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        GameTestArena.register(event, "player_click_boards_camel_with_guard", 200, CamelClickGameTests::playerBoards);
        GameTestArena.register(event, "click_on_full_camel_does_nothing", 100, CamelClickGameTests::fullCamel);
        GameTestArena.register(event, "stranger_click_refused_and_no_inventory", 200, CamelClickGameTests::strangerRefused);
        GameTestArena.register(event, "guard_click_still_opens_menu", 100, CamelClickGameTests::guardMenu);
        GameTestArena.register(event, "mounted_spear_knockback_rate", 100, CamelClickGameTests::knockbackRate);
    }

    @SuppressWarnings("deprecation")
    private static ServerPlayer player(GameTestArena a) {
        ServerPlayer player = a.helper.makeMockServerPlayerInLevel();
        player.tickCount = 1; // 0 means the login is still running
        player.setPos(a.centre.getX() + 1.5, a.centre.getY(), a.centre.getZ() + 1.5);
        return player;
    }

    private static Camel camel(GameTestArena a) {
        return a.spawn(EntityTypes.CAMEL, a.at(6, 2), c -> {
            c.setNoAi(true);
            c.setTamed(true);
            c.setItemSlot(EquipmentSlot.SADDLE, new ItemStack(Items.SADDLE));
        });
    }

    /** A guard of {@code owner} sitting in front on the camel. */
    private static Guard seatedGuard(GameTestArena a, Camel camel, UUID owner) {
        Guard guard = a.spawn(GuardEntityType.GUARD.get(), a.at(2, 3), g -> {
            g.setData(ModAttachments.GUARD_DUTY, GuardDuty.UNASSIGNED.withCommander(Optional.of(owner)).withRole(GuardRole.HOME));
            g.setNoAi(true);
        });
        guard.setData(ModAttachments.MOUNT, new MountLink(Optional.of(camel.getUUID()), true, 0L, false));
        a.check(guard.startRiding(camel, true, true), "the guard gets on");
        return guard;
    }

    /** The click as the server sees it: the event first, then the entity's own interaction (the real path of a packet). */
    private static boolean click(ServerPlayer player, net.minecraft.world.entity.Entity target) {
        return player.interactOn(target, InteractionHand.MAIN_HAND, net.minecraft.world.phys.Vec3.ZERO).consumesAction();
    }

    private static void playerBoards(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a);
        Guard guard = seatedGuard(a, camel, player.getUUID());
        a.check(camel.getFirstPassenger() == guard, "the guard drives");
        click(player, camel);
        a.check(player.getVehicle() == camel, "the click on the camel seats the player: vanilla's own interaction");
        a.helper.startSequence().thenExecuteAfter(5, () -> {
            a.check(camel.getFirstPassenger() == player && guard.getVehicle() == camel, "the player is in front, the guard behind");
            a.check(player.containerMenu == player.inventoryMenu, "no menu opened");
            a.succeed();
        });
    }

    /** Two guards on the camel: no free seat, so the click changes nothing and opens nothing. */
    private static void fullCamel(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a);
        Guard driver = seatedGuard(a, camel, player.getUUID());
        Guard gunner = seatedGuard(a, camel, player.getUUID());
        gunner.setData(ModAttachments.MOUNT, new MountLink(Optional.of(camel.getUUID()), true, 0L, true));
        var before = java.util.List.copyOf(camel.getPassengers());
        a.check(before.size() == 2 && before.contains(driver) && before.contains(gunner), "setup: two guards on the camel");
        click(player, camel);
        a.helper.startSequence().thenExecuteAfter(5, () -> {
            a.check(player.getVehicle() == null, "the player does not get on");
            a.check(player.containerMenu == player.inventoryMenu, "no menu opened");
            a.check(camel.getPassengers().equals(before), "both guards keep their seats");
            a.succeed();
        });
    }

    private static void strangerRefused(GameTestArena a) {
        ServerPlayer owner = player(a);
        ServerPlayer stranger = player(a);
        Camel camel = camel(a);
        Guard guard = seatedGuard(a, camel, owner.getUUID());
        click(stranger, camel);
        a.check(stranger.getVehicle() == null, "the stranger does not get on");
        stranger.setShiftKeyDown(true);
        click(stranger, camel);
        a.check(stranger.containerMenu == stranger.inventoryMenu, "no inventory for the stranger (nobody steals the saddle)");
        a.check(camel.getFirstPassenger() == guard, "the guard still drives");
        // The owner may: sneaking opens the camel's inventory (vanilla).
        owner.setShiftKeyDown(true);
        click(owner, camel);
        a.check(owner.containerMenu != owner.inventoryMenu, "the owner opens the camel's inventory");
        a.succeed();
    }

    private static void guardMenu(GameTestArena a) {
        ServerPlayer player = player(a);
        Camel camel = camel(a);
        Guard guard = seatedGuard(a, camel, player.getUUID());
        var event = new PlayerInteractEvent.EntityInteract(player, InteractionHand.MAIN_HAND, guard, net.minecraft.world.phys.Vec3.ZERO);
        NeoForge.EVENT_BUS.post(event);
        a.check(event.isCanceled(), "the click on the guard itself is the guard's (consumed: the guard screen, not the camel)");
        a.check(player.getVehicle() == null, "and the player does not board");
        a.succeed();
    }

    private static void knockbackRate(GameTestArena a) {
        Guard guard = a.spawn(GuardEntityType.GUARD.get(), a.at(2, 3), g -> g.setNoAi(true));
        ((GuardAccessor) guard).garrison$setSpawnWithArmor(false);
        ResourceKey<LootTable> key = ResourceKey.create(Registries.LOOT_TABLE, Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, "entities/mounted_guard"));
        LootTable table = a.level.getServer().reloadableRegistries().getLootTable(key);
        LootParams params = new LootParams.Builder(a.level).withParameter(LootContextParams.THIS_ENTITY, guard).create(GuardLootTables.SLOT);
        var knockback = a.level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.KNOCKBACK);
        int rolls = 1000;
        int[] levels = new int[4];
        for (int seed = 1; seed <= rolls; seed++) {
            table.getRandomItems(params, seed * 7919L);
            ItemStack spear = guard.getMainHandItem();
            a.check(spear.is(Items.IRON_SPEAR), "the mounted guard holds the iron spear");
            levels[Math.min(spear.getEnchantments().getLevel(knockback), 3)]++;
            a.check(spear.getEnchantments().size() <= 1, "nothing but Knockback on it");
        }
        a.check(levels[3] == 0, "never above Knockback II");
        a.check(Math.abs(levels[1] - 300) <= 60, "Knockback I about 30%: " + levels[1] + " of " + rolls);
        a.check(Math.abs(levels[2] - 200) <= 60, "Knockback II about 20%: " + levels[2] + " of " + rolls);
        a.check(Math.abs(levels[0] - 500) <= 70, "no Knockback about 50%: " + levels[0] + " of " + rolls);
        a.succeed();
    }
}
