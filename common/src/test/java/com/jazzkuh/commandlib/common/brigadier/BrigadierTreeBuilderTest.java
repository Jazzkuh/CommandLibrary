package com.jazzkuh.commandlib.common.brigadier;

import com.jazzkuh.commandlib.common.AnnotationCommandImpl;
import com.jazzkuh.commandlib.common.AnnotationCommandParser;
import com.jazzkuh.commandlib.common.annotations.*;
import com.jazzkuh.commandlib.common.exception.CommandException;
import com.jazzkuh.commandlib.common.resolvers.Resolvers;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

public class BrigadierTreeBuilderTest {
    record FakeSource(Object sender, Set<String> permissions, List<String> out) {
        FakeSource(Object sender, String... permissions) {
            this(sender, Set.of(permissions), new ArrayList<>());
        }
    }

    static final BrigadierPlatform<FakeSource> PLATFORM = new BrigadierPlatform<>() {
        public Object unwrap(FakeSource source) {
            return source.sender();
        }

        public boolean hasPermission(FakeSource source, String permission) {
            return source.permissions().contains(permission);
        }

        public void sendError(FakeSource source, CommandException exception, String message) {
            source.out().add("error: " + message);
        }

        public void sendUsage(FakeSource source, List<String> lines) {
            source.out().add("usage: " + String.join(" | ", lines));
        }
    };

    static List<Object> last;

    @Command("test")
    public static class TestCommand implements AnnotationCommandImpl {
        @Override
        public String getCommandName() {
            return "test";
        }

        @Main
        public void byWord(String sender, String word) {
            last = List.of("word", word);
        }

        @Main
        public void byAmount(String sender, int amount, @Optional TimeUnit unit) {
            last = new ArrayList<>(java.util.Arrays.asList("amount", amount, unit));
        }

        @Subcommand("team add")
        public void teamAdd(String sender, String name) {
            last = List.of("team add", name);
        }

        @Subcommand("team remove")
        @Permission("test.admin")
        public void teamRemove(String sender, String name) {
            last = List.of("team remove", name);
        }

        @Subcommand("say")
        @Alias("s")
        public void say(String sender, @Greedy String message) {
            last = List.of("say", message);
        }

        @Subcommand("tp")
        public void tp(String sender, @Completion("names") String target) {
            last = List.of("tp", target);
        }

        @Subcommand("broken")
        public void broken(String sender, @Completion("broken") String target) {
            last = List.of("broken", target);
        }

        @Subcommand("whoami")
        public void whoami(FakeSource source) {
            last = List.of("whoami", source.sender());
        }

        @Subcommand("boom")
        public void boom(String sender) {
            throw new IllegalStateException("kaboom");
        }
    }

    private final CommandDispatcher<FakeSource> dispatcher = new CommandDispatcher<>();
    private final FakeSource player = new FakeSource("bob");
    private final FakeSource admin = new FakeSource("alice", "test.admin");

    @BeforeEach
    public void setUp() {
        last = null;
        Resolvers.register((sender, arg) -> List.of("Notch", "jeb_"), "names");
        Resolvers.register((sender, arg) -> {
            throw new java.util.ConcurrentModificationException();
        }, "broken");

        TestCommand command = new TestCommand();
        dispatcher.getRoot().addChild(new BrigadierTreeBuilder<>(PLATFORM).build(command,
                AnnotationCommandParser.parseAll(command, Main.class),
                AnnotationCommandParser.parseAll(command, Subcommand.class)));
    }

    private List<String> suggest(String input, FakeSource source) throws Exception {
        return dispatcher.getCompletionSuggestions(dispatcher.parse(input, source)).get()
                .getList().stream().map(Suggestion::getText).toList();
    }

    @Test
    public void overloadsPreferNativeTypes() throws CommandSyntaxException {
        dispatcher.execute("test 5", player);
        assertEquals(java.util.Arrays.asList("amount", 5, null), last);

        dispatcher.execute("test 5 seconds", player);
        assertEquals(List.of("amount", 5, TimeUnit.SECONDS), last);

        dispatcher.execute("test abc", player);
        assertEquals(List.of("word", "abc"), last);
    }

    @Test
    public void multiWordSubcommandsShareANode() throws CommandSyntaxException {
        dispatcher.execute("test team add bob", player);
        assertEquals(List.of("team add", "bob"), last);

        dispatcher.execute("test team remove bob", admin);
        assertEquals(List.of("team remove", "bob"), last);
    }

    @Test
    public void greedyAndAlias() throws CommandSyntaxException {
        dispatcher.execute("test say hello world", player);
        assertEquals(List.of("say", "hello world"), last);

        dispatcher.execute("test s hi there", player);
        assertEquals(List.of("say", "hi there"), last);
    }

    @Test
    public void permissionsHideAndReject() throws Exception {
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("test team remove bob", player));
        assertNull(last);

        // Platforms only send nodes the source canUse() to the client; restricted usage applies the same filter.
        var team = dispatcher.getRoot().getChild("test").getChild("team");
        assertFalse(List.of(dispatcher.getAllUsage(team, player, true)).contains("remove <name>"));
        assertTrue(List.of(dispatcher.getAllUsage(team, admin, true)).contains("remove <name>"));
    }

    @Test
    public void incompleteInputShowsUsage() throws CommandSyntaxException {
        dispatcher.execute("test team", player);
        assertTrue(player.out().get(0).startsWith("usage: "));
        assertFalse(player.out().get(0).contains("team remove"));

        dispatcher.execute("test", admin);
        assertTrue(admin.out().get(0).contains("/test team remove <name>"));
    }

    @Test
    public void errorsGoThroughPlatform() throws CommandSyntaxException {
        dispatcher.execute("test boom", player);
        assertEquals(List.of("error: An error occurred while executing this subcommand: kaboom"), player.out());

        dispatcher.execute("test 5 sec", player);
        assertEquals("error: Cannot resolver parameter sec for type TimeUnit", player.out().get(1));

        FakeSource console = new FakeSource(42);
        dispatcher.execute("test team add bob", console);
        assertEquals(List.of("error: You are not allowed to execute this command."), console.out());
    }

    @Test
    public void methodsCanTakeTheRawSource() throws CommandSyntaxException {
        dispatcher.execute("test whoami", player);
        assertEquals(List.of("whoami", "bob"), last);
    }

    @Test
    public void suggestions() throws Exception {
        assertTrue(suggest("test te", player).contains("team"));
        assertEquals(List.of("seconds"), suggest("test 5 se", player));
        assertEquals(List.of("jeb_"), suggest("test tp j", player));
    }

    @Test
    public void aFailingCompletionSuggestsNothing() throws Exception {
        assertEquals(List.of(), suggest("test broken x", player));
    }

    @Test
    public void aPlatformCanDeferCommands() throws CommandSyntaxException {
        List<Runnable> queue = new ArrayList<>();
        BrigadierPlatform<FakeSource> deferring = new BrigadierPlatform<>() {
            public Object unwrap(FakeSource source) {
                return PLATFORM.unwrap(source);
            }

            public boolean hasPermission(FakeSource source, String permission) {
                return PLATFORM.hasPermission(source, permission);
            }

            public void sendError(FakeSource source, CommandException exception, String message) {
                PLATFORM.sendError(source, exception, message);
            }

            public void sendUsage(FakeSource source, List<String> lines) {
                PLATFORM.sendUsage(source, lines);
            }

            public int execute(com.mojang.brigadier.context.CommandContext<FakeSource> context,
                               com.mojang.brigadier.Command<FakeSource> command) {
                queue.add(() -> {
                    try {
                        command.run(context);
                    } catch (CommandSyntaxException exception) {
                        throw new IllegalStateException(exception);
                    }
                });
                return com.mojang.brigadier.Command.SINGLE_SUCCESS;
            }
        };

        TestCommand command = new TestCommand();
        CommandDispatcher<FakeSource> deferred = new CommandDispatcher<>();
        deferred.getRoot().addChild(new BrigadierTreeBuilder<>(deferring).build(command,
                AnnotationCommandParser.parseAll(command, Main.class),
                AnnotationCommandParser.parseAll(command, Subcommand.class)));

        deferred.execute("test team add bob", player);
        deferred.execute("test boom", player);
        assertNull(last);
        assertTrue(player.out().isEmpty());

        queue.forEach(Runnable::run);
        assertEquals(List.of("team add", "bob"), last);
        assertEquals(List.of("error: An error occurred while executing this subcommand: kaboom"), player.out());
    }
}
