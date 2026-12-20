package com.jazzkuh.commandlib.common;

import com.jazzkuh.commandlib.common.chat.CommandMessage;
import com.jazzkuh.commandlib.common.chat.CommandMessages;
import com.jazzkuh.commandlib.common.annotations.*;
import com.jazzkuh.commandlib.common.resolvers.Resolvers;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.*;
import java.util.function.Predicate;

public class AnnotationCommandParser {
    private static final Set<Class<?>> LITERAL_SAFE = Set.of(int.class, Integer.class, long.class, Long.class, double.class, Double.class,
            float.class, Float.class, boolean.class, Boolean.class);

    public static List<AnnotationSubCommand> parseAll(AnnotationCommandImpl baseCommand, Class<? extends Annotation> annotation) {
        return Arrays.stream(baseCommand.getClass().getMethods())
                .filter(method -> method.isAnnotationPresent(annotation))
                .map(method -> parse(baseCommand, method))
                .toList();
    }

    public static List<String> usageLines(String commandName, List<AnnotationSubCommand> mainCommands,
                                          List<AnnotationSubCommand> subCommands, Predicate<String> hasPermission) {
        List<String> lines = new ArrayList<>();
        for (AnnotationSubCommand mainCommand : mainCommands) {
            if (mainCommand.getPermission() == null || hasPermission.test(mainCommand.getPermission())) {
                lines.add(CommandMessages.get(CommandMessage.USAGE_LINE, "/" + commandName + mainCommand.getUsage(), mainCommand.getDescription()));
            }
        }

        for (AnnotationSubCommand subCommand : subCommands) {
            if (permitted(subCommand, mainCommands, hasPermission)) {
                lines.add(CommandMessages.get(CommandMessage.USAGE_LINE, "/" + commandName + " " + subCommand.getName() + subCommand.getUsage(), subCommand.getDescription()));
            }
        }
        return lines;
    }

    public static boolean permitted(AnnotationSubCommand command, List<AnnotationSubCommand> mainCommands, Predicate<String> hasPermission) {
        if (command.getPermission() != null) return hasPermission.test(command.getPermission());
        if (command.isMain()) return true;
        return anyMainPermitted(mainCommands, hasPermission);
    }

    public static boolean anyMainPermitted(List<AnnotationSubCommand> mainCommands, Predicate<String> hasPermission) {
        return mainCommands.isEmpty() || mainCommands.stream().anyMatch(main -> main.getPermission() == null || hasPermission.test(main.getPermission()));
    }

    public static boolean anyPermitted(List<AnnotationSubCommand> mainCommands, List<AnnotationSubCommand> subCommands, Predicate<String> hasPermission) {
        return anyMainPermitted(mainCommands, hasPermission)
                || subCommands.stream().anyMatch(sub -> sub.getPermission() != null && hasPermission.test(sub.getPermission()));
    }

    public static List<String> rootAliases(List<AnnotationSubCommand> mainCommands) {
        return mainCommands.stream().flatMap(main -> main.getAliases().stream()).distinct().toList();
    }

    public static List<String> hiddenRootAliases(List<AnnotationSubCommand> mainCommands) {
        return mainCommands.stream().flatMap(main -> main.getHiddenAliases().stream()).distinct().toList();
    }

    public static List<List<String>> hiddenPrefixes(List<AnnotationSubCommand> subCommands) {
        List<String[]> visible = subCommands.stream().flatMap(sub -> sub.visibleLabels().stream()).map(AnnotationCommandParser::tokens).toList();
        Set<List<String>> prefixes = new LinkedHashSet<>();
        for (AnnotationSubCommand subCommand : subCommands) {
            for (String hidden : subCommand.getHiddenAliases()) {
                String[] tokens = tokens(hidden);
                for (int length = 1; length <= tokens.length; length++) {
                    String[] prefix = Arrays.copyOf(tokens, length);
                    if (visible.stream().noneMatch(label -> startsWith(label, prefix))) {
                        prefixes.add(List.of(prefix));
                        break;
                    }
                }
            }
        }
        return new ArrayList<>(prefixes);
    }

    public static String ambiguityWarning(String commandName, List<AnnotationSubCommand> mainCommands, List<AnnotationSubCommand> subCommands) {
        return ambiguityWarning(commandName, mainCommands, subCommands, true);
    }

    /**
     * Warns when a subcommand's name can be typed as the first argument of a main command, which then never
     * reaches it. A clash with a fixed value the argument accepts, such as an enum constant or a
     * {@link Completion} value, is always reported. A merely possible one, such as a player who could be called
     * {@code here}, only with {@code possible}, which platforms pass in debug mode.
     *
     * @return the warning, or {@code null} when there is nothing to report
     */
    public static String ambiguityWarning(String commandName, List<AnnotationSubCommand> mainCommands, List<AnnotationSubCommand> subCommands, boolean possible) {
        List<String> literals = subCommands.stream().flatMap(sub -> sub.labels().stream()).map(label -> tokens(label)[0]).filter(token -> !isPathArgument(token)).distinct().toList();
        List<String> arguments = new ArrayList<>();
        List<String> clashes = new ArrayList<>();

        for (AnnotationSubCommand main : mainCommands) {
            Parameter parameter = firstArgument(main);

            if (parameter == null || LITERAL_SAFE.contains(CommandParameters.type(parameter))) continue;

            List<String> fixed = fixedValues(parameter);
            List<String> clashing = literals.stream().filter(literal -> fixed.stream().anyMatch(literal::equalsIgnoreCase)).toList();

            if (!clashing.isEmpty() || (fixed.isEmpty() && possible)) {
                arguments.add("<" + parameter.getName() + ">");
                clashes.addAll(clashing.isEmpty() ? literals : clashing);
            }
        }

        if (arguments.isEmpty() || literals.isEmpty()) return null;

        return "Ambiguous command /" + commandName + ": the subcommands " + String.join(", ", clashes.stream().distinct().toList())
                + " take precedence over the @Main argument " + String.join(", ", arguments.stream().distinct().toList())
                + ", so a value spelled exactly like one of them can never reach @Main.";
    }

    /**
     * @return the values an argument can only take, from its enum constants or inline {@link Completion} values,
     * or none when it is open-ended
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static List<String> fixedValues(Parameter parameter) {
        Class<?> type = CommandParameters.type(parameter);

        if (type.isEnum()) {
            return Arrays.stream(((Class<? extends Enum>) type).getEnumConstants()).map(Enum::name).toList();
        }

        Completion completion = parameter.getAnnotation(Completion.class);

        return completion == null ? List.of() : Resolvers.inlineValues(completion);
    }

    /**
     * @return the first parameter typed in order after the command, or {@code null} when it takes none
     */
    public static Parameter firstArgument(AnnotationSubCommand command) {
        List<Integer> positional = command.positional();

        return positional.isEmpty() ? null : command.getMethod().getParameters()[positional.get(0)];
    }

    /**
     * @return whether a word of a command's path is an argument, such as {@code <name>} in
     * {@code group <name> on}, instead of a word typed as it is
     */
    public static boolean isPathArgument(String token) {
        return token.length() > 2 && token.startsWith("<") && token.endsWith(">");
    }

    /**
     * @return the parameter name a path argument such as {@code <name>} stands for
     */
    public static String pathArgumentName(String token) {
        return token.substring(1, token.length() - 1);
    }

    /**
     * @return whether a typed word fits a word of a path: any word fits an argument, and a literal word fits
     * itself in any case
     */
    public static boolean pathMatches(String token, String typed) {
        return isPathArgument(token) || token.equalsIgnoreCase(typed);
    }

    public static String[] tokens(String label) {
        return label.trim().split("\\s+");
    }

    public static boolean startsWith(String[] tokens, String[] prefix) {
        return tokens.length >= prefix.length && Arrays.equals(tokens, 0, prefix.length, prefix, 0, prefix.length);
    }

    public static AnnotationSubCommand parse(AnnotationCommandImpl baseCommand, Method method) {
        String name = null;

        if (method.isAnnotationPresent(Main.class)) name = baseCommand.getCommandName();
        else if (method.isAnnotationPresent(Subcommand.class)) name = method.getAnnotation(Subcommand.class).value();

        return parse(name, method, method.isAnnotationPresent(Main.class));
    }

    /**
     * Reads one command method as the command or subcommand called {@code name}: the root's own name for a main
     * command, the words after the root for a subcommand.
     */
    public static AnnotationSubCommand parse(String name, Method method, boolean main) {
        List<String> aliases = new ArrayList<>();
        List<String> hiddenAliases = new ArrayList<>();
        String permission = null;
        String description = CommandMessages.get(CommandMessage.DEFAULT_DESCRIPTION);
        String usage;

        CommandParameters.validate(method);
        List<Integer> pathBound = validatePath(name, method);

        if (method.isAnnotationPresent(Alias.class)) aliases = split(method.getAnnotation(Alias.class).value());
        if (method.isAnnotationPresent(HiddenAlias.class)) hiddenAliases = split(method.getAnnotation(HiddenAlias.class).value());

        if (method.isAnnotationPresent(Description.class)) description = method.getAnnotation(Description.class).value();
        if (method.isAnnotationPresent(Permission.class)) permission = method.getAnnotation(Permission.class).value();

        if (method.isAnnotationPresent(Usage.class)) {
            usage = method.getAnnotation(Usage.class).value();
        } else {
            List<String> parts = new ArrayList<>();
            Parameter[] parameters = method.getParameters();

            for (int i = 1; i < parameters.length; i++) {
                if (!pathBound.contains(i)) {
                    parts.add(CommandParameters.usage(parameters[i]));
                }
            }

            usage = String.join(" ", parts);
        }

        usage = !usage.isEmpty() ? " " + usage : "";
        return new AnnotationSubCommand(name, usage, aliases, hiddenAliases, description, permission, method, main);
    }

    /**
     * Checks that every argument in a path names a parameter that is typed in order, so a mistake shows up when
     * the command is registered.
     *
     * @return the indexes of the parameters the path fills
     */
    private static List<Integer> validatePath(String name, Method method) {
        List<Integer> bound = new ArrayList<>();

        if (name == null) {
            return bound;
        }

        String[] tokens = tokens(name);
        Parameter[] parameters = method.getParameters();

        for (String token : tokens) {
            if (!isPathArgument(token)) {
                continue;
            }

            String argument = pathArgumentName(token);
            int index = -1;

            for (int i = 1; i < parameters.length; i++) {
                if (parameters[i].getName().equals(argument)) {
                    index = i;
                }
            }

            String where = method.getDeclaringClass().getSimpleName() + "#" + method.getName();

            if (index < 0) {
                throw new IllegalArgumentException(where + " has <" + argument + "> in its path but no parameter called " + argument);
            }

            if (CommandParameters.isOption(parameters[index]) || CommandParameters.isGreedy(parameters[index]) || CommandParameters.optional(parameters[index])) {
                throw new IllegalArgumentException(where + " can't take " + argument + " from its path, since it's a switch, flag, greedy or optional parameter");
            }

            bound.add(index);
        }

        return bound;
    }

    private static List<String> split(String value) {
        if (value.contains("|")) return Arrays.asList(value.split("\\|"));
        if (!value.isEmpty()) return new ArrayList<>(List.of(value));
        return new ArrayList<>();
    }
}
