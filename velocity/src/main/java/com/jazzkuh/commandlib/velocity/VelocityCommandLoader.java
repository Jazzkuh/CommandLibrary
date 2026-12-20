package com.jazzkuh.commandlib.velocity;

import com.jazzkuh.commandlib.common.CommandRoot;
import com.jazzkuh.commandlib.common.brigadier.HiddenAliases;
import com.jazzkuh.commandlib.common.chat.FormattingProvider;
import com.velocitypowered.api.command.CommandManager;
import com.velocitypowered.api.event.command.PlayerAvailableCommandsEvent;
import com.velocitypowered.api.proxy.ProxyServer;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class VelocityCommandLoader {
    private static final Map<String, HiddenAliases> HIDDEN = new ConcurrentHashMap<>();

    @Getter
    @Setter
    private static FormattingProvider formattingProvider;

    @Getter
    private static boolean initialized = false;

    public static synchronized void init(Object plugin, ProxyServer proxy) {
        if (initialized) return;
        initialized = true;
        proxy.getEventManager().register(plugin, PlayerAvailableCommandsEvent.class,
                event -> HIDDEN.values().forEach(hidden -> hidden.strip(event.getRootNode())));
    }

    static void hide(String commandName, HiddenAliases hidden) {
        if (hidden.isEmpty()) HIDDEN.remove(commandName);
        else HIDDEN.put(commandName, hidden);
    }

    /**
     * Registers every root command declared on the handler, which may be any object: one whose class has a
     * {@code @Command} with {@code @Main} and {@code @Subcommand} methods, one whose methods each have a
     * {@code @Command} with their whole path, or both.
     *
     * @return the commands made
     */
    public static List<AnnotationCommand> register(CommandManager commandManager, Object handler) {
        List<AnnotationCommand> commands = new ArrayList<>();

        for (CommandRoot root : CommandRoot.of(handler)) {
            AnnotationCommand command = new AnnotationCommand(root);

            command.register(commandManager);
            commands.add(command);
        }

        return commands;
    }
}
