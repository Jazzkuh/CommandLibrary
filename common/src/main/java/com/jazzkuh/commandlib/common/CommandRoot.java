package com.jazzkuh.commandlib.common;

import com.jazzkuh.commandlib.common.annotations.Command;
import com.jazzkuh.commandlib.common.annotations.Main;
import com.jazzkuh.commandlib.common.annotations.Subcommand;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * One root command and the methods that run it, all declared on {@code handler}. A handler can be any object:
 * its class may name one root with {@link Command} and hold its {@link Main} and {@link Subcommand} methods,
 * and its methods may each name the whole path they run under with their own {@link Command}, which lets one
 * class hold several root commands.
 */
public record CommandRoot(String name, List<String> aliases, Object handler, List<AnnotationSubCommand> mainCommands, List<AnnotationSubCommand> subCommands) {
    public CommandRoot {
        aliases = List.copyOf(aliases);
        mainCommands = List.copyOf(mainCommands);
        subCommands = List.copyOf(subCommands);
    }

    /**
     * @return every root command declared on the handler, in the order they first appear
     */
    public static List<CommandRoot> of(Object handler) {
        return CommandRoot.parse(handler, null);
    }

    /**
     * @return the root called {@code name} on the handler, which its class-level {@link Main} and
     * {@link Subcommand} methods belong to even when the class has no {@link Command} of its own
     */
    public static CommandRoot of(Object handler, String name) {
        for (CommandRoot root : CommandRoot.parse(handler, name)) {
            if (root.name().equalsIgnoreCase(name)) {
                return root;
            }
        }

        return new CommandRoot(name, List.of(), handler, List.of(), List.of());
    }

    /**
     * @return the root's aliases: those its {@link Command} names and those of its main commands' {@link
     * com.jazzkuh.commandlib.common.annotations.Alias}
     */
    public List<String> rootAliases() {
        List<String> aliases = new ArrayList<>(this.aliases);

        for (String alias : AnnotationCommandParser.rootAliases(this.mainCommands)) {
            if (!aliases.contains(alias)) {
                aliases.add(alias);
            }
        }

        return aliases;
    }

    private static List<CommandRoot> parse(Object handler, String classRoot) {
        Class<?> type = handler.getClass();
        Command declared = type.getAnnotation(Command.class);
        Map<String, Builder> builders = new LinkedHashMap<>();
        String className = classRoot != null ? classRoot : declared != null ? declared.value() : null;

        if (className != null) {
            List<String> aliases = declared == null ? List.of() : Arrays.asList(declared.aliases());

            CommandRoot.builder(builders, className).aliases.addAll(aliases);
        }

        for (Method method : type.getMethods()) {
            boolean classLevel = method.isAnnotationPresent(Main.class) || method.isAnnotationPresent(Subcommand.class);
            boolean pathLevel = method.isAnnotationPresent(Command.class);

            if (classLevel && pathLevel) {
                throw new IllegalArgumentException(type.getSimpleName() + "#" + method.getName() + " can't have both @Command and @Main or @Subcommand");
            }

            if (classLevel) {
                CommandRoot.addClassLevel(builders, className, type, method);
            }

            if (pathLevel) {
                CommandRoot.addPaths(builders, method);
            }
        }

        List<CommandRoot> roots = new ArrayList<>();

        for (Builder builder : builders.values()) {
            roots.add(new CommandRoot(builder.name, builder.aliases, handler, builder.mains, builder.subs));
        }

        return roots;
    }

    private static void addClassLevel(Map<String, Builder> builders, String className, Class<?> type, Method method) {
        if (className == null) {
            throw new IllegalArgumentException(type.getSimpleName() + "#" + method.getName() + " uses @Main or @Subcommand, so " + type.getSimpleName() + " needs a @Command");
        }

        Builder builder = CommandRoot.builder(builders, className);

        if (method.isAnnotationPresent(Main.class)) {
            builder.mains.add(AnnotationCommandParser.parse(className, method, true));

            return;
        }

        builder.subs.add(AnnotationCommandParser.parse(method.getAnnotation(Subcommand.class).value(), method, false));
    }

    private static void addPaths(Map<String, Builder> builders, Method method) {
        Command command = method.getAnnotation(Command.class);
        List<String> paths = new ArrayList<>(List.of(command.value()));

        paths.addAll(Arrays.asList(command.aliases()));

        for (String path : paths) {
            String[] tokens = AnnotationCommandParser.tokens(path);
            Builder builder = CommandRoot.builder(builders, tokens[0]);

            if (tokens.length == 1) {
                builder.mains.add(AnnotationCommandParser.parse(tokens[0], method, true));

                continue;
            }

            String name = String.join(" ", Arrays.copyOfRange(tokens, 1, tokens.length));

            builder.subs.add(AnnotationCommandParser.parse(name, method, false));
        }
    }

    private static Builder builder(Map<String, Builder> builders, String name) {
        return builders.computeIfAbsent(name.toLowerCase(Locale.ROOT), key -> new Builder(name));
    }

    private static final class Builder {
        private final String name;
        private final List<String> aliases = new ArrayList<>();
        private final List<AnnotationSubCommand> mains = new ArrayList<>();
        private final List<AnnotationSubCommand> subs = new ArrayList<>();

        private Builder(String name) {
            this.name = name;
        }
    }
}
