package com.jazzkuh.commandlib.common;

import com.jazzkuh.commandlib.common.annotations.Default;
import com.jazzkuh.commandlib.common.annotations.Flag;
import com.jazzkuh.commandlib.common.annotations.Greedy;
import com.jazzkuh.commandlib.common.annotations.Optional;
import com.jazzkuh.commandlib.common.annotations.Switch;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Reads what a command method's parameters ask for: which are typed in order (positional), which are
 * {@link Switch switches} or {@link Flag flags}, which may be left out, and the type a value is resolved to,
 * which for a {@link java.util.Optional} parameter is the type inside it.
 */
public final class CommandParameters {
    private CommandParameters() {
    }

    /**
     * @return the type a typed value is resolved to: the element of an {@link java.util.Optional}, else the
     * parameter's own type
     */
    public static Class<?> type(Parameter parameter) {
        if (parameter.getType() != java.util.Optional.class) {
            return parameter.getType();
        }

        Type generic = parameter.getParameterizedType();

        if (generic instanceof ParameterizedType parameterized && parameterized.getActualTypeArguments()[0] instanceof Class<?> element) {
            return element;
        }

        if (generic instanceof ParameterizedType parameterized && parameterized.getActualTypeArguments()[0] instanceof ParameterizedType nested) {
            return (Class<?>) nested.getRawType();
        }

        return String.class;
    }

    /**
     * @return whether the parameter may be left out, as an {@link Optional}, {@link Default} or
     * {@link java.util.Optional} parameter or a switch
     */
    public static boolean optional(Parameter parameter) {
        boolean annotated = parameter.isAnnotationPresent(Optional.class) || parameter.isAnnotationPresent(Default.class);

        return annotated || parameter.getType() == java.util.Optional.class || isSwitch(parameter);
    }

    public static boolean isSwitch(Parameter parameter) {
        return parameter.isAnnotationPresent(Switch.class);
    }

    public static boolean isFlag(Parameter parameter) {
        return parameter.isAnnotationPresent(Flag.class);
    }

    /**
     * @return whether the parameter is named on the command line, as a switch or flag, instead of typed in order
     */
    public static boolean isOption(Parameter parameter) {
        return isSwitch(parameter) || isFlag(parameter);
    }

    public static boolean isGreedy(Parameter parameter) {
        Class<?> type = type(parameter);

        return type.isArray() || (parameter.isAnnotationPresent(Greedy.class) && type == String.class);
    }

    /**
     * @return whether any parameter of the method is a switch or flag
     */
    public static boolean hasOptions(Method method) {
        for (Parameter parameter : method.getParameters()) {
            if (isOption(parameter)) {
                return true;
            }
        }

        return false;
    }

    /**
     * @return the indexes of the parameters typed in order, leaving out the sender and every switch and flag
     */
    public static List<Integer> positional(Method method) {
        Parameter[] parameters = method.getParameters();
        List<Integer> indexes = new ArrayList<>();

        for (int i = 1; i < parameters.length; i++) {
            if (!isOption(parameters[i])) {
                indexes.add(i);
            }
        }

        return indexes;
    }

    /**
     * @return the indexes of the switches and flags of the method
     */
    public static List<Integer> options(Method method) {
        Parameter[] parameters = method.getParameters();
        List<Integer> indexes = new ArrayList<>();

        for (int i = 1; i < parameters.length; i++) {
            if (isOption(parameters[i])) {
                indexes.add(i);
            }
        }

        return indexes;
    }

    /**
     * @return the long name of a switch or flag, without its dashes
     */
    public static String optionName(Parameter parameter) {
        String name = isSwitch(parameter) ? parameter.getAnnotation(Switch.class).value() : parameter.getAnnotation(Flag.class).value();

        return name.isEmpty() ? parameter.getName() : name;
    }

    /**
     * @return the one-letter name of a switch or flag, or {@code '\0'} when it has none
     */
    public static char optionShorthand(Parameter parameter) {
        return isSwitch(parameter) ? parameter.getAnnotation(Switch.class).shorthand() : parameter.getAnnotation(Flag.class).shorthand();
    }

    /**
     * @return the value a parameter gets when it was left out
     */
    public static Object absent(Parameter parameter) {
        if (parameter.getType() == java.util.Optional.class) {
            return java.util.Optional.empty();
        }

        if (isSwitch(parameter)) {
            return false;
        }

        return null;
    }

    /**
     * @return the value as the parameter takes it, wrapped when it is a {@link java.util.Optional}
     */
    public static Object present(Parameter parameter, Object value) {
        if (parameter.getType() == java.util.Optional.class) {
            return java.util.Optional.ofNullable(value);
        }

        return value;
    }

    /**
     * Checks the switches and flags of a method when it is parsed, so a mistake shows up when the command is
     * registered instead of when someone runs it.
     */
    public static void validate(Method method) {
        List<String> names = new ArrayList<>();
        List<Character> shorthands = new ArrayList<>();

        for (int index : options(method)) {
            Parameter parameter = method.getParameters()[index];
            String where = method.getDeclaringClass().getSimpleName() + "#" + method.getName() + " parameter " + parameter.getName();

            if (isSwitch(parameter) && isFlag(parameter)) {
                throw new IllegalArgumentException(where + " can't be both a @Switch and a @Flag");
            }

            if (isSwitch(parameter) && parameter.getType() != boolean.class && parameter.getType() != Boolean.class) {
                throw new IllegalArgumentException(where + " is a @Switch, so it must be a boolean");
            }

            String name = optionName(parameter).toLowerCase(Locale.ROOT);

            if (names.contains(name)) {
                throw new IllegalArgumentException(where + " uses the option name --" + name + " twice");
            }

            names.add(name);

            char shorthand = optionShorthand(parameter);

            if (shorthand != '\0' && shorthands.contains(shorthand)) {
                throw new IllegalArgumentException(where + " uses the shorthand -" + shorthand + " twice");
            }

            shorthands.add(shorthand);
        }
    }

    /**
     * @return how one parameter shows in a usage line: {@code <name>} when it is required and {@code [name]}
     * when it may be left out, {@code [-s]} or {@code [--silent]} for a switch and {@code --name <name>} for a flag
     */
    public static String usage(Parameter parameter) {
        if (isSwitch(parameter)) {
            char shorthand = optionShorthand(parameter);

            return "[" + (shorthand != '\0' ? "-" + shorthand : "--" + optionName(parameter)) + "]";
        }

        String value = "<" + parameter.getName() + (isGreedy(parameter) && type(parameter).isArray() ? "..." : "") + ">";

        if (isFlag(parameter)) {
            String flag = "--" + optionName(parameter) + " " + value;

            return optional(parameter) ? "[" + flag + "]" : flag;
        }

        return optional(parameter) ? "[" + value.substring(1, value.length() - 1) + "]" : value;
    }
}
