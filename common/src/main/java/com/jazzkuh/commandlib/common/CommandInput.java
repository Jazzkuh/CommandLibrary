package com.jazzkuh.commandlib.common;

import com.jazzkuh.commandlib.common.annotations.Default;
import com.jazzkuh.commandlib.common.chat.CommandMessage;
import com.jazzkuh.commandlib.common.chat.CommandMessages;
import com.jazzkuh.commandlib.common.exception.ArgumentException;
import com.jazzkuh.commandlib.common.exception.CommandException;
import com.jazzkuh.commandlib.common.exception.ParameterException;
import com.jazzkuh.commandlib.common.resolvers.SuggestionContext;

import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Reads typed words into a command method's parameters: switches and flags wherever they are, then the
 * positional parameters in order. It also works out what to suggest for the word being typed.
 *
 * <p>A word is only read as a switch or flag when it names one of the method's own, so {@code -5} still reaches
 * a number argument. After {@code --} every word is positional.
 */
public final class CommandInput {
    private CommandInput() {
    }

    /**
     * A word of the input: its value without quotes, where it starts and the text it was typed as.
     */
    public record Token(String value, int start, String raw) {
    }

    /**
     * What to suggest for the word being typed, which starts at {@code start} in the input.
     */
    public record Suggestions(int start, List<String> options) {
    }

    /**
     * Splits input into words on whitespace. Double quotes keep spaces inside a word, also halfway through one
     * as in {@code --name="My Sword"}, and {@code \"} is a quote inside them. When the input ends in whitespace an
     * empty word follows, for the word about to be typed.
     */
    public static List<Token> tokenize(String input) {
        List<Token> tokens = new ArrayList<>();
        int i = 0;

        while (i < input.length()) {
            if (Character.isWhitespace(input.charAt(i))) {
                i++;

                continue;
            }

            int start = i;
            boolean quoted = false;
            StringBuilder word = new StringBuilder();

            while (i < input.length() && (quoted || !Character.isWhitespace(input.charAt(i)))) {
                char character = input.charAt(i);
                boolean escaped = quoted && character == '\\' && i + 1 < input.length();

                if (escaped) {
                    word.append(input.charAt(++i));
                } else if (character == '"') {
                    quoted = !quoted;
                } else {
                    word.append(character);
                }

                i++;
            }

            tokens.add(new Token(word.toString(), start, input.substring(start, i)));
        }

        if (input.isEmpty() || Character.isWhitespace(input.charAt(input.length() - 1))) {
            tokens.add(new Token("", input.length(), ""));
        }

        return tokens;
    }

    /**
     * @return the words of the input, without the empty word a trailing space adds
     */
    public static List<Token> parse(String input) {
        List<Token> tokens = new ArrayList<>(CommandInput.tokenize(input));

        if (tokens.get(tokens.size() - 1).raw().isEmpty()) {
            tokens.remove(tokens.size() - 1);
        }

        return tokens;
    }

    /**
     * @return words the platform already split, taken as they are
     */
    public static List<Token> of(List<String> words) {
        List<Token> tokens = new ArrayList<>();
        int start = 0;

        for (String word : words) {
            tokens.add(new Token(word, start, word));
            start += word.length() + 1;
        }

        return tokens;
    }

    /**
     * Resolves the words into the method's switches and flags and into the positional parameters at
     * {@code slots}, writing every value into {@code into}.
     *
     * @throws ArgumentException when a required parameter got no word
     */
    public static void resolve(Method method, List<Integer> slots, List<Token> words, Object[] into) throws CommandException {
        Parameter[] parameters = method.getParameters();
        Map<Integer, String> options = new HashMap<>();
        List<Token> positional = new ArrayList<>();

        CommandInput.split(parameters, words, options, positional);

        int next = 0;

        for (int slot : slots) {
            Parameter parameter = parameters[slot];

            if (next >= positional.size()) {
                if (!CommandParameters.optional(parameter)) {
                    throw new ArgumentException();
                }

                into[slot] = CommandInput.absent(parameter);

                continue;
            }

            if (CommandParameters.isGreedy(parameter)) {
                into[slot] = CommandParameters.present(parameter, CommandInput.greedy(parameter, positional.subList(next, positional.size())));
                next = positional.size();

                continue;
            }

            into[slot] = CommandInput.single(parameter, positional.get(next++).value());
        }

        for (int index : CommandParameters.options(method)) {
            Parameter parameter = parameters[index];
            String raw = options.get(index);

            if (CommandParameters.isSwitch(parameter)) {
                into[index] = raw != null;

                continue;
            }

            if (raw == null && !CommandParameters.optional(parameter)) {
                throw new ArgumentException();
            }

            into[index] = raw == null ? CommandInput.absent(parameter) : CommandInput.single(parameter, raw);
        }
    }

    /**
     * Works out what to suggest for the last word of {@code input}, the words after the part of the command that
     * is already resolved, for the positional parameters at {@code slots} and the method's switches and flags.
     */
    public static Suggestions complete(Method method, List<Integer> slots, String input, Object sender) {
        return CommandInput.complete(method, slots, input, sender, Map.of());
    }

    /**
     * Like {@link #complete(Method, List, String, Object)}, with the arguments already typed before {@code input}
     * by parameter name, which suggestions see through their {@link SuggestionContext}.
     */
    public static Suggestions complete(Method method, List<Integer> slots, String input, Object sender, Map<String, String> known) {
        Parameter[] parameters = method.getParameters();
        Map<String, String> typed = new HashMap<>(known);
        List<Token> tokens = CommandInput.tokenize(input);
        Token current = tokens.get(tokens.size() - 1);
        Set<Integer> used = new LinkedHashSet<>();
        Parameter awaiting = null;
        int positional = 0;
        boolean literal = false;

        for (Token token : tokens.subList(0, tokens.size() - 1)) {
            if (awaiting != null) {
                typed.put(CommandParameters.optionName(awaiting), token.value());
                awaiting = null;

                continue;
            }

            if (!literal && token.value().equals("--")) {
                literal = true;

                continue;
            }

            List<Integer> named = literal ? List.of() : CommandInput.named(parameters, token.value());

            if (named.isEmpty()) {
                Parameter slot = CommandInput.slot(parameters, slots, positional++);

                if (slot != null) {
                    typed.merge(slot.getName(), token.value(), (before, after) -> before + " " + after);
                }

                continue;
            }

            used.addAll(named);

            int equals = token.value().indexOf('=');

            if (equals >= 0) {
                typed.put(CommandParameters.optionName(parameters[named.get(named.size() - 1)]), token.value().substring(equals + 1));
            }

            Parameter last = parameters[named.get(named.size() - 1)];

            if (CommandParameters.isFlag(last) && !token.value().contains("=")) {
                awaiting = last;
            }
        }

        SuggestionContext context = new SuggestionContext(sender, typed);

        if (awaiting != null) {
            List<String> values = AnnotationCommandExecutor.completions(awaiting, sender, current.value(), context);

            return new Suggestions(current.start(), CommandInput.matching(values, current.value()));
        }

        List<String> options = new ArrayList<>();

        if (!literal && current.value().startsWith("-")) {
            for (int index : CommandParameters.options(method)) {
                if (!used.contains(index)) {
                    options.add("--" + CommandParameters.optionName(parameters[index]));
                }
            }

            return new Suggestions(current.start(), CommandInput.matching(options, current.value()));
        }

        Parameter parameter = CommandInput.slot(parameters, slots, positional);

        if (parameter != null) {
            options.addAll(AnnotationCommandExecutor.completions(parameter, sender, current.value(), context));
        }

        return new Suggestions(current.start(), CommandInput.matching(options, current.value()));
    }

    private static Parameter slot(Parameter[] parameters, List<Integer> slots, int positional) {
        if (slots.isEmpty()) {
            return null;
        }

        for (int i = 0; i < slots.size(); i++) {
            Parameter parameter = parameters[slots.get(i)];

            if (i == positional || (i < positional && CommandParameters.isGreedy(parameter))) {
                return parameter;
            }
        }

        return null;
    }

    private static List<String> matching(List<String> options, String typed) {
        List<String> matching = new ArrayList<>();

        for (String option : options) {
            if (option.regionMatches(true, 0, typed, 0, typed.length())) {
                matching.add(option);
            }
        }

        return matching;
    }

    private static void split(Parameter[] parameters, List<Token> words, Map<Integer, String> options, List<Token> positional) throws CommandException {
        boolean literal = false;

        for (int i = 0; i < words.size(); i++) {
            String word = words.get(i).value();

            if (!literal && word.equals("--")) {
                literal = true;

                continue;
            }

            List<Integer> named = literal ? List.of() : CommandInput.named(parameters, word);

            if (named.isEmpty()) {
                positional.add(words.get(i));

                continue;
            }

            for (int index : named.subList(0, named.size() - 1)) {
                options.put(index, "");
            }

            int index = named.get(named.size() - 1);
            Parameter parameter = parameters[index];
            int equals = word.startsWith("--") ? word.indexOf('=') : -1;

            if (CommandParameters.isSwitch(parameter)) {
                options.put(index, "");

                continue;
            }

            if (equals >= 0) {
                options.put(index, word.substring(equals + 1));

                continue;
            }

            if (i + 1 >= words.size()) {
                throw new ParameterException(CommandMessages.get(CommandMessage.MISSING_FLAG_VALUE, word));
            }

            options.put(index, words.get(++i).value());
        }
    }

    /**
     * @return the switches and flags a word names, in order: one for {@code --name} or {@code -n}, several for
     * combined shorthands such as {@code -as}, none when the word isn't an option of this method
     */
    private static List<Integer> named(Parameter[] parameters, String word) {
        if (word.startsWith("--") && word.length() > 2) {
            int equals = word.indexOf('=');
            String name = (equals >= 0 ? word.substring(2, equals) : word.substring(2)).toLowerCase(Locale.ROOT);

            for (int i = 1; i < parameters.length; i++) {
                boolean option = CommandParameters.isOption(parameters[i]);

                if (option && CommandParameters.optionName(parameters[i]).toLowerCase(Locale.ROOT).equals(name)) {
                    boolean valued = equals < 0 || CommandParameters.isFlag(parameters[i]);

                    return valued ? List.of(i) : List.of();
                }
            }

            return List.of();
        }

        if (!word.startsWith("-") || word.length() < 2 || word.startsWith("--")) {
            return List.of();
        }

        List<Integer> named = new ArrayList<>();

        for (int c = 1; c < word.length(); c++) {
            int index = CommandInput.shorthand(parameters, word.charAt(c));
            boolean last = c == word.length() - 1;

            if (index < 0 || (!last && CommandParameters.isFlag(parameters[index]))) {
                return List.of();
            }

            named.add(index);
        }

        return named;
    }

    private static int shorthand(Parameter[] parameters, char shorthand) {
        for (int i = 1; i < parameters.length; i++) {
            if (CommandParameters.isOption(parameters[i]) && CommandParameters.optionShorthand(parameters[i]) == shorthand) {
                return i;
            }
        }

        return -1;
    }

    /**
     * @return the value of a parameter that was left out: its {@link Default} read as if typed, or
     * {@link CommandParameters#absent}
     */
    public static Object absent(Parameter parameter) throws CommandException {
        Default fallback = parameter.getAnnotation(Default.class);

        if (fallback == null) {
            return CommandParameters.absent(parameter);
        }

        if (CommandParameters.isGreedy(parameter)) {
            return CommandParameters.present(parameter, CommandInput.greedy(parameter, CommandInput.parse(fallback.value())));
        }

        return CommandInput.single(parameter, fallback.value());
    }

    private static Object single(Parameter parameter, String raw) throws CommandException {
        Object value = AnnotationCommandExecutor.resolveSingle(CommandParameters.type(parameter), raw);

        AnnotationCommandExecutor.checkRange(parameter, value);

        return CommandParameters.present(parameter, value);
    }

    private static Object greedy(Parameter parameter, List<Token> words) throws CommandException {
        Class<?> type = CommandParameters.type(parameter);

        if (!type.isArray()) {
            List<String> raw = new ArrayList<>();

            for (Token word : words) {
                raw.add(word.raw());
            }

            return String.join(" ", raw);
        }

        Object array = Array.newInstance(type.getComponentType(), words.size());

        for (int i = 0; i < words.size(); i++) {
            Object value = AnnotationCommandExecutor.resolveSingle(type.getComponentType(), words.get(i).value());

            AnnotationCommandExecutor.checkRange(parameter, value);
            Array.set(array, i, value);
        }

        return array;
    }
}
