package com.jazzkuh.commandlib.common.exception;

import com.jazzkuh.commandlib.common.chat.CommandMessage;
import com.jazzkuh.commandlib.common.chat.CommandMessages;
import org.jetbrains.annotations.Nullable;

public final class CommandErrors {
    private CommandErrors() {
    }

    /**
     * @return the message to show for this exception, or {@code null} when the caller should show usage instead.
     */
    public static @Nullable String message(CommandException exception) {
        return switch (exception) {
            case ArgumentException ignored -> null;
            case ContextResolverException contextResolver -> CommandMessages.get(CommandMessage.CONTEXT_RESOLVER_MISSING, contextResolver.getMessage());
            case ErrorException error -> CommandMessages.get(CommandMessage.EXECUTION_ERROR, error.getMessage());
            default -> exception.getMessage();
        };
    }
}
