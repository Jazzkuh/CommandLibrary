package com.jazzkuh.commandlib.common.resolvers;

import com.jazzkuh.commandlib.common.AnnotationCommandExecutor;
import com.jazzkuh.commandlib.common.exception.CommandException;

import java.util.Map;
import java.util.Optional;

/**
 * What was typed before the word being suggested for: the sender and the earlier arguments, by parameter name
 * (a flag by its option name), as typed.
 */
public record SuggestionContext(Object sender, Map<String, String> arguments) {
    public static final SuggestionContext EMPTY = new SuggestionContext(null, Map.of());

    public SuggestionContext {
        arguments = Map.copyOf(arguments);
    }

    /**
     * @return the argument as typed, when it was
     */
    public Optional<String> raw(String name) {
        return Optional.ofNullable(this.arguments.get(name));
    }

    /**
     * @return the argument read as {@code type} through its context resolver, when it was typed and could be read
     */
    @SuppressWarnings("unchecked")
    public <T> Optional<T> get(String name, Class<T> type) {
        String raw = this.arguments.get(name);

        if (raw == null) {
            return Optional.empty();
        }

        try {
            return Optional.of((T) AnnotationCommandExecutor.resolveSingle(type, raw));
        } catch (CommandException | ClassCastException exception) {
            return Optional.empty();
        }
    }
}
