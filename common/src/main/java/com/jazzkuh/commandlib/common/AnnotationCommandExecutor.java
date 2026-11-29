package com.jazzkuh.commandlib.common;

import com.jazzkuh.commandlib.common.chat.CommandMessage;
import com.jazzkuh.commandlib.common.chat.CommandMessages;
import com.jazzkuh.commandlib.common.annotations.Completion;
import com.jazzkuh.commandlib.common.annotations.Greedy;
import com.jazzkuh.commandlib.common.annotations.Main;
import com.jazzkuh.commandlib.common.annotations.Optional;
import com.jazzkuh.commandlib.common.annotations.Range;
import com.jazzkuh.commandlib.common.exception.*;
import com.jazzkuh.commandlib.common.resolvers.CompletionResolver;
import com.jazzkuh.commandlib.common.resolvers.ContextResolver;
import com.jazzkuh.commandlib.common.resolvers.Resolvers;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.*;
import java.util.stream.StreamSupport;

public record AnnotationCommandExecutor<T>(AnnotationSubCommand subCommand, AnnotationCommandImpl annotationCommand) {
    public Object[] resolve(AnnotationCommandSender<T> sender, String[] args) throws CommandException {
        Method method = this.subCommand.getMethod();
        Parameter[] parameters = method.getParameters();
        int offset = method.isAnnotationPresent(Main.class) ? 1 : 0;

        long required = Arrays.stream(parameters).filter(parameter -> !parameter.isAnnotationPresent(Optional.class)).count();
        if (args.length < required - offset) throw new ArgumentException();
        if (!parameters[0].getType().isInstance(sender.getSender())) throw new PermissionException(CommandMessages.get(CommandMessage.WRONG_SENDER, parameters[0].getType().getSimpleName()));

        Object[] resolvedParameters = new Object[parameters.length];
        resolvedParameters[0] = sender.getSender();

        for (int i = 1; i < parameters.length; i++) {
            Parameter parameter = parameters[i];
            Class<?> paramClass = parameter.getType();
            if (Resolvers.context(paramClass) == null && !paramClass.isEnum()) throw new ContextResolverException(paramClass.getName());

            int argumentIndex = i - offset;
            if (args.length <= argumentIndex && parameter.isAnnotationPresent(Optional.class)) continue;

            if (parameter.isAnnotationPresent(Greedy.class) && paramClass == String.class) {
                resolvedParameters[i] = String.join(" ", Arrays.copyOfRange(args, argumentIndex, args.length));
                continue;
            }

            resolvedParameters[i] = resolveSingle(paramClass, args[argumentIndex]);
            checkRange(parameter, resolvedParameters[i]);
        }
        return resolvedParameters;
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
            method.invoke(this.annotationCommand, resolvedParameters);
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
     * Completion options for one parameter: its @Completion resolver, else the resolver for its type, else enum constants.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static List<String> completions(Parameter parameter, Object sender, String arg) {
        Completion completion = parameter.getAnnotation(Completion.class);
        CompletionResolver<Object> resolver = completion != null ? Resolvers.completion(completion.value()) : null;
        if (resolver == null) resolver = Resolvers.completion(parameter.getType());
        if (resolver != null) return resolver.resolve(new AnnotationCommandSender<>(sender), arg);

        Class<?> type = parameter.getType();
        if (type.isEnum()) {
            return Arrays.stream(((Class<? extends Enum>) type).getEnumConstants()).map(value -> value.toString().toLowerCase()).toList();
        }
        return List.of();
    }

    public List<String> complete(AnnotationCommandSender<T> sender, String[] args) {
        Method method = this.subCommand.method();
        List<Parameter> parameters = Arrays.stream(this.subCommand.method().getParameters()).toList();
        List<String> options = new ArrayList<>(Collections.emptyList());

        int paramSize = method.isAnnotationPresent(Main.class) ? parameters.size() - 1 : parameters.size();
        if (args.length > paramSize) return options;
        int index = args.length < 1 ? 0 : args.length - 1;

        int paramIndex = method.isAnnotationPresent(Main.class) ? index + 1 : index;
        if (paramIndex >= parameters.size() && paramIndex - 1 >= parameters.size()) return options;

        Parameter parameter = parameters.get(paramIndex >= parameters.size() ? paramIndex - 1 : paramIndex);
        Class<?> paramClass = parameter.getType();
        if (args.length < index + 1) return options;
        String arg = args[index];

        if (parameter.isAnnotationPresent(Completion.class)) {
            Completion completion = parameter.getAnnotation(Completion.class);
            CompletionResolver<T> resolver = Resolvers.completion(completion.value());
            if (resolver != null) {
                return copyPartialMatches(arg, resolver.resolve(sender, arg), new ArrayList<>(resolver.resolve(sender, arg).size()));
            }
        }

        CompletionResolver<T> completionResolver = Resolvers.completion(paramClass);
        if (completionResolver != null) {
            return copyPartialMatches(arg, completionResolver.resolve(sender, arg), new ArrayList<>(completionResolver.resolve(sender, arg).size()));
        } else if (paramClass.isEnum()) {
            return copyPartialMatches(arg, EnumSet.allOf((Class<? extends Enum>) paramClass).stream().map(value -> value.toString().toLowerCase()).toList(), new ArrayList<>(EnumSet.allOf((Class<? extends Enum>) paramClass).size()));
        }

        return options;
    }

    private <S extends Collection<? super String>> S copyPartialMatches(final String token, final Iterable<String> originals, final S collection) throws UnsupportedOperationException, IllegalArgumentException {
        if (token == null) {
            collection.addAll(StreamSupport.stream(originals.spliterator(), false).toList());
            return collection;
        }

        for (String string : originals) {
            if (startsWithIgnoreCase(string, token)) {
                collection.add(string);
            }
        }

        return collection;
    }

    private boolean startsWithIgnoreCase(final String string, final String prefix) throws IllegalArgumentException, NullPointerException {
        if (string.length() < prefix.length()) {
            return false;
        }
        return string.regionMatches(true, 0, prefix, 0, prefix.length());
    }
}
