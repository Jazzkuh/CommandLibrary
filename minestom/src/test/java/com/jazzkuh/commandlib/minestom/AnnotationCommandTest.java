package com.jazzkuh.commandlib.minestom;

import com.jazzkuh.commandlib.common.annotations.*;
import net.kyori.adventure.identity.Identity;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.minestom.server.MinecraftServer;
import net.minestom.server.command.CommandManager;
import net.minestom.server.command.CommandSender;
import net.minestom.server.command.GraphProbe;
import net.minestom.server.command.builder.arguments.ArgumentLiteral;
import net.minestom.server.command.builder.arguments.ArgumentWord;
import net.minestom.server.command.builder.arguments.number.ArgumentInteger;
import net.minestom.server.entity.Player;
import net.minestom.server.tag.TagHandler;
import org.jetbrains.annotations.NotNull;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;

public class AnnotationCommandTest {
    static class FakeSender implements CommandSender {
        final List<String> out = new ArrayList<>();
        private final TagHandler tags = TagHandler.newHandler();

        @Override
        public @NotNull TagHandler tagHandler() {
            return tags;
        }

        @Override
        public @NotNull Identity identity() {
            return Identity.nil();
        }

        @Override
        public void sendMessage(@NotNull Component message) {
            out.add(((TextComponent) message).content());
        }
    }

    static List<Object> last;

    @Command("test")
    public static class TestCommand extends AnnotationCommand {
        @Main
        public void byWord(CommandSender sender, String word) {
            last = List.of("word", word);
        }

        @Main
        @Alias("t")
        @HiddenAlias("tt")
        public void byAmount(CommandSender sender, int amount, @Optional TimeUnit unit) {
            last = Arrays.asList("amount", amount, unit);
        }

        @Subcommand("team add")
        @HiddenAlias("team voeg")
        public void teamAdd(CommandSender sender, String name) {
            last = List.of("team add", name);
        }

        @Subcommand("team remove")
        public void teamRemove(CommandSender sender, String name) {
            last = List.of("team remove", name);
        }

        @Subcommand("say")
        @Alias("s")
        @HiddenAlias("zeg")
        public void say(CommandSender sender, @Greedy String message) {
            last = List.of("say", message);
        }

        @Subcommand("heal")
        public void heal(Player player) {
            last = List.of("heal");
        }

        @Subcommand("boom")
        public void boom(CommandSender sender) {
            throw new IllegalStateException("kaboom");
        }
    }

    private static CommandManager commands;
    private static TestCommand command;
    private FakeSender sender;

    @BeforeClass
    public static void startServer() {
        MinecraftServer.init();
        MinestomCommandLoader.setDebug(false);
        MinestomCommandLoader.setFormattingProvider((exception, message) -> Component.text("error: " + message));
        commands = MinecraftServer.getCommandManager();
        command = new TestCommand();
        command.register(commands);
    }

    @Before
    public void reset() {
        last = null;
        sender = new FakeSender();
    }

    @Test
    public void overloadsAndOptionals() {
        commands.execute(sender, "test 5");
        assertEquals(Arrays.asList("amount", 5, null), last);

        commands.execute(sender, "test 5 seconds");
        assertEquals(Arrays.asList("amount", 5, TimeUnit.SECONDS), last);

        commands.execute(sender, "test abc");
        assertEquals(List.of("word", "abc"), last);

        commands.execute(sender, "t 7");
        assertEquals(Arrays.asList("amount", 7, null), last);
    }

    @Test
    public void subcommands() {
        commands.execute(sender, "test team add bob");
        assertEquals(List.of("team add", "bob"), last);

        commands.execute(sender, "test team remove bob");
        assertEquals(List.of("team remove", "bob"), last);

        commands.execute(sender, "test say hello world");
        assertEquals(List.of("say", "hello world"), last);

        commands.execute(sender, "test s hi there");
        assertEquals(List.of("say", "hi there"), last);
    }

    @Test
    public void errorsAndUsage() {
        commands.execute(sender, "test boom");
        assertEquals(List.of("error: An error occurred while executing this subcommand: kaboom"), sender.out);

        sender.out.clear();
        commands.execute(sender, "test heal");
        assertEquals(List.of("error: You are not allowed to execute this command."), sender.out);

        sender.out.clear();
        commands.execute(sender, "test 5 sec");
        assertEquals(List.of("error: Cannot resolver parameter sec for type TimeUnit"), sender.out);

        sender.out.clear();
        commands.execute(sender, "test");
        assertTrue(sender.out.get(0).startsWith("Invalid command syntax"));
        assertNull(last);
    }

    @Test
    public void clientGetsTypedNodes() {
        // Minestom turns these syntaxes into the command graph it sends to the client.
        List<Class<?>> children = command.getSyntaxes().stream()
                .<Class<?>>map(syntax -> syntax.getArguments()[0].getClass()).distinct().toList();
        assertTrue(children.toString(), children.contains(ArgumentInteger.class));
        assertTrue(children.toString(), children.contains(ArgumentWord.class));
        assertTrue(children.toString(), children.contains(ArgumentLiteral.class));
    }

    @Test
    public void hiddenAliasesRun() {
        commands.execute(sender, "test zeg hoi daar");
        assertEquals(List.of("say", "hoi daar"), last);

        commands.execute(sender, "test team voeg bob");
        assertEquals(List.of("team add", "bob"), last);

        commands.execute(sender, "tt 7");
        assertEquals(Arrays.asList("amount", 7, null), last);
    }

    @Test
    public void hiddenAliasesStayOutOfTheClientGraph() {
        assertTrue(GraphProbe.visible(commands.getCommands(), sender, "test", "say"));
        assertTrue(GraphProbe.visible(commands.getCommands(), sender, "test", "s"));
        assertTrue(GraphProbe.visible(commands.getCommands(), sender, "test", "team", "add"));
        assertTrue(GraphProbe.visible(commands.getCommands(), sender, "t"));

        assertFalse(GraphProbe.visible(commands.getCommands(), sender, "test", "zeg"));
        assertFalse(GraphProbe.visible(commands.getCommands(), sender, "test", "team", "voeg"));
        assertFalse(GraphProbe.visible(commands.getCommands(), sender, "tt"));
    }
}
