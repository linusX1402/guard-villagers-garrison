package io.github.linusx1402.garrison.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.Dynamic2CommandExceptionType;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import io.github.linusx1402.garrison.GarrisonConfig;
import io.github.linusx1402.garrison.GarrisonMod;
import io.github.linusx1402.garrison.data.GarrisonData;
import io.github.linusx1402.garrison.model.Names;
import io.github.linusx1402.garrison.model.Settlement;
import io.github.linusx1402.garrison.model.Territory;
import io.github.linusx1402.garrison.network.OrdersSync;
import io.github.linusx1402.garrison.network.SnapshotFactory;
import io.github.linusx1402.garrison.reputation.GarrisonCommand;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.minecraft.commands.CommandPermissionLevels;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * {@code /garrison territory list [pos]} and {@code /garrison territory delete <territory> [pos]}: operators see
 * and delete the territories of a settlement, whoever owns them. The settlement is the one nearest to the
 * position, by default the source's own, in the source's dimension ({@code /execute in} reaches the others).
 * Deleting cannot be undone, so it also needs the position to lie on the land of the settlement or right next to it.
 *
 * <p>Territory names are chosen by players. Output shows them cleaned and in quotes, so that they cannot pass for
 * other parts of the line, and names that look the same count as the same name.
 *
 * <p>Completion only knows where the player stands, not where {@code /execute} will run the command, so behind
 * {@code /execute} it offers nothing rather than the names of another place.
 */
@EventBusSubscriber(modid = GarrisonMod.MOD_ID)
public final class TerritoryCommand {
    private static final String KEY = "commands.guardvillagersgarrison.territory.";
    private static final DynamicCommandExceptionType NO_SETTLEMENT = new DynamicCommandExceptionType(
            dimension -> Component.translatable(KEY + "no_settlement", dimension));
    private static final DynamicCommandExceptionType UNKNOWN = new DynamicCommandExceptionType(
            name -> Component.translatable(KEY + "unknown", name));
    private static final Dynamic2CommandExceptionType AMBIGUOUS = new Dynamic2CommandExceptionType(
            (name, choices) -> Component.translatable(KEY + "ambiguous", name, choices));
    private static final SimpleCommandExceptionType NOT_NEAR = new SimpleCommandExceptionType(
            Component.translatable(KEY + "not_near"));
    private static final SimpleCommandExceptionType GONE = new SimpleCommandExceptionType(
            Component.translatable("message.guardvillagersgarrison.territory.unknown_territory"));

    private static final SuggestionProvider<CommandSourceStack> SETTLEMENTS = SuggestionProviders.serverOnly(
            (server, context, builder) -> suggestSettlements(server, context.getSource(), builder));
    private static final SuggestionProvider<CommandSourceStack> TERRITORIES = SuggestionProviders.serverOnly(
            (server, context, builder) -> suggestTerritories(server, context.getSource(), builder));

    private TerritoryCommand() {}

    @SubscribeEvent
    static void onRegisterCommands(RegisterCommandsEvent event) {
        register(event.getDispatcher());
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(GarrisonCommand.root()
                .then(Commands.literal("territory")
                        .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_GAMEMASTERS))
                        .then(Commands.literal("list")
                                .executes(c -> list(c.getSource(), here(c)))
                                .then(Commands.argument("settlement", BlockPosArgument.blockPos())
                                        .suggests(SETTLEMENTS)
                                        .executes(c -> list(c.getSource(), BlockPosArgument.getBlockPos(c, "settlement")))))
                        .then(Commands.literal("delete")
                                .then(Commands.argument("territory", StringArgument.string())
                                        .suggests(TERRITORIES)
                                        .executes(c -> delete(c, here(c)))
                                        .then(Commands.argument("settlement", BlockPosArgument.blockPos())
                                                .suggests(SETTLEMENTS)
                                                .executes(c -> delete(c, BlockPosArgument.getBlockPos(c, "settlement"))))))));
    }

    // ---- actions --------------------------------------------------------------------------------------------

    private static int list(CommandSourceStack source, BlockPos near) throws CommandSyntaxException {
        GarrisonData data = GarrisonData.get(source.getServer());
        ResourceKey<Level> dimension = source.getLevel().dimension();
        // Reading may address a settlement from anywhere: its own, else the nearest one. Deleting needs the land or its padding.
        Settlement settlement = LandLookup.near(data, dimension, near).or(() -> LandLookup.nearest(data, dimension, near))
                .orElseThrow(() -> NO_SETTLEMENT.create(dimension.identifier().toString()));
        Collection<Territory> territories = data.territoriesOf(settlement.id());
        Component centre = centre(source.getServer(), settlement);
        int count = territories.size();
        source.sendSuccess(() -> Component.translatable(KEY + (count == 0 ? "list.empty" : "list.header"), centre, count), false);
        for (Territory t : territories) {
            String command = command(argument(t, territories), settlement);
            Component hint = fillsChat(command, command);
            source.sendSuccess(() -> Component.translatable(KEY + "list.entry", shown(t.name()), owner(source.getServer(), data, t),
                    t.areas().size(), t.posts().size(), t.routes().stream().mapToInt(r -> r.points().size()).sum(), hint), false);
        }
        return count;
    }

    private static int delete(CommandContext<CommandSourceStack> context, BlockPos near) throws CommandSyntaxException {
        CommandSourceStack source = context.getSource();
        Settlement settlement = settlement(source, near);
        GarrisonData data = GarrisonData.get(source.getServer());
        String text = StringArgument.getString(context, "territory");
        List<Territory> matches = matches(text, data.territoriesOf(settlement.id()));
        if (matches.isEmpty()) throw UNKNOWN.create(shown(text));
        if (matches.size() > 1) throw AMBIGUOUS.create(shown(text), choices(source.getServer(), data, settlement, matches));
        Territory territory = matches.getFirst();
        Component owner = owner(source.getServer(), data, territory);
        if (!TerritoryService.adminDelete(source.getServer(), territory.id())) throw GONE.create();
        OrdersSync.pushViews(source.getServer(), settlement.id(), -1, null);
        OrdersSync.refreshAll(source.getServer());
        source.sendSuccess(() -> Component.translatable(KEY + "deleted", shown(territory.name()), owner, centre(source.getServer(), settlement)), true);
        return 1;
    }

    // ---- addressing a territory -----------------------------------------------------------------------------

    private static String command(String argument, Settlement settlement) {
        return "/garrison territory delete " + argument + " " + coordinates(settlement.center());
    }

    private static Component fillsChat(String text, String command) {
        return Component.literal(text).withStyle(s -> s.withUnderlined(true).withClickEvent(new ClickEvent.SuggestCommand(command)));
    }

    /** One line per territory: its ID, which fills in the command that deletes exactly this one, and its owner. */
    private static Component choices(MinecraftServer server, GarrisonData data, Settlement settlement, List<Territory> territories) {
        MutableComponent lines = Component.empty();
        for (Territory t : territories) {
            String id = t.id().toString();
            lines.append("\n").append(Component.translatable(KEY + "choice", fillsChat(id, command(id, settlement)), owner(server, data, t)));
        }
        return lines;
    }

    /** A player-chosen name as it appears in output: no hidden characters, and quotes that the name cannot close. */
    private static String shown(String name) {
        return '"' + Names.clean(name).replace("\\", "\\\\").replace("\"", "\\\"") + '"';
    }

    /** Every text that stands for this territory, shortest first. Only the last one is always unique. */
    private static List<String> names(Territory t) {
        String id = t.id().toString();
        return List.of(t.name(), t.name() + "#" + id.substring(0, 8), id);
    }

    private static List<Territory> matches(String text, Collection<Territory> territories) {
        String key = Names.key(text);
        return territories.stream().filter(t -> names(t).stream().anyMatch(n -> Names.key(n).equals(key))).toList();
    }

    /** The shortest text that means only this territory, quoted when it needs to be. A name with hidden characters is not offered. */
    private static String argument(Territory territory, Collection<Territory> territories) {
        String text = names(territory).stream()
                .filter(n -> n.equals(Names.clean(n)) && matches(n, territories).size() == 1)
                .findFirst().orElse(territory.id().toString());
        return StringArgumentType.escapeIfRequired(text);
    }

    private static CompletableFuture<Suggestions> suggestTerritories(MinecraftServer server, SuggestionContext source, SuggestionsBuilder builder) {
        Level level = source.level();
        if (level == null || redirected(builder)) return builder.buildFuture();
        GarrisonData data = GarrisonData.get(server);
        Optional<Settlement> settlement = LandLookup.near(data, level.dimension(), BlockPos.containing(source.position()));
        if (settlement.isEmpty()) return builder.buildFuture();
        Collection<Territory> territories = data.territoriesOf(settlement.get().id());
        String typed = unquoted(builder.getRemaining());
        for (Territory t : territories) {
            String argument = argument(t, territories);
            if (unquoted(argument).startsWith(typed) || t.name().toLowerCase(Locale.ROOT).startsWith(typed)) {
                builder.suggest(argument, Component.translatable(KEY + "tooltip", shown(t.name()), owner(server, data, t)));
            }
        }
        return builder.buildFuture();
    }

    /** True when the command is typed behind another one, such as /execute, that may move it somewhere else. */
    private static boolean redirected(SuggestionsBuilder builder) {
        String input = builder.getInput();
        return !input.startsWith("garrison ", input.startsWith("/") ? 1 : 0);
    }

    /** So that a name matches whether or not the opening quote was typed. */
    private static String unquoted(String text) {
        return (text.startsWith("\"") ? text.substring(1) : text).toLowerCase(Locale.ROOT);
    }

    // ---- addressing a settlement ----------------------------------------------------------------------------

    private static BlockPos here(CommandContext<CommandSourceStack> context) {
        return BlockPos.containing(context.getSource().getPosition());
    }

    private static Settlement settlement(CommandSourceStack source, BlockPos near) throws CommandSyntaxException {
        GarrisonData data = GarrisonData.get(source.getServer());
        // "Near" means on the settlement's land or in its padding ring.
        Optional<Settlement> found = LandLookup.near(data, source.getLevel().dimension(), near);
        if (found.isEmpty()) {
            throw LandLookup.anyIn(data, source.getLevel().dimension())
                    ? NOT_NEAR.create() : NO_SETTLEMENT.create(source.getLevel().dimension().identifier().toString());
        }
        return found.get();
    }

    private static CompletableFuture<Suggestions> suggestSettlements(MinecraftServer server, SuggestionContext source, SuggestionsBuilder builder) {
        Level level = source.level();
        if (level == null || redirected(builder)) return builder.buildFuture();
        BlockPos here = BlockPos.containing(source.position());
        GarrisonData.get(server).settlements().stream()
                .filter(s -> s.dimension().equals(level.dimension()))
                .sorted(Comparator.comparingDouble(s -> s.horizontalDistance(here)))
                .map(s -> coordinates(s.center()))
                .filter(text -> text.startsWith(builder.getRemaining()))
                .forEach(builder::suggest);
        return builder.buildFuture();
    }

    private static String coordinates(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    private static MutableComponent centre(MinecraftServer server, Settlement settlement) {
        return Component.translatable(KEY + "centre", GarrisonData.get(server).name(settlement.id()), settlement.center().getX(), settlement.center().getY(), settlement.center().getZ(),
                settlement.dimension().identifier().toString());
    }

    private static Component owner(MinecraftServer server, GarrisonData data, Territory territory) {
        if (data.access(territory.settlementId()).owner().isEmpty()) return Component.translatable(KEY + "no_owner");
        String name = SnapshotFactory.ownerNameOf(server, data, territory.settlementId());
        return name.isEmpty() ? Component.translatable(KEY + "unknown_owner") : Component.literal(name);
    }
}
