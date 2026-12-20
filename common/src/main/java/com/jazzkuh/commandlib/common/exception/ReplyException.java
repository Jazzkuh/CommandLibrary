package com.jazzkuh.commandlib.common.exception;

import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.Nullable;

/**
 * An error whose reply is already decided: a message shown through the formatting provider, or a component
 * shown exactly as it is. Command methods can throw it, and {@link CommandErrors#handle} turns other exceptions
 * into it.
 */
public class ReplyException extends CommandException {
    private final transient Component component;

    public ReplyException(String message) {
        super(message);

        this.component = null;
    }

    public ReplyException(Component component) {
        super("");

        this.component = component;
    }

    public @Nullable Component component() {
        return this.component;
    }
}
