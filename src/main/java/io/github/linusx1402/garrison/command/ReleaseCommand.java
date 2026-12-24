package io.github.linusx1402.garrison.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.reputation.GarrisonCommand;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import tallestegg.guardvillagers.common.entities.Guard;

/**
 * {@code /garrison release <guards>}: operators free guards from their owner by the same rule as the Release card (back to
 * the village they were recruited from while it exists and has room, else strays; no refund). It adds a child to the
 * {@code garrison} root that the reputation commands also use; Brigadier merges the two registrations.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class ReleaseCommand {
    private ReleaseCommand() {}

    @SubscribeEvent
    static void onRegisterCommands(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(GarrisonCommand.root()
                .then(Commands.literal("release")
                        .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                        .then(Commands.argument("guards", EntityArgument.entities())
                                .executes(ReleaseCommand::run))));
    }

    private static int run(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
        int released = 0;
        for (Entity entity : EntityArgument.getEntities(context, "guards")) {
            if (entity instanceof Guard guard && GuardOrders.adminRelease(guard)) released++;
        }
        if (released == 0) {
            context.getSource().sendFailure(Component.translatable("commands.guardvillagersgarrison.release.none"));
            return 0;
        }
        int count = released;
        context.getSource().sendSuccess(() -> Component.translatable("commands.guardvillagersgarrison.release.done", count), true);
        return count;
    }
}
