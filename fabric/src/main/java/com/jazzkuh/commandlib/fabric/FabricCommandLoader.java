package com.jazzkuh.commandlib.fabric;

import com.jazzkuh.commandlib.common.chat.CommandMessage;
import com.jazzkuh.commandlib.common.chat.CommandMessages;
import com.jazzkuh.commandlib.common.CommandRoot;
import com.jazzkuh.commandlib.common.chat.FormattingProvider;
import com.jazzkuh.commandlib.common.resolvers.Resolvers;
import com.jazzkuh.commandlib.fabric.resolvers.ServerPlayerResolver;
import lombok.Getter;
import lombok.Setter;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

public class FabricCommandLoader {
    @Getter
    @Setter
    private static FormattingProvider formattingProvider;

    @Getter
    @Setter
    private static boolean debug = false;

    @Getter
    private static MinecraftServer server;

    static {
        ServerLifecycleEvents.SERVER_STARTING.register(starting -> server = starting);
        ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> server = null);
    }

    public static void loadResolvers() {
        Resolvers.register(ServerPlayer.class, new ServerPlayerResolver());
        CommandMessages.setArgumentMessage(ServerPlayer.class, CommandMessage.PLAYER_NOT_FOUND);
    }

    /**
     * Registers every root command declared on the handler, which may be any object: one whose class has a
     * {@code @Command} with {@code @Main} and {@code @Subcommand} methods, one whose methods each have a
     * {@code @Command} with their whole path, or both.
     *
     * @return the commands made
     */
    public static List<AnnotationCommand> register(Object handler) {
        List<AnnotationCommand> commands = new ArrayList<>();

        for (CommandRoot root : CommandRoot.of(handler)) {
            AnnotationCommand command = new AnnotationCommand(root);

            command.register();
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
