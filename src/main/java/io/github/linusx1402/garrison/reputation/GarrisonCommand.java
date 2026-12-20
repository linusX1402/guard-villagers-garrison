package io.github.linusx1402.garrison.reputation;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.arguments.DoubleArgument;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.PlayerStanding;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * Operator commands for reputation and the rank. There is deliberately no way to take the rank away.
 * Every subcommand starts from {@link #root()}.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class GarrisonCommand {
    private GarrisonCommand() {}

    @SubscribeEvent
    static void onRegisterCommands(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        LiteralArgumentBuilder<CommandSourceStack> reputation = Commands.literal("reputation")
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .then(Commands.literal("get").then(Commands.argument("player", EntityArgument.player())
                        .executes(c -> get(c.getSource(), EntityArgument.getPlayer(c, "player")))))
                .then(Commands.literal("set").then(Commands.argument("player", EntityArgument.player())
                        .then(Commands.argument("value", DoubleArgument.doubleArg(-100000, 100000))
                                .executes(c -> set(c.getSource(), EntityArgument.getPlayer(c, "player"), DoubleArgument.getDouble(c, "value"))))))
                .then(Commands.literal("add").then(Commands.argument("player", EntityArgument.player())
                        .then(Commands.argument("value", DoubleArgument.doubleArg(-100000, 100000))
                                .executes(c -> add(c.getSource(), EntityArgument.getPlayer(c, "player"), DoubleArgument.getDouble(c, "value"))))));

        LiteralArgumentBuilder<CommandSourceStack> commander = Commands.literal("commander")
                .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                .then(Commands.literal("grant").then(Commands.argument("player", EntityArgument.player())
                        .executes(c -> grant(c.getSource(), EntityArgument.getPlayer(c, "player")))));

        dispatcher.register(root().then(reputation).then(commander));
    }

    /**
     * Brigadier merges the registrations but keeps only the first one's requirement, so all of them must use this
     * root. It carries the requirement itself: otherwise every player would see an empty {@code /garrison}.
     */
    public static LiteralArgumentBuilder<CommandSourceStack> root() {
        return Commands.literal("garrison").requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS));
    }

    private static double current(ServerPlayer player) {
        PlayerStanding s = GarrisonData.get(player.level().getServer()).standing(player.getUUID());
        return s.reputation();
    }

    private static int get(CommandSourceStack source, ServerPlayer player) {
        double value = current(player);
        boolean commander = ReputationService.isCommander(player.level().getServer(), player.getUUID());
        source.sendSuccess(() -> Component.translatable(commander ? "garrison.command.reputation.get.commander" : "garrison.command.reputation.get",
                player.getDisplayName(), format(value)), false);
        return (int) Math.round(value);
    }

    private static int set(CommandSourceStack source, ServerPlayer player, double value) {
        ReputationService.setReputation(player, value);
        double now = current(player);
        source.sendSuccess(() -> Component.translatable("garrison.command.reputation.set", player.getDisplayName(), format(now)), true);
        return (int) Math.round(now);
    }

    private static int add(CommandSourceStack source, ServerPlayer player, double value) {
        ReputationService.setReputation(player, current(player) + value);
        double now = current(player);
        source.sendSuccess(() -> Component.translatable("garrison.command.reputation.set", player.getDisplayName(), format(now)), true);
        return (int) Math.round(now);
    }

    private static int grant(CommandSourceStack source, ServerPlayer player) {
        ReputationService.grantCommander(player);
        source.sendSuccess(() -> Component.translatable("garrison.command.commander.grant", player.getDisplayName()), true);
        return 1;
    }

    private static String format(double value) {
        return String.format(java.util.Locale.ROOT, "%.1f", value);
    }
}
