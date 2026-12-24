package io.github.linusx1402.garrison.command;

import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.network.GarrisonNetwork;
import io.github.linusx1402.garrison.rules.MoveRules;
import io.github.linusx1402.garrison.rules.SettlementCaps;
import io.github.linusx1402.garrison.settlement.Caps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.jetbrains.annotations.Nullable;
import tallestegg.guardvillagers.GuardVillagerTags;
import tallestegg.guardvillagers.configuration.GuardConfig;

/**
 * Converting a villager into a guard (spec Phase 3, "Personal guards and strays"): the base mod converts on sneak +
 * right-click of an adult villager with an item in {@code guardvillagers:convertible_guard_items} and then uses the item up. This
 * listener runs before the base handler (HIGH priority) and cancels the gesture while the player has less than
 * {@code convertMinReputation} reputation or no free personal slot, so the base handler never runs: no conversion and the
 * sword is kept. Creative players are checked too. A converted guard becomes the player's personal guard
 * ({@code HandlerEventsMixin.garrison$recordRecruiter}).
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class ConversionGate {
    private ConversionGate() {}

    @SubscribeEvent(priority = EventPriority.HIGH)
    static void onInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || !(event.getEntity() instanceof ServerPlayer player)) return;
        if (!(event.getTarget() instanceof Villager villager) || !wouldConvert(player, villager)) return;
        Component refusal = refusal(player);
        if (refusal == null) return;
        // FAIL: nothing happened, and nothing else (the base handler, the item's own use) may act on this click.
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.FAIL);
        GarrisonNetwork.actionBar(player, refusal);
    }

    /**
     * True when the base mod would convert this villager on this click: crouching, the main-hand item in its convert tag,
     * an adult villager with a profession on its list, and the Hero of the Village effect when its config asks for it.
     * Mirrors {@code HandlerEvents.onEntityInteract}, so our message never shows when the base mod would refuse anyway.
     */
    static boolean wouldConvert(Player player, Villager villager) {
        if (!player.isCrouching() || !player.getMainHandItem().is(GuardVillagerTags.GUARD_CONVERT) || villager.isBaby()) return false;
        String profession = villager.getVillagerData().profession().unwrapKey().map(k -> k.identifier().getPath()).orElse("");
        if (!GuardConfig.COMMON.convertibleProfessions.get().contains(profession)) return false;
        return !GuardConfig.COMMON.ConvertVillagerIfHaveHOTV.get() || player.hasEffect(MobEffects.HERO_OF_THE_VILLAGE);
    }

    /** Why this player may not convert a villager now, or null when they may. */
    public static @Nullable Component refusal(ServerPlayer player) {
        GarrisonData data = GarrisonData.get(player.level().getServer());
        double reputation = data.standing(player.getUUID()).reputation();
        double needed = GarrisonConfig.CONVERT_MIN_REPUTATION.get();
        int personal = Caps.personal(data, player.getUUID());
        int cap = SettlementCaps.personalCap();
        return switch (MoveRules.convert(reputation, needed, personal, cap)) {
            case OK -> null;
            case NO_REPUTATION -> Component.translatable("message.guardvillagersgarrison.order.convert_reputation",
                    (int) Math.ceil(needed), (int) Math.floor(reputation));
            case NO_SLOT -> Component.translatable("message.guardvillagersgarrison.order.convert_slot", personal, cap);
        };
    }
}
