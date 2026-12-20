package com.jazzkuh.commandlib.common.resolvers;

import com.jazzkuh.commandlib.common.resolvers.context.*;
import com.jazzkuh.commandlib.common.annotations.Completion;
import com.jazzkuh.commandlib.common.exception.CommandException;
import lombok.experimental.UtilityClass;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@UtilityClass
public class Resolvers {
    private static final Map<Class<?>, ContextResolver<?>> contextResolvers = new HashMap<>();
    private static final Map<Class<?>, CompletionResolver<?>> completionResolvers = new HashMap<>();
    private static final Map<String, CompletionResolver<?>> completionStrings = new HashMap<>();
    private static final Map<Class<?>, CompletionResolver<?>> completionClasses = new ConcurrentHashMap<>();
    private static final Map<Class<?>, SenderResolver<?>> senderResolvers = new ConcurrentHashMap<>();

    static {
        contextResolvers.put(String.class, new StringResolver());
        contextResolvers.put(Boolean.class, new BooleanResolver());
        contextResolvers.put(boolean.class, new BooleanResolver());
        contextResolvers.put(Integer.class, new IntegerResolver());
        contextResolvers.put(int.class, new IntegerResolver());
        contextResolvers.put(Double.class, new DoubleResolver());
        contextResolvers.put(double.class, new DoubleResolver());
        contextResolvers.put(Long.class, new LongResolver());
        contextResolvers.put(long.class, new LongResolver());
        contextResolvers.put(Float.class, new FloatResolver());
        contextResolvers.put(float.class, new FloatResolver());
        contextResolvers.put(UUID.class, new UUIDResolver());
    }

    public static void register(Class<?> typeClass, Object resolver, String... completions) {
        if (resolver instanceof ContextResolver) {
            contextResolvers.put(typeClass, (ContextResolver<?>) resolver);
        }

        if (resolver instanceof CompletionResolver) {
            completionResolvers.put(typeClass, (CompletionResolver<?>) resolver);
        }

        for (String completion : completions) {
            completionStrings.put(completion, (CompletionResolver<?>) resolver);
        }
    }

    public static void register(CompletionResolver<?> resolver, String... completions) {
        for (String completion : completions) {
            completionStrings.put(completion, resolver);
        }
    }

    public static ContextResolver<?> context(Class<?> typeClass) {
        if (typeClass.isArray()) {
            return contextResolvers.get(typeClass.getComponentType());
        }
        return contextResolvers.get(typeClass);
    }

    public static <T> CompletionResolver<T> completion(Class<?> typeClass) {
        return (CompletionResolver<T>) completionResolvers.get(typeClass);
    }

    public static <T> CompletionResolver<T> completion(String name) {
        name = name.startsWith("@") ? name.substring(1) : name;
        return (CompletionResolver<T>) completionStrings.get(name);
    }

    /**
     * @return the completion a {@link Completion} names when it is registered, otherwise one that suggests its
     * {@code |}-separated values
     */
    public static <T> CompletionResolver<T> completion(Completion completion) {
        CompletionResolver<T> registered = completion(completion.value());

        if (registered != null) {
            return registered;
        }

        List<String> inline = inlineValues(completion);

        return (sender, arg) -> inline;
    }

    /**
     * @return the values a {@link Completion} lists itself, or none when it names a registered completion
     */
    public static List<String> inlineValues(Completion completion) {
        if (completion(completion.value()) != null) {
            return List.of();
        }

        return Arrays.stream(completion.value().split("\\|")).map(String::trim).filter(value -> !value.isEmpty()).toList();
    }

    /**
     * Hands over the instance that {@link com.jazzkuh.commandlib.common.annotations.SuggestWith} uses for the
     * resolver's class, for a resolver that can't be made through a no-argument constructor.
     */
    public static void provide(CompletionResolver<?> resolver) {
        completionClasses.put(resolver.getClass(), resolver);
    }

    /**
     * @return the instance handed to {@link #provide} for this class, or a new one made once through its
     * no-argument constructor
     */
    @SuppressWarnings("unchecked")
    public static <T> CompletionResolver<T> completionOf(Class<?> resolverClass) {
        return (CompletionResolver<T>) completionClasses.computeIfAbsent(resolverClass, Resolvers::instantiate);
    }

    private static CompletionResolver<?> instantiate(Class<?> resolverClass) {
        try {
            Constructor<?> constructor = resolverClass.getDeclaredConstructor();
            constructor.setAccessible(true);

            return (CompletionResolver<?>) constructor.newInstance();
        } catch (NoSuchMethodException exception) {
            throw new IllegalStateException(resolverClass.getName() + " has no no-argument constructor, hand an instance to Resolvers.provide first", exception);
        } catch (InstantiationException | IllegalAccessException | InvocationTargetException exception) {
            throw new IllegalStateException("Unable to create " + resolverClass.getName(), exception);
        }
    }

    /**
     * Lets command methods take {@code type} as their sender, made from whoever ran the command by
     * {@code resolver}.
     */
    public static <T> void registerSender(Class<T> type, SenderResolver<? extends T> resolver) {
        senderResolvers.put(type, resolver);
    }

    /**
     * @return the sender as {@code type}: itself when it already is one, else what the sender resolver registered
     * for {@code type} makes of it, or {@code null} when neither works
     */
    public static Object sender(Class<?> type, Object sender) throws CommandException {
        if (type.isInstance(sender)) {
            return sender;
        }

        SenderResolver<?> resolver = senderResolvers.get(type);

        return resolver == null ? null : resolver.resolve(sender);
    }
}
