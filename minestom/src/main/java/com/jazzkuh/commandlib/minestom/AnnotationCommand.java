package com.jazzkuh.commandlib.minestom;

import com.jazzkuh.commandlib.common.chat.CommandMessage;
import com.jazzkuh.commandlib.common.chat.CommandMessages;
import com.jazzkuh.commandlib.common.*;
import com.jazzkuh.commandlib.common.chat.FormattingProvider;
import com.jazzkuh.commandlib.common.annotations.Greedy;
import com.jazzkuh.commandlib.common.annotations.Main;
import com.jazzkuh.commandlib.common.annotations.Optional;
import com.jazzkuh.commandlib.common.annotations.Range;
import com.jazzkuh.commandlib.common.annotations.Subcommand;
import com.jazzkuh.commandlib.common.exception.CommandErrors;
import com.jazzkuh.commandlib.common.exception.CommandException;
import com.jazzkuh.commandlib.common.exception.PermissionException;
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
import net.minestom.server.command.builder.arguments.ArgumentType;
import net.minestom.server.command.builder.arguments.number.ArgumentDouble;
import net.minestom.server.command.builder.arguments.number.ArgumentFloat;
import net.minestom.server.command.builder.arguments.number.ArgumentInteger;
import net.minestom.server.command.builder.arguments.number.ArgumentLong;
import net.minestom.server.command.builder.suggestion.SuggestionEntry;
import net.minestom.server.entity.Player;

import java.lang.reflect.Field;
import java.lang.reflect.Parameter;
import java.util.*;
import java.util.function.Function;

/**
 * Registers one native Minestom syntax per annotated method (and per optional-argument count), so the client gets
 * a typed command tree with highlighting and validation. Mirrors the mapping of BrigadierTreeBuilder.
 */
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

    public AnnotationCommand(String commandName) {
        super(commandName);
        this.commandName = commandName;
        this.init();
    }

    public AnnotationCommand() {
        super("__annotation_command__");
        if (!this.getClass().isAnnotationPresent(com.jazzkuh.commandlib.common.annotations.Command.class)) {
            throw new IllegalArgumentException("AnnotationCommand needs to have a @Command annotation!");
        }

        this.commandName = this.getClass().getAnnotation(com.jazzkuh.commandlib.common.annotations.Command.class).value();
        this.init();
    }

    private void init() {
        this.mainCommands.addAll(AnnotationCommandParser.parseAll(this, Main.class));
        this.subCommands.addAll(AnnotationCommandParser.parseAll(this, Subcommand.class));
        String ambiguity = AnnotationCommandParser.ambiguityWarning(this.commandName, this.mainCommands, this.subCommands);
        if (ambiguity != null) LOGGER.warn(ambiguity);

        List<String> allAliases = AnnotationCommandParser.rootAliases(this.mainCommands);
        // ponytail: the no-arg constructor only learns its name from getClass(), which can't run before super().
        setCommandField("name", this.commandName);
        setCommandField("aliases", allAliases.toArray(new String[0]));
        List<String> names = new ArrayList<>(List.of(this.commandName));
        names.addAll(allAliases);
        setCommandField("names", names.toArray(new String[0]));

        // Literals first so "/cmd reload" beats a @Main(String); native-typed overloads before word ones.
        for (AnnotationSubCommand sub : this.subCommands) {
            for (String label : sub.visibleLabels()) this.addSyntaxes(sub, literals(List.of(AnnotationCommandParser.tokens(label))), false);
            for (String label : sub.getHiddenAliases()) this.addSyntaxes(sub, literals(List.of(AnnotationCommandParser.tokens(label))), true);
        }
        for (List<String> prefix : AnnotationCommandParser.hiddenPrefixes(this.subCommands)) {
            Argument<?>[] literals = literals(prefix).toArray(new Argument<?>[0]);
            if (this.getSyntaxes().stream().noneMatch(syntax -> Arrays.equals(syntax.getArguments(), literals))) {
                this.addConditionalSyntax((sender, input) -> input != null, (sender, context) -> this.formatUsage(sender), literals);
            }
        }
        this.mainCommands.stream()
                .sorted(Comparator.comparing(main -> !firstArgumentNative(main)))
                .forEach(main -> this.addSyntaxes(main, List.of(), false));

        AnnotationSubCommand bareMain = this.mainCommands.stream().filter(main -> lastRequired(main) == 0).findFirst().orElse(null);
        setDefaultExecutor((sender, context) -> {
            // Called for the bare command and for input that matches no syntax.
            boolean bare = bareMain != null && !context.getInput().trim().contains(" ");
            if (bare && (this.permitted(sender, bareMain) || !this.anyPermitted(sender))) this.execute(sender, context, bareMain, new Argument<?>[1]);
            else this.formatUsage(sender);
        });

        boolean allMainCommandsHavePermissions = !this.mainCommands.isEmpty() &&
                this.mainCommands.stream().allMatch(cmd -> cmd.getPermission() != null);
        if (allMainCommandsHavePermissions) setCondition((sender, input) -> this.anyPermitted(sender));
    }

    /**
     * One syntax per allowed argument count: all required arguments, then each trailing @Optional one by one.
     */
    private void addSyntaxes(AnnotationSubCommand sub, List<Argument<?>> prefix, boolean hidden) {
        Parameter[] parameters = sub.getMethod().getParameters();
        Argument<?>[] arguments = new Argument<?>[parameters.length];
        List<Argument<?>> syntax = new ArrayList<>(prefix);

        for (int i = 1; i <= parameters.length; i++) {
            if (i - 1 >= lastRequired(sub) && !syntax.isEmpty()) {
                Argument<?>[] present = Arrays.copyOf(arguments, i);
                this.addConditionalSyntax((sender, input) -> (!hidden || input != null) && permitted(sender, sub),
                        (sender, context) -> this.execute(sender, context, sub, present), syntax.toArray(new Argument<?>[0]));
            }
            if (i == parameters.length || (i > 1 && isGreedy(parameters[i - 1]))) break;

            arguments[i] = this.argument(parameters[i]);
            syntax.add(arguments[i]);
        }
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

    private Argument<?> argument(Parameter parameter) {
        Function<String, Argument<?>> nativeType = NATIVE.get(parameter.getType());
        if (nativeType != null) return ranged(nativeType.apply(parameter.getName()), parameter.getAnnotation(Range.class));
        if (isGreedy(parameter)) return ArgumentType.StringArray(parameter.getName());

        return ArgumentType.Word(parameter.getName()).setSuggestionCallback((sender, context, suggestion) -> {
            String input = suggestion.getInput().replace("\u0000", "");
            String partial = input.substring(input.lastIndexOf(' ') + 1);
            for (String option : AnnotationCommandExecutor.completions(parameter, sender, partial)) {
                if (option.regionMatches(true, 0, partial, 0, partial.length())) suggestion.addEntry(new SuggestionEntry(option));
            }
        });
    }

    private void execute(CommandSender sender, CommandContext context, AnnotationSubCommand sub, Argument<?>[] arguments) {
        if (sender instanceof ConsoleSender) sender = new LoggingConsoleSender();
        if (sender instanceof Player player && MinestomCommandLoader.isDebug()) {
            LOGGER.info("Command executed by {}: {}", player.getUsername(), context.getInput());
        }

        try {
            if (!permitted(sender, sub)) throw new PermissionException(CommandMessages.get(CommandMessage.NO_PERMISSION));

            Parameter[] parameters = sub.getMethod().getParameters();
            if (!parameters[0].getType().isInstance(sender)) throw new PermissionException(CommandMessages.get(CommandMessage.WRONG_SENDER, parameters[0].getType().getSimpleName()));

            Object[] resolved = new Object[parameters.length];
            resolved[0] = sender;
            for (int i = 1; i < arguments.length; i++) {
                resolved[i] = fromContext(context, parameters[i], arguments[i]);
            }
            new AnnotationCommandExecutor<>(sub, this).invoke(resolved);
        } catch (CommandException commandException) {
            String message = CommandErrors.message(commandException);
            if (message == null) this.formatUsage(sender);
            else sender.sendMessage(FormattingProvider.orDefault(MinestomCommandLoader.getFormattingProvider()).formatError(commandException, message));
        }
    }

    private static Object fromContext(CommandContext context, Parameter parameter, Argument<?> argument) throws CommandException {
        Object value = context.get(argument);
        Class<?> type = parameter.getType();
        if (value instanceof String[] array) return type == String.class ? String.join(" ", array) : array;
        if (NATIVE.containsKey(type) || type == String.class) return value;
        return AnnotationCommandExecutor.resolveSingle(type, (String) value);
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
            if (!hiddenAliases.isEmpty()) commandManager.register(this.hiddenCommand(hiddenAliases));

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
