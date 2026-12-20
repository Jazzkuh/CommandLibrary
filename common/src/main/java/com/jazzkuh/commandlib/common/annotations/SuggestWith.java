package com.jazzkuh.commandlib.common.annotations;

import com.jazzkuh.commandlib.common.resolvers.CompletionResolver;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Suggests values for a parameter with a {@link CompletionResolver} class. An instance handed to
 * {@link com.jazzkuh.commandlib.common.resolvers.Resolvers#provide} is used when there is one; otherwise the
 * class is made once through its no-argument constructor.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.PARAMETER)
@SuppressWarnings("rawtypes")
public @interface SuggestWith {
    Class<? extends CompletionResolver> value();
}
