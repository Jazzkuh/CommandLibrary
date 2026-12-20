package com.jazzkuh.commandlib.bungee;

import com.jazzkuh.commandlib.common.CommandRoot;
import com.jazzkuh.commandlib.common.chat.FormattingProvider;
import lombok.Getter;
import lombok.Setter;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;

public class BungeeCommandLoader {
    private static final BiPredicate<CommandSender, String> BUNGEE_PERMISSIONS = CommandSender::hasPermission;

    @Getter
    @Setter
    private static FormattingProvider formattingProvider;

    @Getter
    @Setter
    private static boolean debug = false;

    @Getter
    private static BiPredicate<CommandSender, String> permissionChecker = BUNGEE_PERMISSIONS;

    /**
     * Decides who may use a {@code @Permission}, instead of {@link CommandSender#hasPermission}, for a proxy
     * that keeps permissions its own way. {@code null} goes back to BungeeCord's permissions.
     */
    public static void setPermissionChecker(BiPredicate<CommandSender, String> checker) {
        permissionChecker = checker == null ? BUNGEE_PERMISSIONS : checker;
    }

    public static boolean hasPermission(CommandSender sender, String permission) {
        return permissionChecker.test(sender, permission);
    }

    /**
     * Registers every root command declared on the handler, which may be any object: one whose class has a
     * {@code @Command} with {@code @Main} and {@code @Subcommand} methods, one whose methods each have a
     * {@code @Command} with their whole path, or both. Hidden aliases run like any alias, but BungeeCord offers
     * no way to keep them out of a player's command list.
     *
     * @return the commands made, to unregister them later
     */
    public static List<AnnotationCommand> register(Plugin plugin, Object handler) {
        return registerRoots(plugin, CommandRoot.of(handler));
    }

    /**
     * Registers the root commands of several handlers, with the roots that share a name, such as subcommands of
     * one command spread over several classes, put together as one command.
     *
     * @return the commands made
     */
    public static List<AnnotationCommand> register(Plugin plugin, Object first, Object... more) {
        Object[] handlers = new Object[more.length + 1];
        handlers[0] = first;
        System.arraycopy(more, 0, handlers, 1, more.length);

        return registerRoots(plugin, CommandRoot.merge(handlers));
    }

    private static List<AnnotationCommand> registerRoots(Plugin plugin, List<CommandRoot> roots) {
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
