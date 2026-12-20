package com.jazzkuh.commandlib.common;

import com.jazzkuh.commandlib.common.annotations.Alias;
import com.jazzkuh.commandlib.common.annotations.Command;
import com.jazzkuh.commandlib.common.annotations.Completion;
import com.jazzkuh.commandlib.common.annotations.Main;
import com.jazzkuh.commandlib.common.annotations.Subcommand;
import com.jazzkuh.commandlib.common.annotations.SuggestWith;
import com.jazzkuh.commandlib.common.annotations.Switch;
import com.jazzkuh.commandlib.common.resolvers.CompletionResolver;
import com.jazzkuh.commandlib.common.resolvers.Resolvers;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

public class CommandRootTest {

    public static class Warps {

        @Command("warp")
        public void warp(String sender, String name) {
        }

        @Command("warp set")
        public void set(String sender, String name, @Switch boolean server) {
        }

        @Command(value = "give", aliases = {"g"})
        public void give(String sender, String item, Optional<Integer> amount) {
        }
    }

    @Command(value = "itemmodifier", aliases = {"im"})
    public static class ItemModifier {

        @Main
        @Alias("imod")
        public void show(String sender) {
        }

        @Subcommand("lore add")
        public void addLore(String sender, String line) {
        }

        @Command("unbreakable")
        public void unbreakable(String sender) {
        }
    }

    public static class Broken {

        @Main
        public void main(String sender) {
        }
    }

    public static class Mixed {

        @Command("x")
        @Main
        public void main(String sender) {
        }
    }

    public static class Names implements CompletionResolver<Object> {

        @Override
        public List<String> resolve(AnnotationCommandSender<Object> sender, String arg) {
            return List.of("Notch");
        }
    }

    public static class Prefixed implements CompletionResolver<Object> {
        private final String prefix;

        public Prefixed(String prefix) {
            this.prefix = prefix;
        }

        @Override
        public List<String> resolve(AnnotationCommandSender<Object> sender, String arg) {
            return List.of(this.prefix + "spawn");
        }
    }

    public static class Suggested {

        public void both(String sender, @SuggestWith(Names.class) String name, @SuggestWith(Prefixed.class) String warp) {
        }
    }

    private static CommandRoot root(List<CommandRoot> roots, String name) {
        return roots.stream().filter(root -> root.name().equals(name)).findFirst().orElseThrow();
    }

    @Test
    public void methodPathsMakeRootsAndSubcommands() {
        List<CommandRoot> roots = CommandRoot.of(new Warps());
        CommandRoot warp = CommandRootTest.root(roots, "warp");

        assertEquals(List.of("g", "give", "warp"), roots.stream().map(CommandRoot::name).sorted().toList());
        assertEquals(1, warp.mainCommands().size());
        assertEquals(List.of("set"), warp.subCommands().stream().map(AnnotationSubCommand::getName).toList());
        assertEquals(" <name> [--server]", warp.subCommands().getFirst().getUsage());
        assertEquals(" <item> [amount]", CommandRootTest.root(roots, "g").mainCommands().getFirst().getUsage());
    }

    @Test
    public void classCommandsKeepTheirAliases() {
        List<CommandRoot> roots = CommandRoot.of(new ItemModifier());
        CommandRoot modifier = CommandRootTest.root(roots, "itemmodifier");

        assertEquals(List.of("im", "imod"), modifier.rootAliases());
        assertEquals(List.of("lore add"), modifier.subCommands().stream().map(AnnotationSubCommand::getName).toList());
        assertEquals(1, CommandRootTest.root(roots, "unbreakable").mainCommands().size());
    }

    @Test
    public void mistakesShowWhenParsed() {
        assertThrows(IllegalArgumentException.class, () -> CommandRoot.of(new Broken()));
        assertThrows(IllegalArgumentException.class, () -> CommandRoot.of(new Mixed()));
        assertEquals(1, CommandRoot.of(new Broken(), "broken").mainCommands().size());
    }

    @Test
    public void suggestWithMakesOrUsesTheResolver() throws NoSuchMethodException {
        Method method = Suggested.class.getMethod("both", String.class, String.class, String.class);

        Resolvers.provide(new Prefixed("/"));

        assertEquals(List.of("Notch"), AnnotationCommandExecutor.completions(method.getParameters()[1], "bob", ""));
        assertEquals(List.of("/spawn"), AnnotationCommandExecutor.completions(method.getParameters()[2], "bob", ""));
    }

    public static class Teleport {

        @Command("teleport")
        public void target(String sender, String target) {
        }

        @Command("teleport here")
        public void here(String sender, String target) {
        }

        @Command("mode")
        public void mode(String sender, @Completion("day|night") String mode) {
        }

        @Command("mode night")
        public void night(String sender) {
        }
    }

    @Test
    public void onlyRealClashesWarnOutsideDebug() {
        List<CommandRoot> roots = CommandRoot.of(new Teleport());
        CommandRoot teleport = CommandRootTest.root(roots, "teleport");
        CommandRoot mode = CommandRootTest.root(roots, "mode");

        assertNull(AnnotationCommandParser.ambiguityWarning("teleport", teleport.mainCommands(), teleport.subCommands(), false));
        assertNotNull(AnnotationCommandParser.ambiguityWarning("teleport", teleport.mainCommands(), teleport.subCommands(), true));
        assertEquals("Ambiguous command /mode: the subcommands night take precedence over the @Main argument <mode>, so a value spelled exactly like one of them can never reach @Main.",
                AnnotationCommandParser.ambiguityWarning("mode", mode.mainCommands(), mode.subCommands(), false));
    }
}
