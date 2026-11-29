package com.jazzkuh.commandlib.common.brigadier;

import com.jazzkuh.commandlib.common.AnnotationCommandParser;
import com.jazzkuh.commandlib.common.AnnotationSubCommand;
import com.mojang.brigadier.tree.CommandNode;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

public record HiddenAliases(Set<String> rootLabels, Set<String> hiddenRootLabels, List<List<String>> subcommandPrefixes) {
    private static final Logger LOGGER = Logger.getLogger("CommandLibrary");

    public static HiddenAliases of(Collection<String> rootLabels, Collection<String> hiddenRootLabels, List<AnnotationSubCommand> subCommands) {
        return new HiddenAliases(Set.copyOf(rootLabels), Set.copyOf(hiddenRootLabels), AnnotationCommandParser.hiddenPrefixes(subCommands));
    }

    public boolean isEmpty() {
        return this.hiddenRootLabels.isEmpty() && this.subcommandPrefixes.isEmpty();
    }

    public void strip(CommandNode<?> root) {
        for (String label : this.hiddenRootLabels) remove(root, label);
        for (String label : this.rootLabels) {
            CommandNode<?> command = root.getChild(label);
            if (command == null) continue;

            for (List<String> prefix : this.subcommandPrefixes) {
                CommandNode<?> parent = command;
                for (int i = 0; i < prefix.size() - 1 && parent != null; i++) parent = parent.getChild(prefix.get(i));
                if (parent != null) remove(parent, prefix.get(prefix.size() - 1));
            }
        }
    }

    public static void remove(CommandNode<?> parent, String name) {
        if (parent.getChild(name) == null) return;

        for (String methodName : List.of("removeCommand", "removeChildByName")) {
            try {
                Method method = CommandNode.class.getMethod(methodName, String.class);
                method.invoke(parent, name);
                return;
            } catch (NoSuchMethodException ignored) {
            } catch (ReflectiveOperationException exception) {
                LOGGER.warning("Unable to hide command node '" + name + "': " + exception);
                return;
            }
        }

        for (String fieldName : List.of("children", "literals", "arguments")) {
            try {
                Field field = CommandNode.class.getDeclaredField(fieldName);
                field.setAccessible(true);
                ((Map<?, ?>) field.get(parent)).remove(name);
            } catch (NoSuchFieldException ignored) {
            } catch (ReflectiveOperationException | RuntimeException exception) {
                LOGGER.warning("Unable to hide command node '" + name + "': " + exception);
                return;
            }
        }
    }
}
