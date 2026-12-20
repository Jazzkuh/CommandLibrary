package com.jazzkuh.commandlib.minestom;

import com.jazzkuh.commandlib.common.chat.CommandMessage;
import com.jazzkuh.commandlib.common.chat.CommandMessages;
import com.jazzkuh.commandlib.common.CommandRoot;
import com.jazzkuh.commandlib.common.chat.FormattingProvider;
import com.jazzkuh.commandlib.common.resolvers.Resolvers;
import com.jazzkuh.commandlib.minestom.resolvers.GameModeResolver;
import com.jazzkuh.commandlib.minestom.resolvers.PlayerResolver;
import com.jazzkuh.commandlib.minestom.terminal.MinestomTerminal;
import com.jazzkuh.commandlib.minestom.utils.permission.PermissionProvider;
import lombok.Getter;
import lombok.Setter;
import net.minestom.server.command.CommandManager;
import net.minestom.server.entity.GameMode;
import net.minestom.server.entity.Player;

import java.util.ArrayList;
import java.util.List;

public class MinestomCommandLoader {
    @Getter @Setter
    private static FormattingProvider formattingProvider;

    @Getter @Setter
    private static PermissionProvider permissionProvider;

    @Getter @Setter
    private static boolean debug = false;

    public static void startTerminal() {
        MinestomTerminal.start();
    }

    public static void stopTerminal() {
        MinestomTerminal.stop();
    }

    public static void loadResolvers() {
        Resolvers.register(Player.class, new PlayerResolver(), "players");
        CommandMessages.setArgumentMessage(Player.class, CommandMessage.PLAYER_NOT_FOUND);
        Resolvers.register(GameMode.class, new GameModeResolver(), "gamemodes");
    }

    /**
     * Registers every root command declared on the handler, which may be any object: one whose class has a
     * {@code @Command} with {@code @Main} and {@code @Subcommand} methods, one whose methods each have a
     * {@code @Command} with their whole path, or both.
     *
     * @return the commands made, to unregister them later
     */
    public static List<AnnotationCommand> register(CommandManager commandManager, Object handler) {
        return registerRoots(commandManager, CommandRoot.of(handler));
    }

    /**
     * Registers the root commands of several handlers, with the roots that share a name, such as subcommands of
     * {@code /atlas} spread over several classes, put together as one command.
     *
     * @return the commands made, to unregister them later
     */
    public static List<AnnotationCommand> register(CommandManager commandManager, Object first, Object... more) {
        Object[] handlers = new Object[more.length + 1];
        handlers[0] = first;
        System.arraycopy(more, 0, handlers, 1, more.length);

        return registerRoots(commandManager, CommandRoot.merge(handlers));
    }

    private static List<AnnotationCommand> registerRoots(CommandManager commandManager, List<CommandRoot> roots) {
        List<AnnotationCommand> commands = new ArrayList<>();

        for (CommandRoot root : roots) {
            AnnotationCommand command = new AnnotationCommand(root);

            command.register(commandManager);
            commands.add(command);
        }

        return commands;
    }

    /**
     * Logs every command registered and run, and possible clashes between subcommands and arguments. Off by
     * default; the same as {@link #setDebug}.
     */
    public static void setVerbose(boolean verbose) {
        setDebug(verbose);
    }

    public static boolean isVerbose() {
        return isDebug();
    }
}
