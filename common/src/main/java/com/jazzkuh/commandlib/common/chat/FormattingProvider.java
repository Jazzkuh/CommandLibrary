package com.jazzkuh.commandlib.common.chat;

import com.jazzkuh.commandlib.common.exception.CommandException;
import com.jazzkuh.commandlib.common.exception.PermissionException;
import com.jazzkuh.commandlib.common.exception.ReplyException;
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

    /**
     * @return the provider, or the default one, which shows a {@link ReplyException} with a component as that
     * component
     */
    static FormattingProvider orDefault(FormattingProvider provider) {
        FormattingProvider formatting = provider != null ? provider : DEFAULT;

        return new FormattingProvider() {
            @Override
            public Component formatError(CommandException commandException, String message) {
                if (commandException instanceof ReplyException reply && reply.component() != null) {
                    return reply.component();
                }

                return formatting.formatError(commandException, message);
            }

            @Override
            public Component formatUsage(String message) {
                return formatting.formatUsage(message);
            }
        };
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
