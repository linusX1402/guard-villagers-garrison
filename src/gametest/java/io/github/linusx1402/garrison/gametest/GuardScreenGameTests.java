package io.github.linusx1402.garrison.gametest;

import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.menu.GuardMenu;
import io.github.linusx1402.garrison.model.GuardDuty;
import io.github.linusx1402.garrison.model.Membership;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.SettlementKind;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.network.GuardScreens;
import io.github.linusx1402.garrison.registry.ModAttachments;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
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
    private static final int HEAD = 0, MAINHAND = 4, OFFHAND = 5, INVENTORY_FIRST = 6;

    private GuardScreenGameTests() {}

    @SubscribeEvent
    static void onRegisterGameTests(RegisterGameTestsEvent event) {
        register(event, "guard_screen_stranger_read_only", GuardScreenGameTests::strangerReadOnly);
        register(event, "guard_screen_owner_edits_personal", GuardScreenGameTests::ownerEdits);
        register(event, "guard_screen_plain_interact_keeps_owner", GuardScreenGameTests::interactKeepsOwner);
        register(event, "guard_screen_settlement_guard_access", GuardScreenGameTests::settlementAccess);
        register(event, "guard_screen_trusted_cannot_edit_personal", GuardScreenGameTests::trustedPersonal);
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
        guard.interact(other, InteractionHand.MAIN_HAND, other.position());
        helper.assertTrue(java.util.Objects.equals(before, guard.getOwnerId()), "the base owner id is unchanged by a stranger's right-click");
        helper.assertTrue(guard.getData(ModAttachments.GUARD_DUTY).owner().equals(Optional.of(owner.getUUID())), "the stored owner is unchanged");
        helper.assertFalse(other.containerMenu instanceof tallestegg.guardvillagers.common.entities.GuardContainer, "the base inventory never opens");
        helper.succeed();
    }

    /** Settlement guard: its territory owner and that owner's trusted friend edit it; a stranger does not. */
    private static void settlementAccess(GameTestHelper helper) {
        Settlement settlement = settlement(helper);
        ServerPlayer guardOwner = player(helper);
        ServerPlayer territoryOwner = player(helper);
        ServerPlayer friend = player(helper);
        ServerPlayer stranger = player(helper);
        data(helper).updateStanding(territoryOwner.getUUID(), s -> s.withTrusted(friend.getUUID(), true));
        data(helper).putTerritory(Territory.create(UUID.randomUUID(), "T", settlement.id(), territoryOwner.getUUID()));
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

    /** Trust gives orders on a personal guard, not gear access. */
    private static void trustedPersonal(GameTestHelper helper) {
        ServerPlayer owner = player(helper);
        ServerPlayer friend = player(helper);
        data(helper).updateStanding(owner.getUUID(), s -> s.withTrusted(friend.getUUID(), true));
        Guard guard = guard(helper, ownedBy(owner));
        GuardMenu menu = menuOf(helper, friend, guard);
        menu.setCarried(new ItemStack(Items.DIAMOND_SWORD));
        click(menu, friend, MAINHAND, 0, ContainerInput.PICKUP);
        helper.assertTrue(guard.getItemBySlot(EquipmentSlot.MAINHAND).is(Items.IRON_SWORD), "a trusted friend cannot change a personal guard's gear");
        helper.succeed();
    }
}
