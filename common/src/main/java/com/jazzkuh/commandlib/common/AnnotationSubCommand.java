package com.jazzkuh.commandlib.common;

import com.jazzkuh.commandlib.common.annotations.Main;
import lombok.Getter;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.List;

public record AnnotationSubCommand(@Getter String name, @Getter String usage, @Getter List<String> aliases,
                                   @Getter List<String> hiddenAliases, @Getter String description,
                                   @Getter String permission, @Getter Method method, boolean main) {
    public AnnotationSubCommand(String name, String usage, List<String> aliases, List<String> hiddenAliases, String description, String permission, Method method) {
        this(name, usage, aliases, hiddenAliases, description, permission, method, method.isAnnotationPresent(Main.class));
    }

    public AnnotationSubCommand(String name, String usage, List<String> aliases, String description, String permission, Method method) {
        this(name, usage, aliases, List.of(), description, permission, method);
    }

    /**
     * @return whether this runs the root command itself, with {@link Main} or a one-word method {@code @Command},
     * instead of a subcommand of it
     */
    public boolean isMain() {
        return this.main;
    }

    /**
     * @return the names of the arguments in the middle of this command's path, such as {@code name} for
     * {@code group <name> on}, in the order they're typed
     */
    public List<String> pathArguments() {
        List<String> names = new ArrayList<>();

        for (String token : AnnotationCommandParser.tokens(this.name)) {
            if (AnnotationCommandParser.isPathArgument(token)) {
                names.add(AnnotationCommandParser.pathArgumentName(token));
            }
        }

        return names;
    }

    /**
     * @return the index of the parameter a path argument fills, or {@code -1} when there is none by that name
     */
    public int pathParameter(String argument) {
        Parameter[] parameters = this.method.getParameters();

        for (int i = 1; i < parameters.length; i++) {
            if (parameters[i].getName().equals(argument)) {
                return i;
            }
        }

        return -1;
    }

    /**
     * @return the indexes of the parameters typed in order after the path, leaving out the sender, switches,
     * flags and the parameters the path fills
     */
    public List<Integer> positional() {
        List<Integer> positional = new ArrayList<>(CommandParameters.positional(this.method));

        for (String argument : this.pathArguments()) {
            positional.remove(Integer.valueOf(this.pathParameter(argument)));
        }

        return positional;
    }

    public List<String> labels() {
        List<String> labels = new ArrayList<>(this.visibleLabels());
        labels.addAll(this.hiddenAliases);
        return labels;
    }

    public List<String> visibleLabels() {
        List<String> labels = new ArrayList<>(List.of(this.name));
        labels.addAll(this.aliases);
        return labels;
    }
}
