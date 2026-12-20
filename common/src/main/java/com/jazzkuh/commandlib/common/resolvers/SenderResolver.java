package com.jazzkuh.commandlib.common.resolvers;

import com.jazzkuh.commandlib.common.exception.CommandException;

/**
 * Turns whoever ran a command into the type a command method takes as its first parameter, such as a wrapper of
 * your own around the platform's sender. Return {@code null} when this sender can't be one, or throw a
 * {@link CommandException} to say why.
 */
@FunctionalInterface
public interface SenderResolver<T> {
    T resolve(Object sender) throws CommandException;
}
