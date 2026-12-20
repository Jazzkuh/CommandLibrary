package com.jazzkuh.commandlib.common.brigadier;

import com.jazzkuh.commandlib.common.chat.CommandMessage;
import com.jazzkuh.commandlib.common.chat.CommandMessages;
import com.jazzkuh.commandlib.common.AnnotationCommandExecutor;
import com.jazzkuh.commandlib.common.AnnotationCommandImpl;
import com.jazzkuh.commandlib.common.AnnotationCommandParser;
import com.jazzkuh.commandlib.common.AnnotationSubCommand;
import com.jazzkuh.commandlib.common.CommandInput;
import com.jazzkuh.commandlib.common.CommandParameters;
import com.jazzkuh.commandlib.common.CommandResponses;
import com.jazzkuh.commandlib.common.CommandRoot;
import com.jazzkuh.commandlib.common.annotations.Range;
import com.jazzkuh.commandlib.common.exception.CommandErrors;
import com.jazzkuh.commandlib.common.exception.CommandException;
import com.jazzkuh.commandlib.common.exception.ParameterException;
import com.jazzkuh.commandlib.common.exception.PermissionException;
import com.jazzkuh.commandlib.common.resolvers.SuggestionContext;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.*;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.context.ParsedCommandNode;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Logger;
import java.util.stream.Stream;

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
        return this.build(new CommandRoot(command.getCommandName(), List.of(), command, mains, subs));
    }

    public LiteralCommandNode<S> build(CommandRoot command) {
        List<AnnotationSubCommand> mains = command.mainCommands();
        List<AnnotationSubCommand> subs = command.subCommands();

        this.mains = mains;
        Command<S> usage = context -> this.usage(context.getSource(), command, mains, subs);

        List<AnnotationSubCommand> sortedMains = mains.stream()
                .sorted(Comparator.comparing(main -> !this.firstArgumentNative(main)))
                .toList();
        AnnotationSubCommand bareMain = sortedMains.stream().filter(main -> lastRequired(main) == 0).findFirst().orElse(null);

        String ambiguity = AnnotationCommandParser.ambiguityWarning(command.name(), mains, subs, this.platform.isDebug());
        if (ambiguity != null) LOGGER.warning(ambiguity);

        LiteralCommandNode<S> root = LiteralArgumentBuilder.<S>literal(command.name())
                .requires(source -> AnnotationCommandParser.anyPermitted(mains, subs, this.has(source)))
                .executes(bareMain != null ? this.bare(this.run(command, bareMain, new String[0], 0, null), bareMain, usage) : usage)
                .build();
        sortedMains.forEach(main -> this.arguments(root, command, main, usage, new String[main.getMethod().getParameterCount()]));

        for (AnnotationSubCommand sub : subs) {
            labels(sub).forEach(label -> {
                String[] tokens = tokens(label);
                Parameter[] parameters = sub.getMethod().getParameters();
                String[] names = new String[parameters.length];
                CommandNode<S> node = root;
                for (int i = 0; i < tokens.length; i++) {
                    String[] prefix = Arrays.copyOf(tokens, i + 1);
                    boolean runnable = i == tokens.length - 1 && lastRequired(sub) == 0;
                    Command<S> executes = runnable ? this.run(command, sub, names, 0, null) : usage;

                    if (AnnotationCommandParser.isPathArgument(tokens[i])) {
                        int index = sub.pathParameter(AnnotationCommandParser.pathArgumentName(tokens[i]));
                        Parameter parameter = parameters[index];
                        ArgumentType<?> type = this.argumentType(parameter);
                        names[index] = this.uniqueName(node, parameter.getName(), type, sub);

                        RequiredArgumentBuilder<S, ?> argument = RequiredArgumentBuilder.argument(names[index], type);
                        if (!this.isNative(CommandParameters.type(parameter))) argument.suggests(this.pathSuggestions(subs, prefix));
                        node = child(node, argument, executes, !runnable);
                        continue;
                    }

                    LiteralArgumentBuilder<S> literal = LiteralArgumentBuilder.<S>literal(tokens[i])
                            .requires(source -> subs.stream().anyMatch(other -> this.permitted(source, other)
                                    && labels(other).anyMatch(otherLabel -> startsWith(tokens(otherLabel), prefix))));
                    node = child(node, literal, executes, !runnable);
                }
                this.arguments(node, command, sub, usage, names);
            });
        }
        return root;
    }

    /**
     * Adds the arguments typed after a command's path. {@code names} holds the node name of every parameter
     * already given a node, such as the arguments in the path, and gets those of the new ones.
     */
    private void arguments(CommandNode<S> parent, CommandRoot command, AnnotationSubCommand sub, Command<S> usage, String[] names) {
        Method method = sub.getMethod();
        Parameter[] parameters = method.getParameters();
        List<Integer> positional = sub.positional();
        int typed = typedCount(sub);
        int lastRequired = lastRequired(sub);
        boolean main = sub.isMain();

        CommandNode<S> node = parent;
        for (int k = 0; k < typed; k++) {
            Parameter parameter = parameters[positional.get(k)];
            ArgumentType<?> type = this.argumentType(parameter);
            String name = this.uniqueName(node, parameter.getName(), type, sub);
            names[positional.get(k)] = name;

            RequiredArgumentBuilder<S, ?> argument = RequiredArgumentBuilder.argument(name, type);
            if (!this.isNative(CommandParameters.type(parameter))) argument.suggests(this.suggestions(parameter));
            if (k == 0 && main) argument.requires(source -> AnnotationCommandParser.anyMainPermitted(this.mains, this.has(source)));

            boolean runnable = k + 1 >= lastRequired;
            node = child(node, argument, runnable ? this.run(command, sub, names, k + 1, null) : usage, !runnable);
            if (CommandParameters.isGreedy(parameter)) return;
        }

        if (!CommandParameters.hasOptions(method)) return;

        String tail = this.uniqueName(node, "arguments", StringArgumentType.greedyString(), sub);
        List<Integer> slots = positional.subList(typed, positional.size());
        RequiredArgumentBuilder<S, String> argument = RequiredArgumentBuilder.<S, String>argument(tail, StringArgumentType.greedyString())
                .suggests(this.tailSuggestions(method, slots));
        if (typed == 0 && main) argument.requires(source -> AnnotationCommandParser.anyMainPermitted(this.mains, this.has(source)));

        child(node, argument, this.run(command, sub, names, typed, tail), false);
    }

    /**
     * @return how many positional parameters get a typed node of their own. With switches or flags only the
     * leading required ones do, and the rest of the input is one greedy argument read by {@link CommandInput}.
     */
    private static int typedCount(AnnotationSubCommand sub) {
        Method method = sub.getMethod();
        List<Integer> positional = sub.positional();
        if (!CommandParameters.hasOptions(method)) return positional.size();

        Parameter[] parameters = method.getParameters();
        int typed = 0;
        while (typed < positional.size() && !CommandParameters.optional(parameters[positional.get(typed)])
                && !CommandParameters.isGreedy(parameters[positional.get(typed)])) {
            typed++;
        }

        return typed;
    }

    private Command<S> run(CommandRoot command, AnnotationSubCommand sub, String[] names, int present, String tail) {
        Command<S> body = context -> {
            S source = context.getSource();
            try {
                if (!this.permitted(source, sub)) throw new PermissionException(CommandMessages.get(CommandMessage.NO_PERMISSION));

                Method method = sub.getMethod();
                Parameter[] parameters = method.getParameters();
                Object sender = this.platform.unwrap(source);
                if (!parameters[0].getType().isInstance(sender) && parameters[0].getType().isInstance(source)) sender = source;

                Object[] resolved = new Object[parameters.length];
                resolved[0] = AnnotationCommandExecutor.sender(parameters[0], sender);

                for (String argument : sub.pathArguments()) {
                    int index = sub.pathParameter(argument);
                    resolved[index] = this.fromContext(context, parameters[index], names[index]);
                }

                List<Integer> positional = sub.positional();
                for (int k = 0; k < present; k++) {
                    int index = positional.get(k);
                    resolved[index] = this.fromContext(context, parameters[index], names[index]);
                }

                List<Integer> remaining = new ArrayList<>(positional.subList(Math.min(present, positional.size()), positional.size()));
                List<CommandInput.Token> words = tail == null ? List.of() : CommandInput.parse(context.getArgument(tail, String.class));
                CommandInput.resolve(method, remaining, words, resolved);

                Object result = new AnnotationCommandExecutor<>(sub, command.handlerOf(sub)).invokeForResult(resolved);
                CommandResponses.deliver(result, component -> this.platform.sendResponse(source, component),
                        (exception, message) -> this.platform.sendError(source, exception, message));
                return Command.SINGLE_SUCCESS;
            } catch (CommandException exception) {
                String message = CommandErrors.message(exception);
                if (message == null) return this.usage(source, command, command.mainCommands(), command.subCommands());
                this.platform.sendError(source, exception, message);
                return 0;
            }
        };
        return context -> this.platform.execute(context, body);
    }

    private Object fromContext(CommandContext<S> context, Parameter parameter, String name) throws CommandException {
        Class<?> type = CommandParameters.type(parameter);
        if (NATIVE.containsKey(type)) return CommandParameters.present(parameter, context.getArgument(name, type));
        if (this.platform.argumentType(type) != null) return CommandParameters.present(parameter, this.platformArgument(context, name, type));

        String raw = context.getArgument(name, String.class);
        if (type == String.class) return CommandParameters.present(parameter, raw);
        if (type == String[].class) return CommandParameters.present(parameter, raw.split(" "));
        return CommandParameters.present(parameter, AnnotationCommandExecutor.resolveSingle(type, raw));
    }

    private Object platformArgument(CommandContext<S> context, String name, Class<?> type) throws CommandException {
        try {
            return this.platform.argument(context, name, type);
        } catch (CommandSyntaxException exception) {
            throw new ParameterException(exception.getRawMessage().getString());
        }
    }

    /**
     * @return the arguments parsed before the one being suggested for, by name, as typed
     */
    private static <S> Map<String, String> typed(CommandContext<S> context) {
        Map<String, String> typed = new HashMap<>();
        for (ParsedCommandNode<S> parsed : context.getNodes()) {
            if (parsed.getNode() instanceof ArgumentCommandNode<S, ?> argument) {
                typed.put(argument.getName(), parsed.getRange().get(context.getInput()));
            }
        }
        return typed;
    }

    /**
     * Suggests for an argument in the middle of a path. Every subcommand whose path runs through the same node
     * shares it, so it suggests what each of their parameters there would.
     */
    private SuggestionProvider<S> pathSuggestions(List<AnnotationSubCommand> subs, String[] prefix) {
        List<SuggestionProvider<S>> providers = new ArrayList<>();
        int last = prefix.length - 1;

        for (AnnotationSubCommand sub : subs) {
            labels(sub).map(BrigadierTreeBuilder::tokens)
                    .filter(tokens -> startsWith(tokens, prefix) && AnnotationCommandParser.isPathArgument(tokens[last]))
                    .map(tokens -> sub.getMethod().getParameters()[sub.pathParameter(AnnotationCommandParser.pathArgumentName(tokens[last]))])
                    .forEach(parameter -> providers.add(this.suggestions(parameter)));
        }

        return (context, builder) -> {
            for (SuggestionProvider<S> provider : providers) {
                SuggestionsBuilder collected = builder.restart();
                provider.getSuggestions(context, collected).join();
                builder.add(collected);
            }
            return builder.buildFuture();
        };
    }

    private SuggestionProvider<S> suggestions(Parameter parameter) {
        return (context, builder) -> {
            String remaining = builder.getRemaining();
            try {
                Object sender = this.platform.unwrap(context.getSource());
                SuggestionContext typed = new SuggestionContext(sender, typed(context));
                for (String option : AnnotationCommandExecutor.completions(parameter, sender, remaining, typed)) {
                    String suggestion = CommandParameters.isGreedy(parameter) ? option : StringArgumentType.escapeIfRequired(option);
                    if (option.regionMatches(true, 0, remaining, 0, remaining.length())
                            || suggestion.regionMatches(true, 0, remaining, 0, remaining.length())) builder.suggest(suggestion);
                }
            } catch (RuntimeException exception) {
                LOGGER.warning("Completion for argument '" + parameter.getName() + "' failed: " + exception);
            }
            return builder.buildFuture();
        };
    }

    private SuggestionProvider<S> tailSuggestions(Method method, List<Integer> slots) {
        return (context, builder) -> {
            try {
                Object sender = this.platform.unwrap(context.getSource());
                CommandInput.Suggestions suggestions = CommandInput.complete(method, slots, builder.getRemaining(), sender, typed(context));
                SuggestionsBuilder offset = builder.createOffset(builder.getStart() + suggestions.start());

                for (String option : suggestions.options()) {
                    offset.suggest(option.contains(" ") ? "\"" + option.replace("\"", "\\\"") + "\"" : option);
                }

                return offset.buildFuture();
            } catch (RuntimeException exception) {
                LOGGER.warning("Completion for the switches and flags of '" + method.getName() + "' failed: " + exception);
                return builder.buildFuture();
            }
        };
    }

    private int usage(S source, CommandRoot command, List<AnnotationSubCommand> mains, List<AnnotationSubCommand> subs) {
        this.platform.sendUsage(source, AnnotationCommandParser.usageLines(command.name(), mains, subs,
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

    private static <S> CommandNode<S> child(CommandNode<S> parent, ArgumentBuilder<S, ?> builder, Command<S> command, boolean fallback) {
        CommandNode<S> node = builder.build();
        CommandNode<S> existing = parent.getChild(node.getName());
        if (!fallback || existing == null || existing.getCommand() == null) node = builder.executes(command).build();

        parent.addChild(node);
        return parent.getChild(node.getName());
    }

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

    private boolean isNative(Class<?> type) {
        return NATIVE.containsKey(type) || this.platform.argumentType(type) != null;
    }

    private ArgumentType<?> argumentType(Parameter parameter) {
        ArgumentType<?> platformType = this.platform.argumentType(CommandParameters.type(parameter));
        if (platformType != null && !CommandParameters.isGreedy(parameter)) return platformType;

        Range range = parameter.getAnnotation(Range.class);
        if (range != null) {
            ArgumentType<?> ranged = ranged(CommandParameters.type(parameter), range.min(), range.max());
            if (ranged != null) return ranged;
        }

        Supplier<ArgumentType<?>> nativeType = NATIVE.get(CommandParameters.type(parameter));
        if (nativeType != null) return nativeType.get();
        return CommandParameters.isGreedy(parameter) ? StringArgumentType.greedyString() : StringArgumentType.string();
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

    private boolean firstArgumentNative(AnnotationSubCommand sub) {
        Parameter first = AnnotationCommandParser.firstArgument(sub);
        return first != null && !CommandParameters.hasOptions(sub.getMethod()) && this.isNative(CommandParameters.type(first));
    }

    /**
     * @return how many positional parameters it takes to reach the last required one, 0 when none is required
     */
    private static int lastRequired(AnnotationSubCommand sub) {
        Parameter[] parameters = sub.getMethod().getParameters();
        List<Integer> positional = sub.positional();
        for (int k = positional.size() - 1; k >= 0; k--) {
            if (!CommandParameters.optional(parameters[positional.get(k)])) return k + 1;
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
