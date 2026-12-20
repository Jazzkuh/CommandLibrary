package com.jazzkuh.commandlib.paper;

import com.jazzkuh.commandlib.common.CommandRoot;
import com.jazzkuh.commandlib.common.chat.FormattingProvider;
import com.jazzkuh.commandlib.spigot.SpigotCommandLoader;
import lombok.Getter;
import lombok.Setter;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;

public class PaperCommandLoader {
    @Getter
    @Setter
    private static FormattingProvider formattingProvider;

    @Getter
    @Setter
    private static boolean debug = false;

    @Getter
    @Setter
    private static boolean scheduled = false;

    public static void loadResolvers() {
        SpigotCommandLoader.loadResolvers();
    }

    /**
     * Registers every root command declared on the handler, which may be any object: one whose class has a
     * {@code @Command} with {@code @Main} and {@code @Subcommand} methods, one whose methods each have a
     * {@code @Command} with their whole path, or both. Permissions are checked through
     * {@link SpigotCommandLoader#setPermissionChecker}.
     *
     * @return the commands made
     */
    public static List<AnnotationCommand> register(JavaPlugin plugin, Object handler) {
        return registerRoots(plugin, CommandRoot.of(handler));
    }

    /**
     * Registers the root commands of several handlers, with the roots that share a name, such as subcommands of
     * one command spread over several classes, put together as one command.
     *
     * @return the commands made
     */
    public static List<AnnotationCommand> register(JavaPlugin plugin, Object first, Object... more) {
        Object[] handlers = new Object[more.length + 1];
        handlers[0] = first;
        System.arraycopy(more, 0, handlers, 1, more.length);

        return registerRoots(plugin, CommandRoot.merge(handlers));
    }

    private static List<AnnotationCommand> registerRoots(JavaPlugin plugin, List<CommandRoot> roots) {
        List<AnnotationCommand> commands = new ArrayList<>();

        for (CommandRoot root : roots) {
            AnnotationCommand command = new AnnotationCommand(root);

            command.register(plugin);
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
