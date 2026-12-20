package com.jazzkuh.commandlib.common.exception;

import com.jazzkuh.commandlib.common.chat.CommandMessage;
import com.jazzkuh.commandlib.common.chat.CommandMessages;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.function.Function;

public final class CommandErrors {
    private static final Map<Class<?>, Function<Throwable, ?>> HANDLERS = new ConcurrentHashMap<>();

    private CommandErrors() {
    }

    public static @Nullable String message(CommandException exception) {
        return switch (exception) {
            case ArgumentException ignored -> null;
            case ContextResolverException contextResolver -> CommandMessages.get(CommandMessage.CONTEXT_RESOLVER_MISSING, contextResolver.getMessage());
            case ErrorException error -> CommandMessages.get(CommandMessage.EXECUTION_ERROR, error.getMessage());
            default -> exception.getMessage();
        };
    }

    /**
     * Answers an exception a command method throws, and its subclasses, with what {@code handler} makes of it:
     * a {@link Component} shown as it is, or a {@link String} shown through the formatting provider. The handler
     * of the closest superclass wins.
     */
    @SuppressWarnings("unchecked")
    public static <E extends Throwable> void handle(Class<E> type, Function<? super E, ?> handler) {
        HANDLERS.put(type, (Function<Throwable, ?>) handler);
    }

    public static void unhandle(Class<? extends Throwable> type) {
        HANDLERS.remove(type);
    }

    /**
     * @return what a command method threw, as the {@link CommandException} the platform reports: itself when it
     * is one, the reply of its handler when one is registered, otherwise an {@link ErrorException}
     */
    public static CommandException of(Throwable thrown) {
        Throwable cause = CommandErrors.unwrap(thrown);

        if (cause instanceof CommandException commandException) {
            return commandException;
        }

        for (Class<?> type = cause.getClass(); type != null; type = type.getSuperclass()) {
            Function<Throwable, ?> handler = HANDLERS.get(type);

            if (handler != null) {
                return CommandErrors.reply(handler.apply(cause));
            }
        }

        cause.printStackTrace();

        return new ErrorException(cause.getMessage());
    }

    private static Throwable unwrap(Throwable thrown) {
        Throwable cause = thrown;

        while ((cause instanceof CompletionException || cause instanceof ExecutionException) && cause.getCause() != null) {
            cause = cause.getCause();
        }

        return cause;
    }

    private static CommandException reply(Object reply) {
        if (reply instanceof Component component) {
            return new ReplyException(component);
        }

        return new ReplyException(String.valueOf(reply));
    }
}
