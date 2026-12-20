package com.jazzkuh.commandlib.common.annotations;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a {@code boolean} parameter as a switch: it is {@code true} when {@code --name} or {@code -s} is typed
 * anywhere after the command, and {@code false} otherwise. The name defaults to the parameter's name, and short
 * switches can be combined, as in {@code -as}.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.PARAMETER)
public @interface Switch {
    String value() default "";

    char shorthand() default '\0';
}
