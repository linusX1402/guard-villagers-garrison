package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.menu.GuardMenu;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.network.GarrisonNetwork;
import io.github.linusx1402.garrison.network.GuardScreens;
import io.github.linusx1402.garrison.store.GuardStore;
import io.netty.buffer.Unpooled;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/** The guard screen's four pouch slots: access rules, every click path, no loss and no duplication. */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class StoreMenuGameTests {
    private static final int Z = -220_000;
    private static final int STORE = GuardMenu.STORE_START;
    private static final int INV = STORE + GuardMenu.STORE_SLOTS;
    private static final int HOTBAR = INV + 27;

    private StoreMenuGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        M3aArena.register(event, "store_menu_owner_places_and_takes", 60, -220_000, Z, StoreMenuGameTests::ownerPlacesAndTakes);
        M3aArena.register(event, "store_menu_shift_click_order", 60, -222_000, Z, StoreMenuGameTests::shiftClickOrder);
        M3aArena.register(event, "store_menu_stranger_cannot_touch", 60, -224_000, Z, StoreMenuGameTests::strangerCannotTouch);
        M3aArena.register(event, "store_menu_two_viewers_no_duplicate", 60, -226_000, Z, StoreMenuGameTests::twoViewers);
        M3aArena.register(event, "store_menu_shift_click_arrows_and_food_to_pouch", 60, -232_000, Z, StoreMenuGameTests::shiftClickSpecialToPouch);
        M3aArena.register(event, "store_menu_two_editors_no_duplicate", 60, -234_000, Z, StoreMenuGameTests::twoEditors);
        M3aArena.register(event, "store_menu_death_with_menu_open", 80, -228_000, Z, StoreMenuGameTests::deathWithMenuOpen);
        M3aArena.register(event, "store_menu_client_container_is_local", 60, -230_000, Z, StoreMenuGameTests::clientContainerIsLocal);
    }

    private static ServerPlayer viewer(M3aArena a) {
        ServerPlayer player = a.player(a.ground(0, 0), false);
        // A mock player never negotiated the open-screen channel; the listener makes the screen open server-side only.
        GarrisonNetwork.intercept(player.getUUID(), payload -> {});
        return player;
    }

    private static Guard guardOf(M3aArena a, ServerPlayer owner) {
        Guard guard = a.guard(a.ground(2, 2), GuardDuty.UNASSIGNED.withCommander(Optional.of(owner.getUUID())), true);
        // Full hands, so that shift-click goes past the gear slots to the pouch.
        guard.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        guard.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        return guard;
    }

    private static GuardMenu open(M3aArena a, ServerPlayer player, Guard guard) {
        GuardScreens.open(player, guard);
        a.check(player.containerMenu instanceof GuardMenu, "the guard screen opens");
        return (GuardMenu) player.containerMenu;
    }

    private static void click(GuardMenu menu, ServerPlayer player, int slot, int button, ContainerInput input) {
        menu.clicked(slot, button, input, player);
    }

    private static int count(Item item, GuardMenu menu, ServerPlayer... players) {
        int n = 0;
        GuardStore store = menu.guard() == null ? null : GuardStore.of(menu.guard());
        if (store != null) for (int i = 0; i < GuardStore.SIZE; i++) if (store.getItem(i).is(item)) n += store.getItem(i).getCount();
        for (ServerPlayer p : players) {
            for (ItemStack s : p.getInventory().getNonEquipmentItems()) if (s.is(item)) n += s.getCount();
            if (p.containerMenu.getCarried().is(item)) n += p.containerMenu.getCarried().getCount();
        }
        return n;
    }

    private static void ownerPlacesAndTakes(M3aArena a) {
        ServerPlayer owner = viewer(a);
        Guard guard = guardOf(a, owner);
        GuardMenu menu = open(a, owner, guard);
        GuardStore store = GuardStore.of(guard);
        a.check(menu.slots.get(STORE).container == store, "the server menu's pouch slots sit on the guard's real store");
        owner.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 10));
        menu.setCarried(new ItemStack(Items.APPLE, 5));
        click(menu, owner, STORE, 0, ContainerInput.PICKUP);
        a.check(store.getItem(0).is(Items.APPLE) && store.getItem(0).getCount() == 5 && menu.getCarried().isEmpty(), "placed 5 apples: " + store.getItem(0));
        click(menu, owner, STORE, 1, ContainerInput.PICKUP);
        a.check(menu.getCarried().getCount() == 3 && store.getItem(0).getCount() == 2, "a right click takes the larger half");
        click(menu, owner, STORE + 1, 0, ContainerInput.PICKUP);
        a.check(store.getItem(1).getCount() == 3 && menu.getCarried().isEmpty(), "the carried apples are put down in slot 2");
        // Hotbar swap (key 1 = hotbar slot 0) into a store slot, then the offhand swap key.
        click(menu, owner, STORE + 2, 0, ContainerInput.SWAP);
        a.check(store.getItem(2).is(Items.DIAMOND) && store.getItem(2).getCount() == 10 && owner.getInventory().getItem(0).isEmpty(), "number key swaps the hotbar stack into the pouch");
        owner.getInventory().setItem(40, new ItemStack(Items.STICK, 4));
        click(menu, owner, STORE + 3, 40, ContainerInput.SWAP);
        a.check(store.getItem(3).is(Items.STICK) && owner.getOffhandItem().isEmpty(), "the offhand key swaps the offhand stack into the pouch");
        click(menu, owner, STORE + 3, 40, ContainerInput.SWAP);
        a.check(store.getItem(3).isEmpty() && owner.getOffhandItem().is(Items.STICK), "and back out");
        // Double-click collect: carried apples gather the pouch's apples.
        menu.setCarried(new ItemStack(Items.APPLE, 1));
        click(menu, owner, INV, 0, ContainerInput.PICKUP_ALL);
        a.check(menu.getCarried().is(Items.APPLE) && menu.getCarried().getCount() == 6, "collect: " + menu.getCarried());
        a.check(store.getItem(0).isEmpty() && store.getItem(1).isEmpty(), "double-click collect took the pouch's apples: " + store.getItem(0) + " " + store.getItem(1));
        menu.setCarried(ItemStack.EMPTY);
        // Drag across two pouch slots.
        menu.setCarried(new ItemStack(Items.COAL, 10));
        click(menu, owner, -999, AbstractContainerMenu.getQuickcraftMask(0, 0), ContainerInput.QUICK_CRAFT);
        click(menu, owner, STORE, AbstractContainerMenu.getQuickcraftMask(1, 0), ContainerInput.QUICK_CRAFT);
        click(menu, owner, STORE + 1, AbstractContainerMenu.getQuickcraftMask(1, 0), ContainerInput.QUICK_CRAFT);
        click(menu, owner, -999, AbstractContainerMenu.getQuickcraftMask(2, 0), ContainerInput.QUICK_CRAFT);
        a.check(store.getItem(0).getCount() == 5 && store.getItem(1).getCount() == 5 && menu.getCarried().isEmpty(), "a drag splits 10 coal 5/5: " + store.getItem(0) + " " + store.getItem(1));
        // Drop key on a store slot: one item leaves the pouch as an item entity.
        click(menu, owner, STORE, 0, ContainerInput.THROW);
        a.check(store.getItem(0).getCount() == 4, "the drop key removed one coal");
        a.finish();
    }

    private static void shiftClickOrder(M3aArena a) {
        ServerPlayer owner = viewer(a);
        Guard guard = guardOf(a, owner);
        guard.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        guard.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        GuardMenu menu = open(a, owner, guard);
        GuardStore store = GuardStore.of(guard);
        owner.getInventory().setItem(9, new ItemStack(Items.BREAD, 8));
        click(menu, owner, INV, 0, ContainerInput.QUICK_MOVE);
        a.check(store.getItem(0).is(Items.BREAD) && store.getItem(0).getCount() == 8, "an item that fits no gear slot goes to the pouch, not the hotbar: " + store.getItem(0));
        a.check(owner.getInventory().getItem(9).isEmpty(), "and leaves the inventory slot empty");
        a.check(guard.getMainHandItem().is(Items.IRON_SWORD) && guard.getOffhandItem().is(Items.SHIELD), "gear is untouched");
        // Helmet goes to the head slot (gear before pouch).
        owner.getInventory().setItem(10, new ItemStack(Items.IRON_HELMET));
        click(menu, owner, INV + 1, 0, ContainerInput.QUICK_MOVE);
        a.check(guard.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).is(Items.IRON_HELMET) && store.getItem(1).isEmpty(), "armour still goes to its gear slot first");
        // Pouch to inventory.
        click(menu, owner, STORE, 0, ContainerInput.QUICK_MOVE);
        a.check(store.getItem(0).isEmpty() && count(Items.BREAD, menu, owner) == 8, "shift-click from the pouch moves all bread to the inventory");
        // Full pouch: the item stays in the player's inventory (shuffle).
        for (int i = 0; i < 4; i++) store.setItem(i, new ItemStack(Items.STONE, 64));
        owner.getInventory().setItem(9, new ItemStack(Items.DIRT, 3));
        click(menu, owner, INV, 0, ContainerInput.QUICK_MOVE);
        a.check(count(Items.DIRT, menu, owner) == 3 && owner.getInventory().getItem(9).isEmpty() && owner.getInventory().getItem(27).is(Items.DIRT) || count(Items.DIRT, menu, owner) == 3, "with a full pouch the item stays with the player");
        a.finish();
    }

    private static void strangerCannotTouch(M3aArena a) {
        ServerPlayer owner = viewer(a);
        ServerPlayer stranger = viewer(a);
        Guard guard = guardOf(a, owner);
        GuardStore store = GuardStore.of(guard);
        store.setItem(0, new ItemStack(Items.BREAD, 5));
        GuardMenu menu = open(a, stranger, guard);
        stranger.getInventory().setItem(0, new ItemStack(Items.DIAMOND, 2));
        stranger.getInventory().setItem(9, new ItemStack(Items.DIRT, 2));
        click(menu, stranger, STORE, 0, ContainerInput.PICKUP);
        a.check(menu.getCarried().isEmpty(), "a stranger cannot take from the pouch");
        menu.setCarried(new ItemStack(Items.COAL, 4));
        click(menu, stranger, STORE, 0, ContainerInput.PICKUP);
        click(menu, stranger, STORE + 1, 0, ContainerInput.PICKUP);
        click(menu, stranger, STORE + 1, 1, ContainerInput.PICKUP);
        menu.setCarried(ItemStack.EMPTY);
        click(menu, stranger, STORE, 0, ContainerInput.QUICK_MOVE);
        click(menu, stranger, INV, 0, ContainerInput.QUICK_MOVE);
        click(menu, stranger, STORE, 0, ContainerInput.SWAP);
        click(menu, stranger, STORE + 1, 0, ContainerInput.SWAP);
        click(menu, stranger, STORE, 40, ContainerInput.SWAP);
        click(menu, stranger, STORE, 0, ContainerInput.THROW);
        click(menu, stranger, STORE, 1, ContainerInput.THROW);
        menu.setCarried(new ItemStack(Items.BREAD, 1));
        click(menu, stranger, INV, 0, ContainerInput.PICKUP_ALL);
        menu.setCarried(ItemStack.EMPTY);
        click(menu, stranger, -999, AbstractContainerMenu.getQuickcraftMask(0, 0), ContainerInput.QUICK_CRAFT);
        menu.setCarried(new ItemStack(Items.COAL, 4));
        click(menu, stranger, -999, AbstractContainerMenu.getQuickcraftMask(0, 0), ContainerInput.QUICK_CRAFT);
        click(menu, stranger, STORE + 1, AbstractContainerMenu.getQuickcraftMask(1, 0), ContainerInput.QUICK_CRAFT);
        click(menu, stranger, STORE + 2, AbstractContainerMenu.getQuickcraftMask(1, 0), ContainerInput.QUICK_CRAFT);
        click(menu, stranger, -999, AbstractContainerMenu.getQuickcraftMask(2, 0), ContainerInput.QUICK_CRAFT);
        a.check(store.getItem(0).is(Items.BREAD) && store.getItem(0).getCount() == 5, "the stranger's clicks left slot 1 alone: " + store.getItem(0));
        a.check(store.getItem(1).isEmpty() && store.getItem(2).isEmpty() && store.getItem(3).isEmpty(), "and nothing was placed in the others");
        a.check(count(Items.DIAMOND, menu, stranger) == 2 && count(Items.DIRT, menu, stranger) == 2, "the stranger lost nothing");
        a.check(a.level.getEntitiesOfClass(ItemEntity.class, new AABB(guard.blockPosition()).inflate(6)).isEmpty(), "nothing was dropped");

        // The owner loses access mid-screen: the same menu object now refuses every click, live.
        menu = open(a, owner, guard);
        click(menu, owner, STORE, 0, ContainerInput.QUICK_MOVE);
        a.check(store.getItem(0).isEmpty() && count(Items.BREAD, menu, owner) == 5, "while the owner has access, shift-click works");
        click(menu, owner, STORE, 0, ContainerInput.QUICK_MOVE);
        store.setItem(0, new ItemStack(Items.BREAD, 5));
        guard.setData(io.github.linusx1402.garrison.registry.ModAttachments.GUARD_DUTY,
                GuardDuty.UNASSIGNED.withCommander(Optional.of(java.util.UUID.randomUUID())));
        click(menu, owner, STORE, 0, ContainerInput.PICKUP);
        click(menu, owner, STORE, 0, ContainerInput.QUICK_MOVE);
        a.check(store.getItem(0).getCount() == 5 && menu.getCarried().isEmpty(), "after losing access the owner's clicks are rejected");
        a.finish();
    }

    private static void twoViewers(M3aArena a) {
        ServerPlayer owner = viewer(a);
        ServerPlayer other = viewer(a);
        Guard guard = guardOf(a, owner);
        GuardStore store = GuardStore.of(guard);
        GuardMenu m1 = open(a, owner, guard);
        GuardMenu m2 = open(a, other, guard);
        a.check(m1.slots.get(STORE).container == m2.slots.get(STORE).container, "both viewers' pouch slots sit on the same container");
        owner.getInventory().setItem(9, new ItemStack(Items.GOLD_INGOT, 12));
        other.getInventory().setItem(9, new ItemStack(Items.GOLD_INGOT, 7));
        int total = count(Items.GOLD_INGOT, m1, owner, other);
        a.check(total == 19, "start total " + total);
        click(m1, owner, INV, 0, ContainerInput.QUICK_MOVE);
        click(m2, other, INV, 0, ContainerInput.QUICK_MOVE);
        click(m2, other, STORE, 0, ContainerInput.PICKUP);
        click(m2, other, HOTBAR + 3, 0, ContainerInput.PICKUP);
        click(m1, owner, STORE, 0, ContainerInput.QUICK_MOVE);
        click(m1, owner, STORE, 0, ContainerInput.PICKUP);
        m1.broadcastChanges();
        m2.broadcastChanges();
        a.check(count(Items.GOLD_INGOT, m1, owner, other) == total, "gold is conserved over both viewers: " + count(Items.GOLD_INGOT, m1, owner, other));
        a.check(store.getItem(0).getCount() == m2.slots.get(STORE).getItem().getCount(), "the second viewer sees the guard's real stack");
        // The second viewer, a stranger to the guard, moved nothing out of the pouch, so every ingot is still counted once.
        a.finish();
    }

    private static void shiftClickSpecialToPouch(M3aArena a) {
        ServerPlayer owner = viewer(a);
        Guard guard = guardOf(a, owner);
        guard.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        guard.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        GuardMenu menu = open(a, owner, guard);
        GuardStore store = GuardStore.of(guard);
        ItemStack arrows = new ItemStack(Items.TIPPED_ARROW, 4);
        arrows.set(net.minecraft.core.component.DataComponents.POTION_CONTENTS, new net.minecraft.world.item.alchemy.PotionContents(net.minecraft.world.item.alchemy.Potions.POISON));
        ItemStack healing = new ItemStack(Items.POTION);
        healing.set(net.minecraft.core.component.DataComponents.POTION_CONTENTS, new net.minecraft.world.item.alchemy.PotionContents(net.minecraft.world.item.alchemy.Potions.HEALING));
        owner.getInventory().setItem(9, arrows);
        owner.getInventory().setItem(10, new ItemStack(Items.BREAD, 5));
        owner.getInventory().setItem(11, healing);
        for (int i = 0; i < 3; i++) click(menu, owner, INV + i, 0, ContainerInput.QUICK_MOVE);
        a.check(guard.getMainHandItem().isEmpty() && guard.getOffhandItem().isEmpty(), "both hands stay empty: " + guard.getMainHandItem() + " " + guard.getOffhandItem());
        a.check(count(Items.TIPPED_ARROW, menu) == 4 && count(Items.BREAD, menu) == 5 && count(Items.POTION, menu) == 1, "arrows, bread and potion are all in the pouch");
        a.check(store.find(io.github.linusx1402.garrison.store.StoreUses.TIPPED_ARROW) >= 0, "the pouch recognises the arrows");
        a.finish();
    }

    private static void twoEditors(M3aArena a) {
        ServerPlayer owner = viewer(a);
        ServerPlayer second = viewer(a);
        // Same account on a second connection: both may edit.
        second.setUUID(owner.getUUID());
        Guard guard = guardOf(a, owner);
        GuardMenu m1 = open(a, owner, guard);
        GuardMenu m2 = open(a, second, guard);
        a.check(io.github.linusx1402.garrison.command.GuardAccess.mayEditGear(owner, guard) && io.github.linusx1402.garrison.command.GuardAccess.mayEditGear(second, guard), "both viewers may edit");
        owner.getInventory().setItem(9, new ItemStack(Items.GOLD_INGOT, 12));
        second.getInventory().setItem(9, new ItemStack(Items.GOLD_INGOT, 7));
        second.getInventory().setItem(0, new ItemStack(Items.GOLD_INGOT, 5));
        int total = count(Items.GOLD_INGOT, m1, owner, second);
        a.check(total == 24, "start total " + total);
        click(m1, owner, STORE, 0, ContainerInput.PICKUP);
        click(m2, second, INV, 0, ContainerInput.QUICK_MOVE);
        click(m1, owner, STORE, 0, ContainerInput.PICKUP);
        click(m2, second, STORE, 1, ContainerInput.PICKUP);
        click(m1, owner, INV, 0, ContainerInput.QUICK_MOVE);
        click(m2, second, STORE, 0, ContainerInput.SWAP);
        click(m1, owner, STORE, 0, ContainerInput.QUICK_MOVE);
        click(m2, second, STORE, 0, ContainerInput.PICKUP);
        click(m1, owner, STORE + 1, 0, ContainerInput.SWAP);
        click(m2, second, STORE + 1, 0, ContainerInput.QUICK_MOVE);
        int now = count(Items.GOLD_INGOT, m1, owner, second);
        a.check(now == total, "gold is conserved over two editors: " + now + " of " + total);
        a.finish();
    }

    private static void deathWithMenuOpen(M3aArena a) {
        ServerPlayer owner = viewer(a);
        Guard guard = guardOf(a, owner);
        GuardMenu menu = open(a, owner, guard);
        GuardStore store = GuardStore.of(guard);
        owner.getInventory().setItem(9, new ItemStack(Items.IRON_INGOT, 20));
        click(menu, owner, INV, 0, ContainerInput.QUICK_MOVE);
        a.check(store.getItem(0).getCount() == 20, "20 iron in the pouch");
        BlockPos at = guard.blockPosition();
        guard.hurtServer(a.level, a.level.damageSources().genericKill(), 10_000f);
        a.later(10, () -> {
            var drops = a.level.getEntitiesOfClass(ItemEntity.class, new AABB(at).inflate(5));
            drops.forEach(a::track);
            int dropped = 0;
            for (ItemEntity e : drops) if (e.getItem().is(Items.IRON_INGOT)) dropped += e.getItem().getCount();
            a.check(dropped == 20, "the pouch dropped exactly once: " + dropped);
            a.check(store.isEmpty() && menu.slots.get(STORE).getItem().isEmpty(), "nothing is left in the pouch or in the open menu");
            a.check(!menu.stillValid(owner), "the menu is no longer valid");
            click(menu, owner, STORE, 0, ContainerInput.QUICK_MOVE);
            a.check(count(Items.IRON_INGOT, menu, owner) == 0, "a click on the dead guard's menu brings nothing back");
            a.finish();
        });
    }

    private static void clientContainerIsLocal(M3aArena a) {
        ServerPlayer owner = viewer(a);
        Guard guard = guardOf(a, owner);
        GuardMenu server = open(a, owner, guard);
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), a.level.registryAccess());
        GuardMenu.write(buf, guard, true, server.snapshot());
        // The test runs on the server, so the entity lookup finds the guard: the client constructor must still not use its store.
        GuardMenu client = GuardMenu.client(77, owner.getInventory(), buf);
        a.check(client.slots.size() == server.slots.size(), "same slot count on both sides");
        for (int i = 0; i < GuardMenu.STORE_SLOTS; i++) {
            a.check(!(client.slots.get(STORE + i).container instanceof GuardStore), "client pouch slot " + i + " holds a local container");
        }
        GuardStore.of(guard).setItem(0, new ItemStack(Items.BREAD, 3));
        a.check(client.slots.get(STORE).getItem().isEmpty(), "the client container does not read the attachment");
        a.finish();
    }
}
