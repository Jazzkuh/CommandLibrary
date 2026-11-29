package net.minestom.server.command;

import net.minestom.server.command.builder.Command;
import net.minestom.server.command.builder.arguments.Argument;
import net.minestom.server.command.builder.arguments.ArgumentLiteral;
import net.minestom.server.command.builder.arguments.ArgumentWord;

import java.util.Arrays;
import java.util.Collection;

public final class GraphProbe {
    public static boolean visible(Collection<Command> commands, CommandSender sender, String... path) {
        Graph.Node node = Graph.merge(commands).root();
        for (String token : path) {
            node = node.next().stream().filter(next -> matches(next.argument(), token)).findFirst().orElse(null);
            if (node == null) return false;
            if (node.execution() != null && !node.execution().test(sender)) return false;
        }
        return true;
    }

    private static boolean matches(Argument<?> argument, String token) {
        if (argument instanceof ArgumentLiteral) return argument.getId().equals(token);
        if (argument instanceof ArgumentWord word && word.hasRestrictions()) return Arrays.asList(word.getRestrictions()).contains(token);
        return false;
    }
}
