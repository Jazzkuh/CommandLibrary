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
    private static boolean debug = true;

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
        List<AnnotationCommand> commands = new ArrayList<>();

        for (CommandRoot root : CommandRoot.of(handler)) {
            AnnotationCommand command = new AnnotationCommand(root);

            command.register(plugin);
            commands.add(command);
        }

        return commands;
    }
}
