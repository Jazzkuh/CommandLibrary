package com.jazzkuh.commandlib.common.resolvers;

import com.jazzkuh.commandlib.common.AnnotationCommandSender;

import java.util.List;

/**
 * A {@link CompletionResolver} that also sees the arguments typed before the word it suggests for, such as the
 * item before its enchantments.
 */
@FunctionalInterface
public interface ContextualCompletionResolver<T> extends CompletionResolver<T> {
    List<String> resolve(AnnotationCommandSender<T> sender, String arg, SuggestionContext context);

    @Override
    default List<String> resolve(AnnotationCommandSender<T> sender, String arg) {
        return this.resolve(sender, arg, SuggestionContext.EMPTY);
    }
}
