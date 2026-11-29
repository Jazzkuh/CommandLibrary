package com.jazzkuh.commandlib.common.brigadier;

import com.jazzkuh.commandlib.common.chat.CommandMessage;
import com.jazzkuh.commandlib.common.chat.CommandMessages;
import com.jazzkuh.commandlib.common.AnnotationCommandExecutor;
import com.jazzkuh.commandlib.common.AnnotationCommandImpl;
import com.jazzkuh.commandlib.common.AnnotationCommandParser;
import com.jazzkuh.commandlib.common.AnnotationSubCommand;
import com.jazzkuh.commandlib.common.annotations.Greedy;
import com.jazzkuh.commandlib.common.annotations.Main;
import com.jazzkuh.commandlib.common.annotations.Optional;
import com.jazzkuh.commandlib.common.annotations.Range;
import com.jazzkuh.commandlib.common.exception.CommandErrors;
import com.jazzkuh.commandlib.common.exception.CommandException;
import com.jazzkuh.commandlib.common.exception.PermissionException;
import com.jazzkuh.commandlib.common.resolvers.Resolvers;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.*;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;

import java.lang.reflect.Parameter;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Logger;
import java.util.stream.Stream;

/**
 * Turns an annotated command into a Brigadier tree. Numbers and booleans use native Brigadier types,
 * everything else is a {@code word()} (or greedy string) parsed by the existing {@link Resolvers}.
 */
public final class BrigadierTreeBuilder<S> {
    private static final Logger LOGGER = Logger.getLogger("CommandLibrary");
    private static final Map<Class<?>, Supplier<ArgumentType<?>>> NATIVE = Map.of(
            int.class, IntegerArgumentType::integer, Integer.class, IntegerArgumentType::integer,
            long.class, LongArgumentType::longArg, Long.class, LongArgumentType::longArg,
            double.class, DoubleArgumentType::doubleArg, Double.class, DoubleArgumentType::doubleArg,
            float.class, FloatArgumentType::floatArg, Float.class, FloatArgumentType::floatArg,
            boolean.class, BoolArgumentType::bool, Boolean.class, BoolArgumentType::bool);

    private final BrigadierPlatform<S> platform;
    private List<AnnotationSubCommand> mains = List.of();

    public BrigadierTreeBuilder(BrigadierPlatform<S> platform) {
        this.platform = platform;
    }

    public LiteralCommandNode<S> build(AnnotationCommandImpl command, List<AnnotationSubCommand> mains, List<AnnotationSubCommand> subs) {
        this.mains = mains;
        Command<S> usage = context -> this.usage(context.getSource(), command, mains, subs);

        // Native-typed overloads first: Brigadier takes the first sibling that parses, and word() parses anything.
        List<AnnotationSubCommand> sortedMains = mains.stream()
                .sorted(Comparator.comparing(main -> !firstArgumentNative(main)))
                .toList();
        AnnotationSubCommand bareMain = sortedMains.stream().filter(main -> lastRequired(main) == 0).findFirst().orElse(null);

        String ambiguity = AnnotationCommandParser.ambiguityWarning(command.getCommandName(), mains, subs);
        if (ambiguity != null) LOGGER.warning(ambiguity);

        LiteralCommandNode<S> root = LiteralArgumentBuilder.<S>literal(command.getCommandName())
                .requires(source -> AnnotationCommandParser.anyPermitted(mains, subs, this.has(source)))
                .executes(bareMain != null ? this.bare(this.run(command, bareMain, new String[0], 0, usage), bareMain, usage) : usage)
                .build();
        sortedMains.forEach(main -> this.arguments(root, command, main, usage));

        for (AnnotationSubCommand sub : subs) {
            // Aliases get a copy of the subtree; a redirect would lose executes/suggestions on leaf nodes.
            labels(sub).forEach(label -> {
                String[] tokens = tokens(label);
                CommandNode<S> node = root;
                for (int i = 0; i < tokens.length; i++) {
                    String[] prefix = Arrays.copyOf(tokens, i + 1);
                    boolean runnable = i == tokens.length - 1 && lastRequired(sub) == 0;
                    LiteralArgumentBuilder<S> literal = LiteralArgumentBuilder.<S>literal(tokens[i])
                            .requires(source -> subs.stream().anyMatch(other -> this.permitted(source, other)
                                    && labels(other).anyMatch(otherLabel -> startsWith(tokens(otherLabel), prefix))));
                    node = child(node, literal, runnable ? this.run(command, sub, new String[0], 0, usage) : usage, !runnable);
                }
                this.arguments(node, command, sub, usage);
            });
        }
        return root;
    }

    private void arguments(CommandNode<S> parent, AnnotationCommandImpl command, AnnotationSubCommand sub, Command<S> usage) {
        Parameter[] parameters = sub.getMethod().getParameters();
        int lastRequired = lastRequired(sub);
        String[] names = new String[parameters.length];

        CommandNode<S> node = parent;
        for (int i = 1; i < parameters.length; i++) {
            Parameter parameter = parameters[i];
            ArgumentType<?> type = argumentType(parameter);
            names[i] = this.uniqueName(node, parameter.getName(), type, sub);

            RequiredArgumentBuilder<S, ?> argument = RequiredArgumentBuilder.argument(names[i], type);
            if (!NATIVE.containsKey(parameter.getType())) argument.suggests(this.suggestions(parameter));
            if (i == 1 && sub.getMethod().isAnnotationPresent(Main.class)) argument.requires(source -> AnnotationCommandParser.anyMainPermitted(this.mains, this.has(source)));

            boolean runnable = i >= lastRequired;
            node = child(node, argument, runnable ? this.run(command, sub, names, i, usage) : usage, !runnable);
            if (isGreedy(parameter)) break;
        }
    }

    private Command<S> run(AnnotationCommandImpl command, AnnotationSubCommand sub, String[] names, int present, Command<S> usage) {
        Command<S> body = context -> {
            S source = context.getSource();
            try {
                if (!this.permitted(source, sub)) throw new PermissionException(CommandMessages.get(CommandMessage.NO_PERMISSION));

                Parameter[] parameters = sub.getMethod().getParameters();
                Object sender = this.platform.unwrap(source);
                // Lets methods take the platform source itself (e.g. CommandSourceStack) as well as the unwrapped player.
                if (!parameters[0].getType().isInstance(sender) && parameters[0].getType().isInstance(source)) sender = source;
                // Checked here rather than in requires(), so the console gets a message instead of "Unknown command".
                if (!parameters[0].getType().isInstance(sender)) throw new PermissionException(CommandMessages.get(CommandMessage.WRONG_SENDER, parameters[0].getType().getSimpleName()));

                Object[] resolved = new Object[parameters.length];
                resolved[0] = sender;
                for (int i = 1; i <= present; i++) {
                    resolved[i] = fromContext(context, parameters[i], names[i]);
                }

                new AnnotationCommandExecutor<>(sub, command).invoke(resolved);
                return Command.SINGLE_SUCCESS;
            } catch (CommandException exception) {
                String message = CommandErrors.message(exception);
                if (message == null) return usage.run(context);
                this.platform.sendError(source, exception, message);
                return 0;
            }
        };
        return context -> this.platform.execute(context, body);
    }

    private static Object fromContext(CommandContext<?> context, Parameter parameter, String name) throws CommandException {
        Class<?> type = parameter.getType();
        if (NATIVE.containsKey(type)) return context.getArgument(name, type);

        String raw = context.getArgument(name, String.class);
        if (type == String.class) return raw;
        if (type == String[].class) return raw.split(" "); // ponytail: String[] only; typed arrays if anyone needs them
        return AnnotationCommandExecutor.resolveSingle(type, raw);
    }

    private SuggestionProvider<S> suggestions(Parameter parameter) {
        return (context, builder) -> {
            String remaining = builder.getRemaining();
            // Suggestions aren't scheduled like commands, so a resolver can trip over state another thread is changing.
            try {
                for (String option : AnnotationCommandExecutor.completions(parameter, this.platform.unwrap(context.getSource()), remaining)) {
                    String suggestion = isGreedy(parameter) ? option : StringArgumentType.escapeIfRequired(option);
                    if (option.regionMatches(true, 0, remaining, 0, remaining.length())
                            || suggestion.regionMatches(true, 0, remaining, 0, remaining.length())) builder.suggest(suggestion);
                }
            } catch (RuntimeException exception) {
                LOGGER.warning("Completion for argument '" + parameter.getName() + "' failed: " + exception);
            }
            return builder.buildFuture();
        };
    }

    private int usage(S source, AnnotationCommandImpl command, List<AnnotationSubCommand> mains, List<AnnotationSubCommand> subs) {
        this.platform.sendUsage(source, AnnotationCommandParser.usageLines(command.getCommandName(), mains, subs,
                permission -> this.platform.hasPermission(source, permission)));
        return 0;
    }

    private boolean permitted(S source, AnnotationSubCommand sub) {
        return AnnotationCommandParser.permitted(sub, this.mains, this.has(source));
    }

    private Predicate<String> has(S source) {
        return permission -> this.platform.hasPermission(source, permission);
    }

    private Command<S> bare(Command<S> run, AnnotationSubCommand bareMain, Command<S> usage) {
        return context -> this.permitted(context.getSource(), bareMain) ? run.run(context) : usage.run(context);
    }

    /**
     * Adds the node to the parent, merging with an existing child of the same name (so "team add" and
     * "team remove" share one "team" node). A usage fallback never replaces a real executor already there.
     */
    private static <S> CommandNode<S> child(CommandNode<S> parent, ArgumentBuilder<S, ?> builder, Command<S> command, boolean fallback) {
        CommandNode<S> node = builder.build();
        CommandNode<S> existing = parent.getChild(node.getName());
        if (!fallback || existing == null || existing.getCommand() == null) node = builder.executes(command).build();

        parent.addChild(node);
        return parent.getChild(node.getName());
    }

    /**
     * Brigadier merges children by name, so overloads with the same parameter name but a different type need
     * distinct node names. Siblings with the same type can never both be reached, so that gets a warning.
     */
    private String uniqueName(CommandNode<S> parent, String name, ArgumentType<?> type, AnnotationSubCommand sub) {
        for (CommandNode<S> sibling : parent.getChildren()) {
            if (sibling instanceof ArgumentCommandNode<S, ?> argument && !argument.getName().equals(name) && sameType(argument.getType(), type)) {
                LOGGER.warning("Ambiguous overload in /" + sub.getName() + ": arguments '" + argument.getName() + "' and '" + name
                        + "' have the same type, only the first one will ever run.");
            }
        }

        String unique = name;
        for (int i = 2; parent.getChild(unique) instanceof ArgumentCommandNode<S, ?> existing && !sameType(existing.getType(), type); i++) {
            unique = name + i;
        }
        return unique;
    }

    private static boolean sameType(ArgumentType<?> a, ArgumentType<?> b) {
        if (a.getClass() != b.getClass()) return false;
        return !(a instanceof StringArgumentType string) || string.getType() == ((StringArgumentType) b).getType();
    }

    private static ArgumentType<?> argumentType(Parameter parameter) {
        Range range = parameter.getAnnotation(Range.class);
        if (range != null) {
            ArgumentType<?> ranged = ranged(parameter.getType(), range.min(), range.max());
            if (ranged != null) return ranged;
        }

        Supplier<ArgumentType<?>> nativeType = NATIVE.get(parameter.getType());
        if (nativeType != null) return nativeType.get();
        return isGreedy(parameter) ? StringArgumentType.greedyString() : StringArgumentType.string();
    }

    private static ArgumentType<?> ranged(Class<?> type, double min, double max) {
        if (type == int.class || type == Integer.class) {
            return IntegerArgumentType.integer((int) Math.max(Integer.MIN_VALUE, Math.ceil(min)), (int) Math.min(Integer.MAX_VALUE, Math.floor(max)));
        }
        if (type == long.class || type == Long.class) {
            return LongArgumentType.longArg((long) Math.max(Long.MIN_VALUE, Math.ceil(min)), (long) Math.min(Long.MAX_VALUE, Math.floor(max)));
        }
        if (type == double.class || type == Double.class) return DoubleArgumentType.doubleArg(min, max);
        if (type == float.class || type == Float.class) {
            return FloatArgumentType.floatArg((float) Math.max(-Float.MAX_VALUE, min), (float) Math.min(Float.MAX_VALUE, max));
        }
        return null;
    }

    private static boolean isGreedy(Parameter parameter) {
        return parameter.getType().isArray() || (parameter.isAnnotationPresent(Greedy.class) && parameter.getType() == String.class);
    }

    private static boolean firstArgumentNative(AnnotationSubCommand sub) {
        Parameter[] parameters = sub.getMethod().getParameters();
        return parameters.length > 1 && NATIVE.containsKey(parameters[1].getType());
    }

    /**
     * @return index of the last non-@Optional parameter, or 0 when every argument is optional.
     */
    private static int lastRequired(AnnotationSubCommand sub) {
        Parameter[] parameters = sub.getMethod().getParameters();
        for (int i = parameters.length - 1; i > 0; i--) {
            if (!parameters[i].isAnnotationPresent(Optional.class)) return i;
        }
        return 0;
    }

    private static Stream<String> labels(AnnotationSubCommand sub) {
        return sub.labels().stream();
    }

    private static String[] tokens(String label) {
        return label.trim().split("\\s+");
    }

    private static boolean startsWith(String[] tokens, String[] prefix) {
        return tokens.length >= prefix.length && Arrays.equals(tokens, 0, prefix.length, prefix, 0, prefix.length);
    }
}
