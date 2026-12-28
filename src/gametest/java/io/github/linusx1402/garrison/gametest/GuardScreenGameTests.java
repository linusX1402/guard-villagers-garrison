package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.menu.GuardMenu;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.network.GarrisonNetwork;
import io.github.linusx1402.garrison.network.GuardScreens;
import io.github.linusx1402.garrison.registry.ModAttachments;
import io.github.linusx1402.garrison.registry.ModItems;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import tallestegg.guardvillagers.GuardEntityType;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * The guard screen's menu (C1): everyone in reach opens it, but only {@code GuardAccess.mayEditGear} edits gear, decided on
 * the server for every click path; the base mod's inventory never opens and never overwrites the owner. Written against
 * the real server: these need {@code ./gradlew runGameTestServer} (the narrow compile checks do not run them).
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID, value = Dist.DEDICATED_SERVER)
public final class GuardScreenGameTests {
    private static final int HEAD = 0, MAINHAND = 4, OFFHAND = 5, INVENTORY_FIRST = 10;

    private GuardScreenGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "guard_screen_stranger_read_only", GuardScreenGameTests::strangerReadOnly);
        register(event, "guard_screen_owner_edits_personal", GuardScreenGameTests::ownerEdits);
        register(event, "guard_screen_plain_interact_keeps_owner", GuardScreenGameTests::interactKeepsOwner);
        register(event, "guard_screen_settlement_guard_access", GuardScreenGameTests::settlementAccess);
        register(event, "guard_screen_trusted_cannot_edit_personal", GuardScreenGameTests::trustedPersonal);
        register(event, "guard_screen_partial_take_survives_reload", GuardScreenGameTests::partialTakeReload);
        register(event, "guard_screen_hand_stacks", GuardScreenGameTests::handStacks);
        register(event, "guard_screen_viewer_holds_guard", GuardScreenGameTests::viewerHolds);
        register(event, "guard_screen_edit_flag_is_live", GuardScreenGameTests::editFlagLive);
        register(event, "guard_screen_leash_gestures", GuardScreenGameTests::leashGestures);
        register(event, "guard_screen_mount_click", GuardScreenGameTests::mountClick);
        register(event, "guard_screen_join_clears_interacting", GuardScreenGameTests::joinClearsInteracting);
    }

    private static void register(RegisterGameTestsEvent event, String name, Consumer<GameTestHelper> body) {
        Identifier id = Identifier.fromNamespaceAndPath(GarrisonMod.MOD_ID, name);
        var env = event.registerEnvironment(id);
        event.registerTest(id, new GarrisonGameTests.LambdaTest(
                new TestData<>(env, Identifier.withDefaultNamespace("empty"), 60, 1, true), body));
    }

    // ---- fixtures -------------------------------------------------------------------------------------------

    private static GarrisonData data(GameTestHelper helper) {
        return GarrisonData.get(helper.getLevel().getServer());
    }

    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 1, 1.5));
        player.setPos(at.x, at.y, at.z);
        // A mock player never negotiated the open-screen channel; the listener makes the screen open server-side only.
        GarrisonNetwork.intercept(player.getUUID(), payload -> {});
        return player;
    }

    private static Guard guard(GameTestHelper helper, GuardDuty duty) {
        Guard guard = helper.spawn(GuardEntityType.GUARD.get(), new BlockPos(2, 1, 2));
        guard.setData(ModAttachments.GUARD_DUTY, duty);
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        guard.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        return guard;
    }

    private static GuardDuty ownedBy(ServerPlayer player) {
        return GuardDuty.UNASSIGNED.withCommander(Optional.of(player.getUUID()));
    }

    private static Settlement settlement(GameTestHelper helper) {
        return data(helper).registerSettlement(SettlementKind.BOARD, helper.getLevel().dimension(), helper.absolutePos(new BlockPos(0, 1, 0)), 1);
    }

    private static GuardDuty memberOf(GuardDuty duty, Settlement settlement) {
        return duty.withMembership(Membership.NONE.joined(settlement.id(), 1L));
    }

    private static GuardMenu menuOf(GameTestHelper helper, ServerPlayer player, Guard guard) {
        GuardScreens.open(player, guard);
        helper.assertTrue(player.containerMenu instanceof GuardMenu, "the guard screen opens for " + player.getName().getString());
        return (GuardMenu) player.containerMenu;
    }

    private static void click(GuardMenu menu, ServerPlayer player, int slot, int button, ContainerInput input) {
        menu.clicked(slot, button, input, player);
    }

    // ---- tests ----------------------------------------------------------------------------------------------

    /** A stranger on a village guard: every click path leaves the gear and the stranger's hands alone. */
    private static void strangerReadOnly(GameTestHelper helper) {
        Settlement settlement = settlement(helper);
        Guard guard = guard(helper, memberOf(GuardDuty.UNASSIGNED, settlement));
        ServerPlayer stranger = player(helper);
        GuardMenu menu = menuOf(helper, stranger, guard);
        ItemStack sword = guard.getItemBySlot(EquipmentSlot.MAINHAND).copy();
        ItemStack shield = guard.getItemBySlot(EquipmentSlot.OFFHAND).copy();

        // Pick up with an empty cursor, place with a full one, shift-click, hotbar swap, offhand swap, drop key, double-click collect, drag.
        click(menu, stranger, MAINHAND, 0, ContainerInput.PICKUP);
        helper.assertTrue(menu.getCarried().isEmpty(), "a stranger cannot pick up the guard's weapon");
        menu.setCarried(new ItemStack(Items.DIAMOND_SWORD));
        click(menu, stranger, MAINHAND, 0, ContainerInput.PICKUP);
        click(menu, stranger, OFFHAND, 1, ContainerInput.PICKUP);
        click(menu, stranger, HEAD, 0, ContainerInput.PICKUP);
        menu.setCarried(ItemStack.EMPTY);
        click(menu, stranger, MAINHAND, 0, ContainerInput.QUICK_MOVE);
        stranger.getInventory().setItem(0, new ItemStack(Items.DIAMOND_HELMET));
        click(menu, stranger, MAINHAND, 0, ContainerInput.SWAP);
        click(menu, stranger, HEAD, 0, ContainerInput.SWAP);
        click(menu, stranger, OFFHAND, 40, ContainerInput.SWAP);
        click(menu, stranger, MAINHAND, 0, ContainerInput.THROW);
        click(menu, stranger, MAINHAND, 1, ContainerInput.THROW);
        menu.setCarried(new ItemStack(Items.IRON_SWORD));
        click(menu, stranger, MAINHAND, 0, ContainerInput.PICKUP_ALL);
        menu.setCarried(ItemStack.EMPTY);
        // Shift-clicking the stranger's own helmet must not slip it into a gear slot either.
        click(menu, stranger, INVENTORY_FIRST + 27, 0, ContainerInput.QUICK_MOVE);

        helper.assertTrue(ItemStack.matches(guard.getItemBySlot(EquipmentSlot.MAINHAND), sword), "main hand unchanged");
        helper.assertTrue(ItemStack.matches(guard.getItemBySlot(EquipmentSlot.OFFHAND), shield), "off hand unchanged");
        helper.assertTrue(guard.getItemBySlot(EquipmentSlot.HEAD).isEmpty(), "no helmet slipped on");
        helper.assertTrue(menu.getCarried().isEmpty(), "nothing is left on the cursor");
        helper.succeed();
    }

    /** The owner of a personal guard swaps the main hand through the cursor; the guard's real equipment changes. */
    private static void ownerEdits(GameTestHelper helper) {
        ServerPlayer owner = player(helper);
        Guard guard = guard(helper, ownedBy(owner));
        GuardMenu menu = menuOf(helper, owner, guard);
        menu.setCarried(new ItemStack(Items.DIAMOND_SWORD));
        click(menu, owner, MAINHAND, 0, ContainerInput.PICKUP);
        helper.assertTrue(guard.getItemBySlot(EquipmentSlot.MAINHAND).is(Items.DIAMOND_SWORD), "the owner's sword is in the guard's hand");
        helper.assertTrue(menu.getCarried().is(Items.IRON_SWORD), "the old weapon is on the owner's cursor");
        // A chestplate does not fit the helmet slot.
        menu.setCarried(new ItemStack(Items.DIAMOND_CHESTPLATE));
        click(menu, owner, HEAD, 0, ContainerInput.PICKUP);
        helper.assertTrue(guard.getItemBySlot(EquipmentSlot.HEAD).isEmpty(), "a chestplate is refused by the helmet slot");
        helper.succeed();
    }

    /** A plain right-click through the base mod's own mobInteract must not change the owner (the openGui overwrite). */
    private static void interactKeepsOwner(GameTestHelper helper) {
        ServerPlayer owner = player(helper);
        ServerPlayer other = player(helper);
        Guard guard = guard(helper, ownedBy(owner));
        UUID before = guard.getOwnerId();
        // mobInteract only reaches openGui with reputation or Hero of the Village, so call the injected method itself.
        guard.openGui(other);
        guard.interact(other, InteractionHand.MAIN_HAND, other.position());
        helper.assertTrue(java.util.Objects.equals(before, guard.getOwnerId()), "the base owner id is unchanged by a stranger's right-click");
        helper.assertTrue(guard.getData(ModAttachments.GUARD_DUTY).owner().equals(Optional.of(owner.getUUID())), "the stored owner is unchanged");
        helper.assertFalse(other.containerMenu instanceof tallestegg.guardvillagers.common.entities.GuardContainer, "the base inventory never opens");
        helper.succeed();
    }

    /** Settlement guard: the settlement owner, a whitelisted player and the guard's own player edit it; a stranger does not. */
    private static void settlementAccess(GameTestHelper helper) {
        Settlement settlement = settlement(helper);
        ServerPlayer guardOwner = player(helper);
        ServerPlayer territoryOwner = player(helper);
        ServerPlayer friend = player(helper);
        ServerPlayer stranger = player(helper);
        data(helper).setAccess(settlement.id(), io.github.linusx1402.garrison.model.SettlementAccess.NONE.withOwner(Optional.of(territoryOwner.getUUID())).withWhitelisted(friend.getUUID()));
        data(helper).putTerritory(Territory.create(UUID.randomUUID(), "T", settlement.id()));
        Guard guard = guard(helper, memberOf(ownedBy(guardOwner), settlement));

        for (ServerPlayer editor : new ServerPlayer[] {territoryOwner, friend, guardOwner}) {
            guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
            GuardMenu menu = menuOf(helper, editor, guard);
            menu.setCarried(new ItemStack(Items.DIAMOND_SWORD));
            click(menu, editor, MAINHAND, 0, ContainerInput.PICKUP);
            helper.assertTrue(guard.getItemBySlot(EquipmentSlot.MAINHAND).is(Items.DIAMOND_SWORD), editor.getName().getString() + " may edit a settlement guard");
            menu.setCarried(ItemStack.EMPTY);
        }
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        GuardMenu menu = menuOf(helper, stranger, guard);
        menu.setCarried(new ItemStack(Items.DIAMOND_SWORD));
        click(menu, stranger, MAINHAND, 0, ContainerInput.PICKUP);
        helper.assertTrue(guard.getItemBySlot(EquipmentSlot.MAINHAND).is(Items.IRON_SWORD), "a stranger may not edit a settlement guard");
        helper.succeed();
    }

    /** Trust gives gear access to a personal guard too; it ends with the trust. */
    private static void trustedPersonal(GameTestHelper helper) {
        ServerPlayer owner = player(helper);
        ServerPlayer friend = player(helper);
        data(helper).updateStanding(owner.getUUID(), s -> s.withTrusted(friend.getUUID(), true));
        Guard guard = guard(helper, ownedBy(owner));
        GuardMenu menu = menuOf(helper, friend, guard);
        menu.setCarried(new ItemStack(Items.DIAMOND_SWORD));
        click(menu, friend, MAINHAND, 0, ContainerInput.PICKUP);
        helper.assertTrue(guard.getItemBySlot(EquipmentSlot.MAINHAND).is(Items.DIAMOND_SWORD), "a trusted friend changes a personal guard's gear");
        data(helper).updateStanding(owner.getUUID(), s -> s.withTrusted(friend.getUUID(), false));
        menu.setCarried(new ItemStack(Items.STONE_SWORD));
        click(menu, friend, MAINHAND, 0, ContainerInput.PICKUP);
        helper.assertTrue(guard.getItemBySlot(EquipmentSlot.MAINHAND).is(Items.DIAMOND_SWORD), "not any more once the trust is gone, even in an open menu");
        helper.succeed();
    }

    // ---- S5 review fixes (M1, S1, S2, S3, S4, N2) ---------------------------------------------------------------

    /** Saves and loads a guard into a fresh instance (not added to the world), as a chunk unload and reload does. */
    private static Guard roundTrip(GameTestHelper helper, Guard source) {
        var access = helper.getLevel().registryAccess();
        var out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, access);
        source.saveWithoutId(out);
        Guard loaded = GuardEntityType.GUARD.get().create(helper.getLevel(), EntitySpawnReason.LOAD);
        loaded.load(TagValueInput.create(ProblemReporter.DISCARDING, access, out.buildResult()));
        return loaded;
    }

    private static int offhandCount(Guard guard) {
        int equipment = guard.getItemBySlot(EquipmentSlot.OFFHAND).getCount();
        int inventory = guard.guardInventory.getItem(Guard.slotToInventoryIndex(EquipmentSlot.OFFHAND)).getCount();
        return equipment == inventory ? equipment : -1;
    }

    /** M1: taking half of the off-hand stack must survive save and load; so must merging items back in. */
    private static void partialTakeReload(GameTestHelper helper) {
        ServerPlayer owner = player(helper);
        Guard original = guard(helper, ownedBy(owner));
        original.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.BREAD, 8));
        Guard guard = roundTrip(helper, original);
        helper.assertTrue(offhandCount(guard) == 8, "the loaded guard holds 8 bread in both copies");

        GuardMenu menu = menuOf(helper, owner, guard);
        click(menu, owner, OFFHAND, 1, ContainerInput.PICKUP);
        helper.assertTrue(menu.getCarried().getCount() == 4 && offhandCount(guard) == 4, "a right-click takes half: 4 on the cursor, 4 left");
        Guard reloaded = roundTrip(helper, guard);
        helper.assertTrue(offhandCount(reloaded) == 4, "after save and load the guard still has 4 bread, not 8 (got " + offhandCount(reloaded) + ")");

        // Merge the cursor's 4 back into the slot's stack.
        click(menu, owner, OFFHAND, 0, ContainerInput.PICKUP);
        helper.assertTrue(menu.getCarried().isEmpty() && offhandCount(guard) == 8, "the cursor merges back into the stack");
        helper.assertTrue(offhandCount(roundTrip(helper, guard)) == 8, "the merged 8 survive save and load");

        // The drop key takes one.
        click(menu, owner, OFFHAND, 0, ContainerInput.THROW);
        helper.assertTrue(offhandCount(guard) == 7 && offhandCount(roundTrip(helper, guard)) == 7, "dropping one leaves 7 after a reload");
        helper.succeed();
    }

    /** S1: hand slots take a stack, armour slots still one item. */
    private static void handStacks(GameTestHelper helper) {
        ServerPlayer owner = player(helper);
        Guard guard = guard(helper, ownedBy(owner));
        guard.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        GuardMenu menu = menuOf(helper, owner, guard);
        menu.setCarried(new ItemStack(Items.BREAD, 16));
        click(menu, owner, OFFHAND, 0, ContainerInput.PICKUP);
        helper.assertTrue(guard.getItemBySlot(EquipmentSlot.OFFHAND).getCount() == 16, "16 bread go into the off hand");
        menu.setCarried(new ItemStack(Items.BREAD, 4));
        click(menu, owner, OFFHAND, 0, ContainerInput.PICKUP);
        helper.assertTrue(guard.getItemBySlot(EquipmentSlot.OFFHAND).getCount() == 20, "a stack is topped up");
        helper.assertTrue(menu.slots.get(HEAD).getMaxStackSize() == 1, "armour slots keep a maximum of 1");
        helper.succeed();
    }

    private static Goal holdGoal(Guard guard) {
        return guard.goalSelector.getAvailableGoals().stream().map(g -> g.getGoal())
                .filter(g -> g.getClass().getSimpleName().equals("ViewerHoldGoal")).findFirst().orElse(null);
    }

    /** S2: the guard stays put for an owner with the screen open, not for a stranger, and not once it has a target. */
    private static void viewerHolds(GameTestHelper helper) {
        ServerPlayer owner = player(helper);
        ServerPlayer stranger = player(helper);
        Guard guard = guard(helper, ownedBy(owner));
        Goal hold = holdGoal(guard);
        helper.assertTrue(hold != null, "the hold goal is registered");
        helper.assertFalse(hold.canUse(), "nobody is looking: no hold");
        menuOf(helper, stranger, guard);
        helper.assertFalse(hold.canUse(), "a read-only stranger does not hold the guard");
        stranger.closeContainer();
        menuOf(helper, owner, guard);
        helper.assertTrue(hold.canUse(), "the owner's open screen holds the guard");
        helper.assertTrue(hold.getFlags().contains(Goal.Flag.MOVE) && hold.getFlags().contains(Goal.Flag.LOOK), "it claims MOVE and LOOK");
        Zombie zombie = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(4, 1, 4));
        zombie.setNoAi(true);
        zombie.setPersistenceRequired();
        guard.setTarget(zombie);
        helper.assertTrue(guard.getTarget() == zombie, "the guard has a target");
        helper.assertFalse(hold.canUse() || hold.canContinueToUse(), "with a target the hold ends at once");
        guard.setTarget(null);
        helper.assertTrue(hold.canUse(), "and resumes without one");
        owner.closeContainer();
        helper.assertFalse(hold.canUse(), "closing the screen releases the guard");
        helper.succeed();
    }

    /** S4: the synced edit flag follows the server's live decision, e.g. after a recruit. */
    private static void editFlagLive(GameTestHelper helper) {
        ServerPlayer player = player(helper);
        Guard guard = guard(helper, GuardDuty.UNASSIGNED);
        GuardMenu menu = menuOf(helper, player, guard);
        helper.assertFalse(menu.syncedEditable(), "a stray is read-only at first");
        guard.setData(ModAttachments.GUARD_DUTY, ownedBy(player));
        helper.assertTrue(menu.stillValid(player), "the screen stays open");
        helper.assertTrue(menu.syncedEditable(), "after the recruit the synced flag turns on");
        menu.setCarried(new ItemStack(Items.DIAMOND_SWORD));
        click(menu, player, MAINHAND, 0, ContainerInput.PICKUP);
        helper.assertTrue(guard.getItemBySlot(EquipmentSlot.MAINHAND).is(Items.DIAMOND_SWORD), "and the click works");
        helper.succeed();
    }

    private static boolean consumed(ServerPlayer player, Entity target) {
        var event = new PlayerInteractEvent.EntityInteract(player, InteractionHand.MAIN_HAND, target, Vec3.ZERO);
        NeoForge.EVENT_BUS.post(event);
        return event.isCanceled();
    }

    /** S3: the holder's click and shears on a leashed guard pass through; a stranger's click still opens the screen. */
    private static void leashGestures(GameTestHelper helper) {
        ServerPlayer holder = player(helper);
        ServerPlayer other = player(helper);
        Guard guard = guard(helper, ownedBy(holder));
        guard.setLeashedTo(holder, true);
        holder.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        helper.assertFalse(consumed(holder, guard), "the leash holder's empty hand passes through (vanilla unleashes)");
        other.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHEARS));
        helper.assertFalse(consumed(other, guard), "shears on a leashed guard pass through (vanilla cuts the lead)");
        other.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        helper.assertTrue(consumed(other, guard), "someone else's empty hand opens the screen");
        guard.dropLeash();
        other.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHEARS));
        helper.assertTrue(consumed(other, guard), "shears on an unleashed guard open the screen");
        helper.succeed();
    }

    /** The horse a guard rides counts as that guard: screen, scroll selection, lead passthrough; a free horse stays vanilla. */
    private static void mountClick(GameTestHelper helper) {
        ServerPlayer owner = player(helper);
        Guard guard = guard(helper, ownedBy(owner));
        var horse = helper.spawn(EntityTypes.HORSE, new BlockPos(2, 1, 2));
        var free = helper.spawn(EntityTypes.HORSE, new BlockPos(3, 1, 2));
        horse.setNoAi(true);
        free.setNoAi(true);
        guard.startRiding(horse, true, true);

        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        helper.assertFalse(consumed(owner, free), "a horse without a guard keeps the vanilla click");
        helper.assertFalse(owner.containerMenu instanceof GuardMenu, "and opens no guard screen");
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.LEAD));
        helper.assertFalse(consumed(owner, horse), "a lead passes through to the horse");
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.NAME_TAG));
        helper.assertFalse(consumed(owner, horse), "a name tag passes through to the horse");
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.HORSE_SPAWN_EGG));
        helper.assertFalse(consumed(owner, horse), "a spawn egg passes through to the horse");
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.ORDERS_SCROLL.get()));
        helper.assertTrue(consumed(owner, horse), "with the scroll the click selects and is consumed");
        helper.assertFalse(owner.containerMenu instanceof GuardMenu, "selecting opens no screen");
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        helper.assertTrue(consumed(owner, horse), "the click on the ridden horse is consumed");
        helper.assertTrue(owner.containerMenu instanceof GuardMenu, "and opens the rider's guard screen");
        helper.assertFalse(owner.isPassenger(), "the player does not mount the horse");
        helper.succeed();
    }

    /** N2: a saved Interacting=true is cleared when the guard joins a level. */
    private static void joinClearsInteracting(GameTestHelper helper) {
        Guard guard = GuardEntityType.GUARD.get().create(helper.getLevel(), EntitySpawnReason.COMMAND);
        Vec3 at = helper.absoluteVec(new Vec3(2.5, 1, 2.5));
        guard.setPos(at.x, at.y, at.z);
        guard.interacting = true;
        helper.getLevel().addFreshEntity(guard);
        helper.assertFalse(guard.interacting, "joining the level clears a stale interacting flag");
        guard.discard();
        helper.succeed();
    }
}
