package com.jazzkuh.commandlib.common.chat;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class CommandMessages {
    private static final Map<CommandMessage, String> OVERRIDES = new ConcurrentHashMap<>();
    private static final Map<Class<?>, CommandMessage> ARGUMENT_MESSAGES = new ConcurrentHashMap<>(Map.of(
            int.class, CommandMessage.INVALID_NUMBER, Integer.class, CommandMessage.INVALID_NUMBER,
            long.class, CommandMessage.INVALID_NUMBER, Long.class, CommandMessage.INVALID_NUMBER,
            double.class, CommandMessage.INVALID_NUMBER, Double.class, CommandMessage.INVALID_NUMBER,
            float.class, CommandMessage.INVALID_NUMBER, Float.class, CommandMessage.INVALID_NUMBER,
            boolean.class, CommandMessage.INVALID_BOOLEAN, Boolean.class, CommandMessage.INVALID_BOOLEAN));

    private CommandMessages() {
    }

    public static void set(CommandMessage message, String text) {
        if (text == null) OVERRIDES.remove(message);
        else OVERRIDES.put(message, text);
    }

    public static void setAll(Map<CommandMessage, String> messages) {
        messages.forEach(CommandMessages::set);
    }

    public static void reset() {
        OVERRIDES.clear();
    }

    public static String get(CommandMessage message, Object... arguments) {
        String text = OVERRIDES.getOrDefault(message, message.getDefaultText());
        StringBuilder result = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char character = text.charAt(i);
            int close = character == '{' ? text.indexOf('}', i) : -1;
            if (close > i + 1 && text.substring(i + 1, close).chars().allMatch(Character::isDigit)) {
                int index = Integer.parseInt(text.substring(i + 1, close));
                if (index < arguments.length) {
                    result.append(arguments[index]);
                    i = close;
                    continue;
                }
            }
            result.append(character);
        }
        return result.toString();
    }

    public static void setArgumentMessage(Class<?> type, CommandMessage message) {
        ARGUMENT_MESSAGES.put(type, message);
    }

    public static String invalidArgument(Class<?> type, String input) {
        CommandMessage message = ARGUMENT_MESSAGES.getOrDefault(type, CommandMessage.INVALID_ARGUMENT);
        return get(message, input, type.getSimpleName());
    }
}
