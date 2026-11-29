package com.jazzkuh.commandlib.common.brigadier;

import com.jazzkuh.commandlib.common.exception.CommandException;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import java.util.List;

public interface BrigadierPlatform<S> {
    Object unwrap(S source);

    boolean hasPermission(S source, String permission);

    void sendError(S source, CommandException exception, String message);

    void sendUsage(S source, List<String> lines);

    default int execute(CommandContext<S> context, Command<S> command) throws CommandSyntaxException {
        return command.run(context);
    }
}
