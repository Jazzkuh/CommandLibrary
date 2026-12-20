package com.jazzkuh.commandlib.minestom;

import com.jazzkuh.commandlib.common.chat.CommandMessage;
import com.jazzkuh.commandlib.common.chat.CommandMessages;
import com.jazzkuh.commandlib.common.*;
import com.jazzkuh.commandlib.common.chat.FormattingProvider;
import com.jazzkuh.commandlib.common.annotations.Range;
import com.jazzkuh.commandlib.common.exception.CommandErrors;
import com.jazzkuh.commandlib.common.exception.CommandException;
import com.jazzkuh.commandlib.common.exception.PermissionException;
import com.jazzkuh.commandlib.common.resolvers.SuggestionContext;
import com.jazzkuh.commandlib.minestom.terminal.LoggingConsoleSender;
import com.jazzkuh.commandlib.minestom.utils.permission.Permissable;
import net.kyori.adventure.text.logger.slf4j.ComponentLogger;
import net.minestom.server.command.CommandManager;
import net.minestom.server.command.CommandSender;
import net.minestom.server.command.ConsoleSender;
import net.minestom.server.command.builder.Command;
import net.minestom.server.command.builder.CommandContext;
import net.minestom.server.command.builder.CommandSyntax;
import net.minestom.server.command.builder.condition.CommandCondition;
import net.minestom.server.command.builder.arguments.Argument;
import net.minestom.server.command.builder.arguments.ArgumentStringArray;
import net.minestom.server.command.builder.arguments.ArgumentType;
import net.minestom.server.command.builder.arguments.number.ArgumentDouble;
import net.minestom.server.command.builder.arguments.number.ArgumentFloat;
import net.minestom.server.command.builder.arguments.number.ArgumentInteger;
import net.minestom.server.command.builder.arguments.number.ArgumentLong;
import net.minestom.server.command.builder.suggestion.SuggestionEntry;
import net.minestom.server.entity.Player;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.*;
import java.util.function.Function;

public class AnnotationCommand extends Command implements AnnotationCommandImpl {
    private static final ComponentLogger LOGGER = ComponentLogger.logger("CommandLibrary");
    private static final Map<Class<?>, Function<String, Argument<?>>> NATIVE = Map.of(
            int.class, ArgumentType::Integer, Integer.class, ArgumentType::Integer,
            long.class, ArgumentType::Long, Long.class, ArgumentType::Long,
            double.class, ArgumentType::Double, Double.class, ArgumentType::Double,
            float.class, ArgumentType::Float, Float.class, ArgumentType::Float,
            boolean.class, ArgumentType::Boolean, Boolean.class, ArgumentType::Boolean);

    protected String commandName;
    protected final List<AnnotationSubCommand> mainCommands = new ArrayList<>();
    protected final List<AnnotationSubCommand> subCommands = new ArrayList<>();
    protected Object handler = this;
    protected CommandRoot root;
    private Command hidden;

    public AnnotationCommand(String commandName) {
        super(commandName);
        this.commandName = commandName;
        this.init(CommandRoot.of(this, commandName));
    }

    public AnnotationCommand() {
        super("__annotation_command__");
        if (!this.getClass().isAnnotationPresent(com.jazzkuh.commandlib.common.annotations.Command.class)) {
            throw new IllegalArgumentException("AnnotationCommand needs to have a @Command annotation!");
        }

        this.commandName = this.getClass().getAnnotation(com.jazzkuh.commandlib.common.annotations.Command.class).value();
        this.init(CommandRoot.of(this, this.commandName));
    }

    /**
     * Makes the command for one root of a handler, which may be any object; see
     * {@link MinestomCommandLoader#register(CommandManager, Object)}.
     */
    public AnnotationCommand(CommandRoot root) {
        super(root.name());
        this.commandName = root.name();
        this.handler = root.handler();
        this.init(root);
    }

    private void init(CommandRoot root) {
        this.root = root;
        this.mainCommands.addAll(root.mainCommands());
        this.subCommands.addAll(root.subCommands());
        String ambiguity = AnnotationCommandParser.ambiguityWarning(this.commandName, this.mainCommands, this.subCommands, MinestomCommandLoader.isDebug());
        if (ambiguity != null) LOGGER.warn(ambiguity);

        List<String> allAliases = root.rootAliases();
        setCommandField("name", this.commandName);
        setCommandField("aliases", allAliases.toArray(new String[0]));
        List<String> names = new ArrayList<>(List.of(this.commandName));
        names.addAll(allAliases);
        setCommandField("names", names.toArray(new String[0]));

        for (AnnotationSubCommand sub : this.subCommands) {
            for (String label : sub.visibleLabels()) this.addSyntaxes(sub, AnnotationCommandParser.tokens(label), false);
            for (String label : sub.getHiddenAliases()) this.addSyntaxes(sub, AnnotationCommandParser.tokens(label), true);
        }
        for (List<String> prefix : AnnotationCommandParser.hiddenPrefixes(this.subCommands)) {
            Argument<?>[] literals = literals(prefix).toArray(new Argument<?>[0]);
            if (this.getSyntaxes().stream().noneMatch(syntax -> Arrays.equals(syntax.getArguments(), literals))) {
                this.addConditionalSyntax((sender, input) -> input != null, (sender, context) -> this.formatUsage(sender), literals);
            }
        }
        this.mainCommands.stream()
                .sorted(Comparator.comparing(main -> !firstArgumentNative(main)))
                .forEach(main -> this.addSyntaxes(main, new String[0], false));

        AnnotationSubCommand bareMain = this.mainCommands.stream().filter(main -> lastRequired(main) == 0).findFirst().orElse(null);
        setDefaultExecutor((sender, context) -> {
            boolean bare = bareMain != null && !context.getInput().trim().contains(" ");
            if (bare && (this.permitted(sender, bareMain) || !this.anyPermitted(sender))) this.execute(sender, context, bareMain, new Argument<?>[0], 0, null);
            else this.formatUsage(sender);
        });

        boolean allMainCommandsHavePermissions = !this.mainCommands.isEmpty() &&
                this.mainCommands.stream().allMatch(cmd -> cmd.getPermission() != null);
        if (allMainCommandsHavePermissions) setCondition((sender, input) -> this.anyPermitted(sender));
    }

    private void addSyntaxes(AnnotationSubCommand sub, String[] path, boolean hidden) {
        Method method = sub.getMethod();
        Parameter[] parameters = method.getParameters();
        List<Integer> positional = sub.positional();
        int typed = typedCount(sub);
        int lastRequired = lastRequired(sub);
        Argument<?>[] arguments = new Argument<?>[parameters.length];
        List<Argument<?>> prefix = new ArrayList<>();

        for (int i = 0; i < path.length; i++) {
            if (!AnnotationCommandParser.isPathArgument(path[i])) {
                prefix.add(ArgumentType.Literal(path[i]));
                continue;
            }

            int index = sub.pathParameter(AnnotationCommandParser.pathArgumentName(path[i]));
            arguments[index] = this.pathArgument(parameters[index], Arrays.copyOf(path, i + 1), previous(parameters, arguments));
            prefix.add(arguments[index]);
        }

        List<Argument<?>> syntax = new ArrayList<>(prefix);
        CommandCondition condition = (sender, input) -> (!hidden || input != null) && this.permitted(sender, sub);

        for (int k = 0; k <= typed; k++) {
            if (k >= lastRequired && !syntax.isEmpty()) {
                Argument<?>[] present = arguments.clone();
                int count = k;
                this.addConditionalSyntax(condition, (sender, context) -> this.execute(sender, context, sub, present, count, null), syntax.toArray(new Argument<?>[0]));
            }
            if (k == typed || (k > 0 && CommandParameters.isGreedy(parameters[positional.get(k - 1)]))) break;

            int index = positional.get(k);
            arguments[index] = this.argument(parameters[index], previous(parameters, arguments));
            syntax.add(arguments[index]);
        }

        if (!CommandParameters.hasOptions(method)) return;

        ArgumentStringArray tail = ArgumentType.StringArray("arguments");
        List<Integer> slots = positional.subList(typed, positional.size());
        int before = prefix.size() + typed + 1;
        Map<String, Argument<?>> previous = previous(parameters, arguments);
        tail.setSuggestionCallback((sender, context, suggestion) -> {
            String input = afterWords(suggestion.getInput().replace("\u0000", ""), before);
            for (String option : CommandInput.complete(method, slots, input, sender, typed(context, previous)).options()) suggestion.addEntry(new SuggestionEntry(option));
        });

        syntax.add(tail);
        Argument<?>[] present = arguments.clone();
        this.addConditionalSyntax(condition, (sender, context) -> this.execute(sender, context, sub, present, typed, tail), syntax.toArray(new Argument<?>[0]));
    }

    /**
     * @return the input after its first {@code count} words and the space that follows them
     */
    private static String afterWords(String input, int count) {
        int i = 0;
        for (int word = 0; word < count; word++) {
            while (i < input.length() && input.charAt(i) == ' ') i++;
            while (i < input.length() && input.charAt(i) != ' ') i++;
        }
        return i < input.length() ? input.substring(i + 1) : "";
    }

    /**
     * @return how many positional parameters get an argument of their own. With switches or flags only the
     * leading required ones do, and the rest of the input is one string array read by {@link CommandInput}.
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

    private static Argument<?> ranged(Argument<?> argument, Range range) {
        if (range == null) return argument;
        double min = range.min();
        double max = range.max();
        switch (argument) {
            case ArgumentInteger integer -> {
                if (min > Integer.MIN_VALUE) integer.min((int) Math.ceil(min));
                if (max < Integer.MAX_VALUE) integer.max((int) Math.floor(max));
            }
            case ArgumentLong number -> {
                if (min > Long.MIN_VALUE) number.min((long) Math.ceil(min));
                if (max < Long.MAX_VALUE) number.max((long) Math.floor(max));
            }
            case ArgumentDouble number -> {
                if (min > -Double.MAX_VALUE) number.min(min);
                if (max < Double.MAX_VALUE) number.max(max);
            }
            case ArgumentFloat number -> {
                if (min > -Float.MAX_VALUE) number.min((float) min);
                if (max < Float.MAX_VALUE) number.max((float) max);
            }
            default -> {
            }
        }
        return argument;
    }

    /**
     * @return the arguments made so far, by parameter name
     */
    private static Map<String, Argument<?>> previous(Parameter[] parameters, Argument<?>[] arguments) {
        Map<String, Argument<?>> previous = new LinkedHashMap<>();
        for (int i = 1; i < arguments.length; i++) {
            if (arguments[i] != null) previous.put(parameters[i].getName(), arguments[i]);
        }
        return previous;
    }

    /**
     * @return what was typed for the earlier arguments, by parameter name
     */
    private static Map<String, String> typed(CommandContext context, Map<String, Argument<?>> previous) {
        Map<String, String> typed = new HashMap<>();
        previous.forEach((name, argument) -> {
            String raw = context.getRaw(argument);
            if (raw != null) typed.put(name, raw);
        });
        return typed;
    }

    /**
     * Makes the argument for a word in the middle of a path. Minestom shares it between every subcommand whose
     * path runs through it, so it suggests what each of their parameters there would.
     */
    private Argument<?> pathArgument(Parameter parameter, String[] prefix, Map<String, Argument<?>> previous) {
        Argument<?> argument = this.argument(parameter, previous);
        if (NATIVE.containsKey(CommandParameters.type(parameter))) return argument;

        int last = prefix.length - 1;
        List<Parameter> sharing = new ArrayList<>();
        for (AnnotationSubCommand sub : this.subCommands) {
            for (String label : sub.labels()) {
                String[] tokens = AnnotationCommandParser.tokens(label);
                if (AnnotationCommandParser.startsWith(tokens, prefix) && AnnotationCommandParser.isPathArgument(tokens[last])) {
                    sharing.add(sub.getMethod().getParameters()[sub.pathParameter(AnnotationCommandParser.pathArgumentName(tokens[last]))]);
                }
            }
        }

        return argument.setSuggestionCallback((sender, context, suggestion) -> {
            String input = suggestion.getInput().replace("\u0000", "");
            String partial = input.substring(input.lastIndexOf(' ') + 1);
            SuggestionContext typed = new SuggestionContext(sender, typed(context, previous));
            Set<String> options = new LinkedHashSet<>();
            for (Parameter shared : sharing) options.addAll(AnnotationCommandExecutor.completions(shared, sender, partial, typed));
            for (String option : options) {
                if (option.regionMatches(true, 0, partial, 0, partial.length())) suggestion.addEntry(new SuggestionEntry(option));
            }
        });
    }

    private Argument<?> argument(Parameter parameter, Map<String, Argument<?>> previous) {
        Function<String, Argument<?>> nativeType = NATIVE.get(CommandParameters.type(parameter));
        if (nativeType != null) return ranged(nativeType.apply(parameter.getName()), parameter.getAnnotation(Range.class));
        if (CommandParameters.isGreedy(parameter)) return ArgumentType.StringArray(parameter.getName());

        return ArgumentType.Word(parameter.getName()).setSuggestionCallback((sender, context, suggestion) -> {
            String input = suggestion.getInput().replace("\u0000", "");
            String partial = input.substring(input.lastIndexOf(' ') + 1);
            SuggestionContext typed = new SuggestionContext(sender, typed(context, previous));
            for (String option : AnnotationCommandExecutor.completions(parameter, sender, partial, typed)) {
                if (option.regionMatches(true, 0, partial, 0, partial.length())) suggestion.addEntry(new SuggestionEntry(option));
            }
        });
    }

    private void execute(CommandSender commandSender, CommandContext context, AnnotationSubCommand sub, Argument<?>[] arguments, int present, ArgumentStringArray tail) {
        CommandSender sender = commandSender instanceof ConsoleSender ? new LoggingConsoleSender() : commandSender;
        if (sender instanceof Player player && MinestomCommandLoader.isDebug()) {
            LOGGER.info("Command executed by {}: {}", player.getUsername(), context.getInput());
        }

        try {
            if (!permitted(sender, sub)) throw new PermissionException(CommandMessages.get(CommandMessage.NO_PERMISSION));

            Method method = sub.getMethod();
            Parameter[] parameters = method.getParameters();
            Object[] resolved = new Object[parameters.length];
            resolved[0] = AnnotationCommandExecutor.sender(parameters[0], sender);

            for (String argument : sub.pathArguments()) {
                int index = sub.pathParameter(argument);
                resolved[index] = fromContext(context, parameters[index], arguments[index]);
            }

            List<Integer> positional = sub.positional();
            for (int k = 0; k < present; k++) {
                int index = positional.get(k);
                resolved[index] = fromContext(context, parameters[index], arguments[index]);
            }

            List<Integer> remaining = new ArrayList<>(positional.subList(Math.min(present, positional.size()), positional.size()));
            List<CommandInput.Token> words = tail == null ? List.of() : CommandInput.parse(String.join(" ", context.get(tail)));
            CommandInput.resolve(method, remaining, words, resolved);

            Object result = new AnnotationCommandExecutor<>(sub, this.handlerOf(sub)).invokeForResult(resolved);
            CommandResponses.deliver(result, sender::sendMessage, (exception, message) -> sendError(sender, exception, message));
        } catch (CommandException commandException) {
            String message = CommandErrors.message(commandException);
            if (message == null) this.formatUsage(sender);
            else sendError(sender, commandException, message);
        }
    }

    private static void sendError(CommandSender sender, CommandException exception, String message) {
        sender.sendMessage(FormattingProvider.orDefault(MinestomCommandLoader.getFormattingProvider()).formatError(exception, message));
    }

    private static Object fromContext(CommandContext context, Parameter parameter, Argument<?> argument) throws CommandException {
        Object value = context.get(argument);
        Class<?> type = CommandParameters.type(parameter);
        if (value instanceof String[] array) return CommandParameters.present(parameter, type == String.class ? String.join(" ", array) : array);
        if (NATIVE.containsKey(type) || type == String.class) return CommandParameters.present(parameter, value);
        return CommandParameters.present(parameter, AnnotationCommandExecutor.resolveSingle(type, (String) value));
    }

    private boolean permitted(CommandSender sender, AnnotationSubCommand sub) {
        return AnnotationCommandParser.permitted(sub, this.mainCommands, permissable(sender)::hasPermission);
    }

    private boolean anyPermitted(CommandSender sender) {
        return AnnotationCommandParser.anyPermitted(this.mainCommands, this.subCommands, permissable(sender)::hasPermission);
    }

    private static Permissable permissable(CommandSender sender) {
        return new Permissable(sender instanceof Player player ? player.getUuid() : null);
    }

    private static List<Argument<?>> literals(List<String> tokens) {
        List<Argument<?>> literals = new ArrayList<>();
        for (String token : tokens) literals.add(ArgumentType.Literal(token));
        return literals;
    }

    private static boolean firstArgumentNative(AnnotationSubCommand sub) {
        Parameter first = AnnotationCommandParser.firstArgument(sub);
        return first != null && !CommandParameters.hasOptions(sub.getMethod()) && NATIVE.containsKey(CommandParameters.type(first));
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

    private void setCommandField(String fieldName, Object value) {
        try {
            Field field = Command.class.getDeclaredField(fieldName);
            field.setAccessible(true);
            field.set(this, value);
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Unable to set Command." + fieldName, exception);
        }
    }

    @Override
    public String getCommandName() {
        return this.commandName;
    }

    public void register(CommandManager commandManager) {
        try {
            commandManager.register(this);
            List<String> hiddenAliases = AnnotationCommandParser.hiddenRootAliases(this.mainCommands);
            if (!hiddenAliases.isEmpty()) {
                this.hidden = this.hiddenCommand(hiddenAliases);
                commandManager.register(this.hidden);
            }

            if (MinestomCommandLoader.isDebug()) {
                LOGGER.info("Registered command: {}", this.getCommandName());
                if (this.getAliases().length > 0) {
                    LOGGER.info("- Registered aliases: {}", String.join(", ", this.getAliases()));
                }
                if (!hiddenAliases.isEmpty()) {
                    LOGGER.info("- Registered hidden aliases: {}", String.join(", ", hiddenAliases));
                }
            }
        } catch (Exception exception) {
            LOGGER.info("Unable to register command: {}", this.getCommandName());
        }
    }

    /**
     * Removes this command, and its hidden aliases, from the command manager it was registered with.
     */
    public void unregister(CommandManager commandManager) {
        commandManager.unregister(this);

        if (this.hidden != null) {
            commandManager.unregister(this.hidden);
            this.hidden = null;
        }
    }

    /**
     * @return the object whose methods this command runs: the command itself, or the handler it was made for
     */
    public Object getHandler() {
        return this.handler;
    }

    /**
     * @return the object whose method runs {@code command}, which for a root built from several classes is the
     * one that declares it
     */
    protected Object handlerOf(AnnotationSubCommand command) {
        return this.root == null ? this.handler : this.root.handlerOf(command);
    }

    private Command hiddenCommand(List<String> names) {
        Command hidden = new Command(names.get(0), names.subList(1, names.size()).toArray(new String[0]));
        CommandCondition condition = this.getCondition();
        hidden.setCondition((sender, input) -> input != null && (condition == null || condition.canUse(sender, input)));
        hidden.setDefaultExecutor(this.getDefaultExecutor());
        for (CommandSyntax syntax : this.getSyntaxes()) {
            hidden.addConditionalSyntax(syntax.getCommandCondition(), syntax.getExecutor(), syntax.getArguments());
        }
        return hidden;
    }

    public void formatUsage(CommandSender sender) {
        Permissable permissable = permissable(sender);
        List<String> usageMessages = AnnotationCommandParser.usageLines(this.getCommandName(), this.mainCommands, this.subCommands, permissable::hasPermission);
        FormattingProvider.usage(MinestomCommandLoader.getFormattingProvider(), usageMessages).forEach(sender::sendMessage);
    }
}
