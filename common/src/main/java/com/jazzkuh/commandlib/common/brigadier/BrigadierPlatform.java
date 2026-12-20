package com.jazzkuh.commandlib.common.brigadier;

import com.jazzkuh.commandlib.common.exception.CommandException;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.kyori.adventure.text.Component;

import java.util.List;

public interface BrigadierPlatform<S> {
    Object unwrap(S source);

    boolean hasPermission(S source, String permission);

    void sendError(S source, CommandException exception, String message);

    void sendUsage(S source, List<String> lines);

    /**
     * Sends what a command method returned, as {@link com.jazzkuh.commandlib.common.CommandResponses} made it.
     */
    default void sendResponse(S source, Component component) {
    }

    /**
     * @return whether to also log what is only worth knowing while debugging, such as a subcommand that could
     * shadow a player's name
     */
    default boolean isDebug() {
        return false;
    }

    default int execute(CommandContext<S> context, Command<S> command) throws CommandSyntaxException {
        return command.run(context);
    }

    /**
     * @return the platform's own argument type for parameters of {@code type}, such as a player selector the
     * client checks, or {@code null} to read them as a string through their context resolver
     */
    default ArgumentType<?> argumentType(Class<?> type) {
        return null;
    }

    /**
     * Reads an argument of a type {@link #argumentType} gave, as the parameter's {@code type}.
     */
    default Object argument(CommandContext<S> context, String name, Class<?> type) throws CommandSyntaxException {
        return context.getArgument(name, type);
    }
}
