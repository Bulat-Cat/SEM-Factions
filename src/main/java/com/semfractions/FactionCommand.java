package com.semfractions;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.Arrays;

/**
 * /faction                        open the selection menu (if allowed)
 * /faction get [player]           show a faction
 * /faction set <player> <faction> (op) assign a faction
 * /faction reset <player>         (op) forget the choice, the player gets the menu again
 */
public final class FactionCommand {

    private static final String P = "message." + SemFractions.MODID + ".";

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("faction")
                .executes(ctx -> openOwn(ctx.getSource()))
                .then(Commands.literal("get")
                        .executes(ctx -> get(ctx.getSource(), ctx.getSource().getPlayerOrException()))
                        .then(Commands.argument("player", EntityArgument.player())
                                .requires(s -> s.hasPermission(2))
                                .executes(ctx -> get(ctx.getSource(), EntityArgument.getPlayer(ctx, "player")))))
                .then(Commands.literal("set")
                        .requires(s -> s.hasPermission(2))
                        .then(Commands.argument("player", EntityArgument.player())
                                .then(Commands.argument("faction", StringArgumentType.word())
                                        .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                                Arrays.stream(Faction.values()).map(Faction::id), b))
                                        .executes(FactionCommand::set))))
                .then(Commands.literal("reset")
                        .requires(s -> s.hasPermission(2))
                        .then(Commands.argument("player", EntityArgument.player())
                                .executes(FactionCommand::reset))));
    }

    private static int openOwn(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        if (!FactionManager.canChoose(player)) {
            source.sendFailure(Component.translatable(P + "denied"));
            return 0;
        }
        FactionManager.openMenu(player, FactionManager.get(player) == null && FractionsConfig.FORCE_CHOICE.get());
        return 1;
    }

    private static int get(CommandSourceStack source, ServerPlayer target) {
        Faction f = FactionManager.get(target);
        if (f == null) {
            source.sendSuccess(() -> Component.translatable(P + "none", target.getDisplayName()), false);
            return 0;
        }
        source.sendSuccess(() -> Component.translatable(P + "get", target.getDisplayName(), Component.translatable(f.nameKey())), false);
        return f.ordinal() + 1;
    }

    private static int set(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer target = EntityArgument.getPlayer(ctx, "player");
        String id = StringArgumentType.getString(ctx, "faction");
        Faction f = Faction.fromId(id);
        if (f == null) {
            ctx.getSource().sendFailure(Component.translatable(P + "unknown", id));
            return 0;
        }
        FactionManager.set(target, f, true);
        ctx.getSource().sendSuccess(() -> Component.translatable(P + "set", target.getDisplayName(), Component.translatable(f.nameKey())), true);
        return 1;
    }

    private static int reset(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer target = EntityArgument.getPlayer(ctx, "player");
        FactionManager.reset(target);
        ctx.getSource().sendSuccess(() -> Component.translatable(P + "reset", target.getDisplayName()), true);
        if (FractionsConfig.FORCE_CHOICE.get()) FactionManager.openMenu(target, true);
        return 1;
    }

    private FactionCommand() {}
}
