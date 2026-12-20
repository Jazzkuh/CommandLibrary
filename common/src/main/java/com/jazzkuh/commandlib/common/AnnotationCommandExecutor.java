package com.jazzkuh.commandlib.common;

import com.jazzkuh.commandlib.common.annotations.Async;
import com.jazzkuh.commandlib.common.annotations.Completion;
import com.jazzkuh.commandlib.common.annotations.Range;
import com.jazzkuh.commandlib.common.annotations.SuggestWith;
import com.jazzkuh.commandlib.common.chat.CommandMessage;
import com.jazzkuh.commandlib.common.chat.CommandMessages;
import com.jazzkuh.commandlib.common.exception.CommandException;
import com.jazzkuh.commandlib.common.exception.ContextResolverException;
import com.jazzkuh.commandlib.common.exception.ArgumentException;
import com.jazzkuh.commandlib.common.exception.CommandErrors;
import com.jazzkuh.commandlib.common.exception.ParameterException;
import com.jazzkuh.commandlib.common.exception.PermissionException;
import com.jazzkuh.commandlib.common.resolvers.CompletionResolver;
import com.jazzkuh.commandlib.common.resolvers.ContextResolver;
import com.jazzkuh.commandlib.common.resolvers.ContextualCompletionResolver;
import com.jazzkuh.commandlib.common.resolvers.Resolvers;
import com.jazzkuh.commandlib.common.resolvers.SuggestionContext;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * Runs one command method: resolves the typed words into its parameters and invokes it on its handler, the
 * object that declares it.
 */
public record AnnotationCommandExecutor<T>(AnnotationSubCommand subCommand, Object handler) {
    public AnnotationCommandExecutor(AnnotationSubCommand subCommand, AnnotationCommandImpl annotationCommand) {
        this(subCommand, (Object) annotationCommand);
    }

    /**
     * @return the handler when it is an {@link AnnotationCommandImpl}, as before handlers could be any object
     */
    public AnnotationCommandImpl annotationCommand() {
        return this.handler instanceof AnnotationCommandImpl command ? command : null;
    }

    public Object[] resolve(AnnotationCommandSender<T> sender, String[] args) throws CommandException {
        return this.resolve(sender, args, Map.of());
    }

    /**
     * Like {@link #resolve(AnnotationCommandSender, String[])}, with the words typed for the arguments in the
     * middle of the path, by name, such as {@code name} for {@code group <name> on}.
     */
    public Object[] resolve(AnnotationCommandSender<T> sender, String[] args, Map<String, String> path) throws CommandException {
        Method method = this.subCommand.getMethod();
        Parameter[] parameters = method.getParameters();

        Object adapted = AnnotationCommandExecutor.sender(parameters[0], sender.getSender());

        AnnotationCommandExecutor.requireResolvers(parameters);

        Object[] resolvedParameters = new Object[parameters.length];
        resolvedParameters[0] = adapted;

        for (String argument : this.subCommand.pathArguments()) {
            String raw = path.get(argument);

            if (raw == null) {
                throw new ArgumentException();
            }

            int index = this.subCommand.pathParameter(argument);
            Object value = AnnotationCommandExecutor.resolveSingle(CommandParameters.type(parameters[index]), raw);

            AnnotationCommandExecutor.checkRange(parameters[index], value);
            resolvedParameters[index] = CommandParameters.present(parameters[index], value);
        }

        CommandInput.resolve(method, this.subCommand.positional(), CommandInput.of(this.words(args)), resolvedParameters);

        return resolvedParameters;
    }

    /**
     * @return the typed words that belong to the method's parameters, after the subcommand's name
     */
    private List<String> words(String[] args) {
        int start = Math.min(this.subCommand.isMain() ? 0 : 1, args.length);

        return Arrays.asList(args).subList(start, args.length);
    }

    private static void requireResolvers(Parameter[] parameters) throws ContextResolverException {
        for (int i = 1; i < parameters.length; i++) {
            Class<?> type = CommandParameters.type(parameters[i]);
            Class<?> element = type.isArray() ? type.getComponentType() : type;

            if (!CommandParameters.isSwitch(parameters[i]) && Resolvers.context(element) == null && !element.isEnum()) {
                throw new ContextResolverException(element.getName());
            }

        }
    }

    public static void checkRange(Parameter parameter, Object value) throws ParameterException {
        Range range = parameter.getAnnotation(Range.class);
        if (range == null || !(value instanceof Number number)) return;

        double amount = number.doubleValue();
        if (amount < range.min()) throw new ParameterException(CommandMessages.get(CommandMessage.NUMBER_TOO_SMALL, value, bound(range.min())));
        if (amount > range.max()) throw new ParameterException(CommandMessages.get(CommandMessage.NUMBER_TOO_BIG, value, bound(range.max())));
    }

    private static String bound(double bound) {
        return bound == Math.rint(bound) && Math.abs(bound) < 1e15 ? String.valueOf((long) bound) : String.valueOf(bound);
    }

    /**
     * @return the sender as the method's first parameter takes it, made by a sender resolver when needed
     * @throws PermissionException when this sender can't run the method
     */
    public static Object sender(Parameter first, Object sender) throws CommandException {
        Object adapted = Resolvers.sender(first.getType(), sender);

        if (adapted == null) {
            throw new PermissionException(CommandMessages.get(CommandMessage.WRONG_SENDER, first.getType().getSimpleName()));
        }

        return adapted;
    }

    /**
     * Runs the method, after its {@link com.jazzkuh.commandlib.common.annotations.Cooldown}. An
     * {@link Async} method runs on {@link CommandResponses#getAsyncExecutor()} and gives a
     * {@link CompletableFuture} of its result.
     *
     * @return what the method returned, for {@link CommandResponses#deliver}
     */
    public Object invokeForResult(Object[] resolvedParameters) throws CommandException {
        Method method = this.subCommand.getMethod();

        CommandCooldowns.check(method, resolvedParameters[0]);

        if (!method.isAnnotationPresent(Async.class)) {
            return this.call(resolvedParameters);
        }

        return CompletableFuture.supplyAsync(() -> {
            try {
                return this.call(resolvedParameters);
            } catch (CommandException exception) {
                throw new CompletionException(exception);
            }
        }, CommandResponses.getAsyncExecutor());
    }

    private Object call(Object[] resolvedParameters) throws CommandException {
        try {
            Method method = this.subCommand.getMethod();
            method.setAccessible(true);
            return method.invoke(this.handler, resolvedParameters);
        } catch (InvocationTargetException exception) {
            throw CommandErrors.of(exception.getCause());
        } catch (Exception exception) {
            throw CommandErrors.of(exception);
        }
    }

    /**
     * Runs the method and drops what it returns; {@link #invokeForResult} gives it.
     */
    public void invoke(Object[] resolvedParameters) throws CommandException {
        this.invokeForResult(resolvedParameters);
    }

    public Object executeForResult(AnnotationCommandSender<T> sender, String[] args) throws CommandException {
        return this.invokeForResult(this.resolve(sender, args));
    }

    /**
     * Runs the method with the words typed for the arguments in the middle of its path, by name.
     */
    public Object executeForResult(AnnotationCommandSender<T> sender, String[] args, Map<String, String> path) throws CommandException {
        return this.invokeForResult(this.resolve(sender, args, path));
    }

    public void execute(AnnotationCommandSender<T> sender, String[] args) throws CommandException {
        this.executeForResult(sender, args);
    }

    public void execute(AnnotationCommandSender<T> sender, String[] args, Map<String, String> path) throws CommandException {
        this.executeForResult(sender, args, path);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static Object resolveSingle(Class<?> type, String raw) throws CommandException {
        ContextResolver<?> contextResolver = Resolvers.context(type);
        if (contextResolver != null) {
            Object resolved = contextResolver.resolve(raw);
            if (resolved == null) throw new ParameterException(CommandMessages.invalidArgument(type, raw));
            return resolved;
        }

        if (!type.isEnum()) throw new ContextResolverException(type.getName());
        try {
            return Enum.valueOf((Class<? extends Enum>) type, raw.toUpperCase());
        } catch (IllegalArgumentException exception) {
            throw new ParameterException(CommandMessages.invalidArgument(type, raw));
        }
    }

    /**
     * @return every value to suggest for the parameter, from its {@link SuggestWith} resolver, its {@link Completion}
     * values or completion, the resolver of its type, or its enum constants, in that order
     */
    public static List<String> completions(Parameter parameter, Object sender, String arg) {
        return AnnotationCommandExecutor.completions(parameter, sender, arg, new SuggestionContext(sender, Map.of()));
    }

    /**
     * Like {@link #completions(Parameter, Object, String)}, where a {@link ContextualCompletionResolver} also sees
     * the arguments typed before.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static List<String> completions(Parameter parameter, Object sender, String arg, SuggestionContext context) {
        SuggestWith suggestWith = parameter.getAnnotation(SuggestWith.class);
        Completion completion = parameter.getAnnotation(Completion.class);
        Class<?> type = CommandParameters.type(parameter);
        Class<?> element = type.isArray() ? type.getComponentType() : type;
        CompletionResolver<Object> resolver = null;

        if (suggestWith != null) resolver = Resolvers.completionOf(suggestWith.value());
        if (resolver == null && completion != null) resolver = Resolvers.completion(completion);
        if (resolver == null) resolver = Resolvers.completion(element);

        if (resolver != null) {
            AnnotationCommandSender<Object> wrapped = new AnnotationCommandSender<>(sender);
            List<String> resolved = resolver instanceof ContextualCompletionResolver<Object> contextual ? contextual.resolve(wrapped, arg, context) : resolver.resolve(wrapped, arg);

            return resolved == null ? List.of() : resolved;
        }

        if (element.isEnum()) {
            return Arrays.stream(((Class<? extends Enum>) element).getEnumConstants()).map(value -> value.toString().toLowerCase()).toList();
        }
        return List.of();
    }

    /**
     * @return what to suggest for the last of the typed words, which start with the subcommand's name
     */
    public List<String> complete(AnnotationCommandSender<T> sender, String[] args) {
        Method method = this.subCommand.method();
        int start = this.subCommand.isMain() ? 0 : 1;

        if (args.length <= start) {
            return List.of();
        }

        String input = String.join(" ", Arrays.copyOfRange(args, start, args.length));

        return CommandInput.complete(method, this.subCommand.positional(), input, sender.getSender()).options();
    }
}
