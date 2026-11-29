package com.jazzkuh.commandlib.common;

import com.jazzkuh.commandlib.common.chat.CommandMessage;
import com.jazzkuh.commandlib.common.chat.CommandMessages;
import com.jazzkuh.commandlib.common.annotations.*;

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
        if (command.getMethod().isAnnotationPresent(Main.class)) return true;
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
        List<String> arguments = mainCommands.stream()
                .map(main -> main.getMethod().getParameters())
                .filter(parameters -> parameters.length > 1 && !LITERAL_SAFE.contains(parameters[1].getType()))
                .map(parameters -> "<" + parameters[1].getName() + ">")
                .distinct().toList();
        List<String> literals = subCommands.stream().flatMap(sub -> sub.labels().stream()).map(label -> tokens(label)[0]).distinct().toList();
        if (arguments.isEmpty() || literals.isEmpty()) return null;

        return "Ambiguous command /" + commandName + ": the subcommands " + String.join(", ", literals) + " take precedence over the @Main argument "
                + String.join(", ", arguments) + ", so a value spelled exactly like one of them can never reach @Main.";
    }

    public static String[] tokens(String label) {
        return label.trim().split("\\s+");
    }

    public static boolean startsWith(String[] tokens, String[] prefix) {
        return tokens.length >= prefix.length && Arrays.equals(tokens, 0, prefix.length, prefix, 0, prefix.length);
    }

    public static AnnotationSubCommand parse(AnnotationCommandImpl baseCommand, Method method) {
        String name = null;
        List<String> aliases = new ArrayList<>();
        List<String> hiddenAliases = new ArrayList<>();
        String permission = null;
        String description = CommandMessages.get(CommandMessage.DEFAULT_DESCRIPTION);
        String usage = "";

        if (method.isAnnotationPresent(Main.class)) name = baseCommand.getCommandName();
        else if (method.isAnnotationPresent(Subcommand.class)) name = method.getAnnotation(Subcommand.class).value();

        if (method.isAnnotationPresent(Alias.class)) aliases = split(method.getAnnotation(Alias.class).value());
        if (method.isAnnotationPresent(HiddenAlias.class)) hiddenAliases = split(method.getAnnotation(HiddenAlias.class).value());

        if (method.isAnnotationPresent(Description.class)) description = method.getAnnotation(Description.class).value();
        if (method.isAnnotationPresent(Permission.class)) permission = method.getAnnotation(Permission.class).value();
        if (method.isAnnotationPresent(Usage.class)) usage = method.getAnnotation(Usage.class).value();

        List<Parameter> parameters = Arrays.stream(method.getParameters()).toList();
        if (!method.isAnnotationPresent(Usage.class)) {
            StringBuilder paramUsage = new StringBuilder();
            for (int i = 1; i < parameters.size(); i++) {
                Parameter parameter = parameters.get(i);
                paramUsage.append("<").append(parameter.getName());
                if (parameter.getType().isArray()) {
                    paramUsage.append("...");
                }
                paramUsage.append(">");

                if (i != parameters.size() - 1) {
                    paramUsage.append(" ");
                }
            }

            usage = paramUsage.toString();
        }
        usage = !usage.isEmpty() ? " " + usage : "";
        return new AnnotationSubCommand(name, usage, aliases, hiddenAliases, description, permission, method);
    }

    private static List<String> split(String value) {
        if (value.contains("|")) return Arrays.asList(value.split("\\|"));
        if (!value.isEmpty()) return new ArrayList<>(List.of(value));
        return new ArrayList<>();
    }
}
