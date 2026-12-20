package com.jazzkuh.commandlib.common;

import com.jazzkuh.commandlib.common.exception.CommandErrors;
import com.jazzkuh.commandlib.common.exception.CommandException;
import net.kyori.adventure.text.Component;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.ForkJoinPool;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Sends what a command method returns to whoever ran it. A {@link Component} is sent as it is, a
 * {@link CharSequence} as plain text, and every element of an {@link Iterable} or array on its own. An
 * {@link Optional} sends its value when it has one, and a {@link CompletionStage} sends its result once it is
 * done or reports what it failed with. Other types are sent through the function {@link #register registered}
 * for them, and left alone otherwise, so a command that returns something like a {@code boolean} stays quiet.
 */
public final class CommandResponses {
    private static final Map<Class<?>, Function<Object, Component>> RESPONSES = new ConcurrentHashMap<>();
    private static volatile Executor asyncExecutor = ForkJoinPool.commonPool();

    private CommandResponses() {
    }

    /**
     * Sends a command method's return values of {@code type}, and of its subclasses, as what {@code response}
     * makes of them.
     */
    @SuppressWarnings("unchecked")
    public static <T> void register(Class<T> type, Function<? super T, Component> response) {
        RESPONSES.put(type, (Function<Object, Component>) response);
    }

    /**
     * Sets where {@link com.jazzkuh.commandlib.common.annotations.Async} commands run, such as a server's
     * scheduler. The default is the common fork-join pool.
     */
    public static void setAsyncExecutor(Executor executor) {
        asyncExecutor = executor == null ? ForkJoinPool.commonPool() : executor;
    }

    public static Executor getAsyncExecutor() {
        return asyncExecutor;
    }

    /**
     * Sends {@code result} with {@code reply}, or reports the error it ends in with {@code error}, which gets the
     * exception and its message.
     */
    public static void deliver(Object result, Consumer<Component> reply, BiConsumer<CommandException, String> error) {
        if (result == null) {
            return;
        }

        if (result instanceof CompletionStage<?> stage) {
            stage.whenComplete((value, thrown) -> {
                if (thrown != null) {
                    CommandResponses.report(CommandErrors.of(thrown), error);

                    return;
                }

                CommandResponses.deliver(value, reply, error);
            });

            return;
        }

        if (result instanceof Optional<?> optional) {
            optional.ifPresent(value -> CommandResponses.deliver(value, reply, error));

            return;
        }

        if (result instanceof Component component) {
            reply.accept(component);

            return;
        }

        if (result instanceof CharSequence text) {
            reply.accept(Component.text(text.toString()));

            return;
        }

        if (result instanceof Iterable<?> iterable) {
            iterable.forEach(value -> CommandResponses.deliver(value, reply, error));

            return;
        }

        if (result instanceof Object[] array) {
            for (Object value : array) {
                CommandResponses.deliver(value, reply, error);
            }

            return;
        }

        Component component = CommandResponses.component(result);

        if (component != null) {
            reply.accept(component);
        }
    }

    /**
     * Reports an error the way platforms do: a missing argument, which has no message, is left to the platform's
     * usage instead.
     */
    public static void report(CommandException exception, BiConsumer<CommandException, String> error) {
        String message = CommandErrors.message(exception);

        if (message != null) {
            error.accept(exception, message);
        }
    }

    private static Component component(Object result) {
        for (Class<?> type = result.getClass(); type != null; type = type.getSuperclass()) {
            Function<Object, Component> response = RESPONSES.get(type);

            if (response != null) {
                return response.apply(result);
            }

            for (Class<?> implemented : type.getInterfaces()) {
                Function<Object, Component> byInterface = RESPONSES.get(implemented);

                if (byInterface != null) {
                    return byInterface.apply(result);
                }
            }
        }

        return null;
    }
}
