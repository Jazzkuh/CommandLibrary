package com.jazzkuh.commandlib.common.annotations;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Suggests values for a parameter. A single value that names a completion registered with
 * {@link com.jazzkuh.commandlib.common.resolvers.Resolvers#register}, such as {@code "players"} or
 * {@code "@players"}, uses that completion; otherwise the values themselves are suggested, as in
 * {@code @Completion({"survival", "creative"})}.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.PARAMETER)
public @interface Completion {
    String[] value();
}
