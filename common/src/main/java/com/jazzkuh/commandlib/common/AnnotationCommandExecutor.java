package com.jazzkuh.commandlib.common;

import com.jazzkuh.commandlib.common.annotations.Completion;
import com.jazzkuh.commandlib.common.annotations.Range;
import com.jazzkuh.commandlib.common.annotations.Suggest;
import com.jazzkuh.commandlib.common.annotations.SuggestWith;
import com.jazzkuh.commandlib.common.chat.CommandMessage;
import com.jazzkuh.commandlib.common.chat.CommandMessages;
import com.jazzkuh.commandlib.common.exception.CommandException;
import com.jazzkuh.commandlib.common.exception.ContextResolverException;
import com.jazzkuh.commandlib.common.exception.ErrorException;
import com.jazzkuh.commandlib.common.exception.ParameterException;
import com.jazzkuh.commandlib.common.exception.PermissionException;
import com.jazzkuh.commandlib.common.resolvers.CompletionResolver;
import com.jazzkuh.commandlib.common.resolvers.ContextResolver;
import com.jazzkuh.commandlib.common.resolvers.Resolvers;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.Arrays;
import java.util.List;

/**
 * Runs one command method: resolves the typed words into its parameters and invokes it on its handler, the
 * object that declares it.
 */
public record AnnotationCommandExecutor<T>(AnnotationSubCommand subCommand, Object handler) {
    public Object[] resolve(AnnotationCommandSender<T> sender, String[] args) throws CommandException {
        Method method = this.subCommand.getMethod();
        Parameter[] parameters = method.getParameters();

        if (!parameters[0].getType().isInstance(sender.getSender())) {
            throw new PermissionException(CommandMessages.get(CommandMessage.WRONG_SENDER, parameters[0].getType().getSimpleName()));
        }

        AnnotationCommandExecutor.requireResolvers(parameters);

        Object[] resolvedParameters = new Object[parameters.length];
        resolvedParameters[0] = sender.getSender();

        CommandInput.resolve(method, CommandParameters.positional(method), CommandInput.of(this.words(args)), resolvedParameters);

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

    public void invoke(Object[] resolvedParameters) throws CommandException {
        try {
            Method method = this.subCommand.getMethod();
            method.setAccessible(true);
            method.invoke(this.handler, resolvedParameters);
        } catch (InvocationTargetException exception) {
            exception.getCause().printStackTrace();
            throw new ErrorException(exception.getCause().getMessage());
        } catch (Exception exception) {
            exception.printStackTrace();
            throw new ErrorException(exception.getMessage());
        }
    }

    public void execute(AnnotationCommandSender<T> sender, String[] args) throws CommandException {
        this.invoke(this.resolve(sender, args));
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
     * @return every value to suggest for the parameter, from its {@link Suggest} values, its {@link SuggestWith}
     * or {@link Completion} resolver, the resolver of its type, or its enum constants, in that order
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static List<String> completions(Parameter parameter, Object sender, String arg) {
        Suggest suggest = parameter.getAnnotation(Suggest.class);

        if (suggest != null) {
            return List.of(suggest.value());
        }

        SuggestWith suggestWith = parameter.getAnnotation(SuggestWith.class);
        Completion completion = parameter.getAnnotation(Completion.class);
        Class<?> type = CommandParameters.type(parameter);
        Class<?> element = type.isArray() ? type.getComponentType() : type;
        CompletionResolver<Object> resolver = null;

        if (suggestWith != null) resolver = Resolvers.completionOf(suggestWith.value());
        if (resolver == null && completion != null) resolver = Resolvers.completion(completion.value());
        if (resolver == null) resolver = Resolvers.completion(element);

        if (resolver != null) {
            List<String> resolved = resolver.resolve(new AnnotationCommandSender<>(sender), arg);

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

        return CommandInput.complete(method, CommandParameters.positional(method), input, sender.getSender()).options();
    }
}
