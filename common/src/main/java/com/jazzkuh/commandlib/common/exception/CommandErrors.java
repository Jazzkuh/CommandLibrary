package com.jazzkuh.commandlib.common.exception;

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
            case ContextResolverException contextResolver -> "A context resolver was not found for: " + contextResolver.getMessage();
            case ErrorException error -> "An error occurred while executing this subcommand: " + error.getMessage();
            default -> exception.getMessage();
        };
    }
}
