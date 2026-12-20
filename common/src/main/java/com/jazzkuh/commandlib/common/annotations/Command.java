package com.jazzkuh.commandlib.common.annotations;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Names a command. On a class it names the root command that its {@link Main} and {@link Subcommand} methods
 * belong to, with any further values as aliases of that root. On a method it is the whole path of the command,
 * such as {@code "warp"} or {@code "warp set"}, and every value is a path the method runs under; one class can
 * hold the methods of several root commands this way.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD})
public @interface Command {
    String[] value();
}
