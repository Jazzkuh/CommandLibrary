package com.jazzkuh.commandlib.common.annotations;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.concurrent.TimeUnit;

/**
 * Lets each sender run the command only once per this much time. Senders are told apart with
 * {@link com.jazzkuh.commandlib.common.CommandCooldowns#setIdentity}.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Cooldown {
    long value();

    TimeUnit unit() default TimeUnit.SECONDS;
}
