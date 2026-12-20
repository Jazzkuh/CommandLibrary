package com.jazzkuh.commandlib.common.exception;

import java.time.Duration;

/**
 * Thrown when a sender runs a {@link com.jazzkuh.commandlib.common.annotations.Cooldown} command again too soon.
 */
public class CooldownException extends CommandException {
    private final Duration remaining;

    public CooldownException(String message, Duration remaining) {
        super(message);

        this.remaining = remaining;
    }

    public Duration remaining() {
        return this.remaining;
    }
}
