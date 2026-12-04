package com.jazzkuh.commandlib.common.chat;

import com.jazzkuh.commandlib.common.exception.CommandException;
import com.jazzkuh.commandlib.common.exception.PermissionException;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;

import java.util.ArrayList;
import java.util.List;

public interface FormattingProvider {
    FormattingProvider DEFAULT = (commandException, message) -> Component.text(message, TextColor.fromHexString("#FF6B6B"));

    Component formatError(CommandException commandException, String message);

    default Component formatUsage(String message) {
        return Component.text(message, TextColor.fromHexString("#FBFB00"));
    }

    static FormattingProvider orDefault(FormattingProvider provider) {
        return provider != null ? provider : DEFAULT;
    }

    static List<Component> usage(FormattingProvider provider, List<String> lines) {
        FormattingProvider formatting = orDefault(provider);
        List<Component> components = new ArrayList<>();
        if (lines.isEmpty()) {
            String message = CommandMessages.get(CommandMessage.USAGE_EMPTY);
            components.add(formatting.formatError(new PermissionException(message), message));
            return components;
        }

        components.add(formatting.formatUsage(CommandMessages.get(lines.size() == 1 ? CommandMessage.USAGE_HEADER : CommandMessage.USAGE_HEADER_MULTIPLE)));
        for (String line : lines) components.add(formatting.formatUsage(line));
        return components;
    }
}
