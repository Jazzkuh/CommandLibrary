package com.jazzkuh.commandlib.common.annotations;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a parameter as a flag: a named value typed as {@code --name value}, {@code --name=value} or
 * {@code -n value} anywhere after the command. The name defaults to the parameter's name. A flag is required
 * unless it is {@link Optional} or a {@link java.util.Optional}.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.PARAMETER)
public @interface Flag {
    String value() default "";

    char shorthand() default '\0';
}
