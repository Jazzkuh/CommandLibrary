package com.jazzkuh.commandlib.spigot;

import com.jazzkuh.commandlib.common.chat.CommandMessage;
import com.jazzkuh.commandlib.common.chat.CommandMessages;
import com.jazzkuh.commandlib.common.CommandRoot;
import com.jazzkuh.commandlib.common.chat.FormattingProvider;
import com.jazzkuh.commandlib.common.resolvers.Resolvers;
import com.jazzkuh.commandlib.spigot.resolvers.GameModeResolver;
import com.jazzkuh.commandlib.spigot.resolvers.PlayerResolver;
import com.jazzkuh.commandlib.spigot.resolvers.WorldResolver;
import lombok.Getter;
import lombok.Setter;
import org.bukkit.GameMode;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;

public class SpigotCommandLoader {
    @Getter
    @Setter
    private static FormattingProvider formattingProvider;

    @Getter
    @Setter
    private static boolean debug = false;

    private static final BiPredicate<CommandSender, String> BUKKIT_PERMISSIONS = CommandSender::hasPermission;

    @Getter
    private static BiPredicate<CommandSender, String> permissionChecker = BUKKIT_PERMISSIONS;

    public static void loadResolvers() {
        Resolvers.register(Player.class, new PlayerResolver());
        CommandMessages.setArgumentMessage(Player.class, CommandMessage.PLAYER_NOT_FOUND);
        Resolvers.register(GameMode.class, new GameModeResolver());
        Resolvers.register(World.class, new WorldResolver());
    }

    /**
     * Decides who may use a {@code @Permission}, instead of {@link CommandSender#hasPermission}, for a server
     * that keeps permissions its own way. {@code null} goes back to Bukkit's permissions.
     */
    public static void setPermissionChecker(BiPredicate<CommandSender, String> checker) {
        permissionChecker = checker == null ? BUKKIT_PERMISSIONS : checker;
    }

    public static boolean hasPermission(CommandSender sender, String permission) {
        return permissionChecker.test(sender, permission);
    }

    static boolean usesBukkitPermissions() {
        return permissionChecker == BUKKIT_PERMISSIONS;
    }

    /**
     * Registers every root command declared on the handler, which may be any object: one whose class has a
     * {@code @Command} with {@code @Main} and {@code @Subcommand} methods, one whose methods each have a
     * {@code @Command} with their whole path, or both.
     *
     * @return the commands made, to unregister them later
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
