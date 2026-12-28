package io.github.linusx1402.garrison.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.network.OrdersSync;
import io.github.linusx1402.garrison.reputation.GarrisonCommand;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.jetbrains.annotations.Nullable;

/**
 * {@code /garrison settlement list} and {@code /garrison settlement dissolve [<position>] [confirm]}: operators see
 * every settlement and dissolve one, whoever owns it. Dissolving cannot be undone, so it first prints what will
 * happen and a clickable command with {@code confirm}; only that one dissolves. The settlement is the one nearest to
 * the position (default: the source's own), in the source's dimension ({@code /execute in} reaches the others), and
 * the position must lie within the settlement radius, as for {@code /garrison territory delete}.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class SettlementCommand {
    private static final String KEY = "commands.guardvillagersgarrison.settlement.";
    private static final DynamicCommandExceptionType NO_SETTLEMENT = new DynamicCommandExceptionType(
            dimension -> Component.translatable(KEY + "no_settlement", dimension));
    private static final DynamicCommandExceptionType NOT_NEAR = new DynamicCommandExceptionType(
            radius -> Component.translatable(KEY + "not_near", radius));

    private static final SuggestionProvider<CommandSourceStack> SETTLEMENTS = SuggestionProviders.serverOnly((server, context, builder) -> {
        var source = context.getSource();
        Level level = source.level();
        String input = builder.getInput();
        // Behind /execute the command may run somewhere else; offer nothing rather than another place's centres.
        if (level == null || !input.startsWith("garrison ", input.startsWith("/") ? 1 : 0)) return builder.buildFuture();
        BlockPos here = BlockPos.containing(source.position());
        GarrisonData.get(server).settlements().stream()
                .filter(s -> s.dimension().equals(level.dimension()))
                .sorted(Comparator.comparingDouble(s -> s.horizontalDistance(here)))
                .map(s -> coordinates(s.center()))
                .filter(text -> text.startsWith(builder.getRemaining()))
                .forEach(builder::suggest);
        return builder.buildFuture();
    });

    private SettlementCommand() {}

    @SubscribeEvent
    static void onRegisterCommands(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(GarrisonCommand.root()
                .then(Commands.literal("settlement")
                        .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                        .then(Commands.literal("list").executes(c -> list(c.getSource())))
                        .then(Commands.literal("owner")
                                .then(Commands.literal("set")
                                        .then(Commands.argument("player", EntityArgument.player())
                                                .executes(c -> setOwner(c.getSource(), here(c), EntityArgument.getPlayer(c, "player")))
                                                .then(Commands.argument("settlement", BlockPosArgument.blockPos())
                                                        .suggests(SETTLEMENTS)
                                                        .executes(c -> setOwner(c.getSource(), BlockPosArgument.getBlockPos(c, "settlement"),
                                                                EntityArgument.getPlayer(c, "player"))))))
                                .then(Commands.literal("clear")
                                        .executes(c -> setOwner(c.getSource(), here(c), null))
                                        .then(Commands.argument("settlement", BlockPosArgument.blockPos())
                                                .suggests(SETTLEMENTS)
                                                .executes(c -> setOwner(c.getSource(), BlockPosArgument.getBlockPos(c, "settlement"), null)))))
                        .then(Commands.literal("dissolve")
                                .executes(c -> dissolve(c.getSource(), here(c), false))
                                .then(Commands.argument("settlement", BlockPosArgument.blockPos())
                                        .suggests(SETTLEMENTS)
                                        .executes(c -> dissolve(c.getSource(), BlockPosArgument.getBlockPos(c, "settlement"), false))
                                        .then(Commands.literal("confirm")
                                                .executes(c -> dissolve(c.getSource(), BlockPosArgument.getBlockPos(c, "settlement"), true)))))));
    }

    private static int list(CommandSourceStack source) {
        GarrisonData data = GarrisonData.get(source.getServer());
        List<Settlement> all = data.settlements().stream()
                .sorted(Comparator.comparing((Settlement s) -> s.dimension().identifier().toString()).thenComparing(s -> data.name(s.id())))
                .toList();
        if (all.isEmpty()) {
            source.sendSuccess(() -> Component.translatable(KEY + "list.empty"), false);
            return 0;
        }
        source.sendSuccess(() -> Component.translatable(KEY + "list.header", all.size()), false);
        for (Settlement s : all) {
            String command = command(s, false);
            Component hint = Component.literal(command).withStyle(st -> st.withUnderlined(true).withClickEvent(new ClickEvent.SuggestCommand(command)));
            source.sendSuccess(() -> Component.translatable(KEY + "list.entry", shown(data.name(s.id())), s.kind().getSerializedName(),
                    s.dimension().identifier().toString(), s.center().getX(), s.center().getY(), s.center().getZ(),
                    data.territoriesOf(s.id()).size(), hint, ownerText(data, s.id())), false);
        }
        return all.size();
    }

    private static int dissolve(CommandSourceStack source, BlockPos near, boolean confirmed) throws CommandSyntaxException {
        GarrisonData data = GarrisonData.get(source.getServer());
        Settlement settlement = resolve(source, data, near);
        String name = shown(data.name(settlement.id()));
        if (!confirmed) {
            String command = command(settlement, true);
            Component click = Component.literal(command).withStyle(st -> st.withUnderlined(true).withClickEvent(new ClickEvent.SuggestCommand(command)));
            source.sendSuccess(() -> Component.translatable(KEY + "dissolve.preview", name, settlement.center().getX(), settlement.center().getY(),
                    settlement.center().getZ(), data.territoriesOf(settlement.id()).size(), click), false);
            return 0;
        }
        SettlementService.Dissolved done = SettlementService.dissolve(source.getServer(), settlement);
        source.sendSuccess(() -> Component.translatable(KEY + "dissolve.done", name, done.territories(), done.returned(), done.strays()), true);
        return 1;
    }

    /** The settlement nearest to {@code near} in the source's dimension; {@code near} must lie within its radius. */
    private static Settlement resolve(CommandSourceStack source, GarrisonData data, BlockPos near) throws CommandSyntaxException {
        Optional<Settlement> found = data.settlementAt(source.getLevel().dimension(), near, Integer.MAX_VALUE);
        if (found.isEmpty()) throw NO_SETTLEMENT.create(source.getLevel().dimension().identifier().toString());
        Settlement settlement = found.get();
        int radius = GarrisonConfig.SETTLEMENT_RADIUS.get();
        if (settlement.horizontalDistance(near) > radius) throw NOT_NEAR.create(radius);
        return settlement;
    }

    /**
     * {@code owner set} / {@code owner clear} ({@code newOwner} null): bypasses rank and the owned-settlement limit. The new
     * owner leaves both lists and the rest stays; clearing empties both lists. Open desks get a fresh view.
     */
    private static int setOwner(CommandSourceStack source, BlockPos near, @Nullable ServerPlayer newOwner) throws CommandSyntaxException {
        GarrisonData data = GarrisonData.get(source.getServer());
        Settlement settlement = resolve(source, data, near);
        var current = data.access(settlement.id());
        var next = current.withOwner(Optional.ofNullable(newOwner).map(ServerPlayer::getUUID));
        String name = shown(data.name(settlement.id()));
        if (next.equals(current)) {
            source.sendSuccess(() -> Component.translatable(KEY + "owner.unchanged", name), false);
            return 0;
        }
        data.setAccess(settlement.id(), next);
        OrdersSync.pushViews(source.getServer(), settlement.id(), -1, null);
        if (newOwner == null) {
            source.sendSuccess(() -> Component.translatable(KEY + "owner.clear", name), true);
        } else {
            source.sendSuccess(() -> Component.translatable(KEY + "owner.set", newOwner.getGameProfile().name(), name), true);
        }
        return 1;
    }

    private static Component ownerText(GarrisonData data, UUID settlement) {
        return data.access(settlement).owner().<Component>map(id -> {
            String known = data.standing(id).lastKnownName();
            return Component.literal(known.isEmpty() ? id.toString() : known);
        }).orElseGet(() -> Component.translatable(KEY + "owner.none"));
    }

    private static BlockPos here(CommandContext<CommandSourceStack> context) {
        return BlockPos.containing(context.getSource().getPosition());
    }

    private static String command(Settlement settlement, boolean confirm) {
        return "/garrison settlement dissolve " + coordinates(settlement.center()) + (confirm ? " confirm" : "");
    }

    private static String coordinates(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    /** A settlement name as it appears in output: no hidden characters, in quotes that it cannot close. */
    private static String shown(String name) {
        return '"' + io.github.linusx1402.garrison.model.Names.clean(name).replace("\\", "\\\\").replace("\"", "\\\"") + '"';
    }
}
