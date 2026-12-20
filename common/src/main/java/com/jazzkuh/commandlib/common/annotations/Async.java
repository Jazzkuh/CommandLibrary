package com.jazzkuh.commandlib.common.annotations;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Runs the command method off the thread that received the command, on
 * {@link com.jazzkuh.commandlib.common.CommandResponses#setAsyncExecutor the async executor}. What it returns is
 * sent once it is done, and what it throws is reported as usual.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Async {
}
