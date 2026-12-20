package com.jazzkuh.commandlib.minestom;

import com.jazzkuh.commandlib.common.annotations.*;
import net.kyori.adventure.identity.Identity;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.minestom.server.MinecraftServer;
import net.minestom.server.command.CommandManager;
import net.minestom.server.command.CommandSender;
import net.minestom.server.command.builder.arguments.ArgumentLiteral;
import net.minestom.server.command.builder.arguments.ArgumentWord;
import net.minestom.server.command.builder.arguments.number.ArgumentInteger;
import net.minestom.server.command.builder.suggestion.Suggestion;
import net.minestom.server.command.builder.suggestion.SuggestionEntry;
import net.minestom.server.entity.Player;
import net.minestom.server.listener.TabCompleteListener;
import net.minestom.server.tag.TagHandler;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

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
        public void byAmount(CommandSender sender, int amount, @Optional TimeUnit unit) {
            last = Arrays.asList("amount", amount, unit);
        }

        @Subcommand("team add")
        public void teamAdd(CommandSender sender, String name) {
            last = List.of("team add", name);
        }

        @Subcommand("team remove")
        public void teamRemove(CommandSender sender, String name) {
            last = List.of("team remove", name);
        }

        @Subcommand("say")
        @Alias("s")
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

    public static class Moderation {

        @com.jazzkuh.commandlib.common.annotations.Command("kick")
        public void kick(CommandSender sender, String target, @Switch(shorthand = 's') boolean silent, @Flag java.util.Optional<String> reason) {
            last = Arrays.asList("kick", target, silent, reason);
        }

        @com.jazzkuh.commandlib.common.annotations.Command("whois")
        public String whois(CommandSender sender, @Default("Notch") String name) {
            return name + " is online";
        }

        @com.jazzkuh.commandlib.common.annotations.Command(value = "speed", aliases = {"sp"})
        public void speed(CommandSender sender, @Range(min = 1, max = 10) java.util.Optional<Integer> speed) {
            last = Arrays.asList("speed", speed);
        }
    }

    public static class Maintenance {

        @com.jazzkuh.commandlib.common.annotations.Command("maintenance group <name> on")
        public void on(CommandSender sender, @Completion("lobby|survival") String name, @Optional Integer minutes) {
            last = Arrays.asList("on", name, minutes);
        }

        @com.jazzkuh.commandlib.common.annotations.Command("maintenance group <name> off")
        public void off(CommandSender sender, String name) {
            last = List.of("off", name);
        }

        @com.jazzkuh.commandlib.common.annotations.Command("maintenance group list")
        public void list(CommandSender sender) {
            last = List.of("list");
        }
    }

    @com.jazzkuh.commandlib.common.annotations.Command("atlas")
    public static class AtlasServers {

        @Subcommand("servers")
        public void servers(CommandSender sender) {
            last = List.of("servers", this);
        }
    }

    public static class AtlasPlayers {

        @com.jazzkuh.commandlib.common.annotations.Command("atlas players <player> kick")
        public void kick(CommandSender sender, String player) {
            last = List.of("kick", player, this);
        }
    }

    private static final AtlasServers SERVERS = new AtlasServers();
    private static final AtlasPlayers PLAYERS = new AtlasPlayers();

    private static CommandManager commands;
    private static TestCommand command;
    private static List<AnnotationCommand> moderation;
    private FakeSender sender;

    @BeforeAll
    public static void startServer() {
        MinecraftServer.init();
        MinestomCommandLoader.setDebug(false);
        MinestomCommandLoader.setFormattingProvider((exception, message) -> Component.text("error: " + message));
        commands = MinecraftServer.getCommandManager();
        command = new TestCommand();
        command.register(commands);
        moderation = MinestomCommandLoader.register(commands, new Moderation());
        MinestomCommandLoader.register(commands, new Maintenance(), SERVERS, PLAYERS);
    }

    @BeforeEach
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
        assertTrue(children.contains(ArgumentInteger.class), children.toString());
        assertTrue(children.contains(ArgumentWord.class), children.toString());
        assertTrue(children.contains(ArgumentLiteral.class), children.toString());
    }

    @Test
    public void handlersRegisterEveryRoot() {
        commands.execute(sender, "kick steve");
        assertEquals(Arrays.asList("kick", "steve", false, java.util.Optional.empty()), last);

        commands.execute(sender, "kick steve --reason spam -s");
        assertEquals(Arrays.asList("kick", "steve", true, java.util.Optional.of("spam")), last);

        commands.execute(sender, "sp 3");
        assertEquals(Arrays.asList("speed", java.util.Optional.of(3)), last);

        commands.execute(sender, "speed");
        assertEquals(Arrays.asList("speed", java.util.Optional.empty()), last);
    }

    @Test
    public void suggestsSwitchesAndFlags() {
        Suggestion suggestion = TabCompleteListener.getSuggestion(sender, "/kick steve --r");

        assertNotNull(suggestion);
        assertEquals(List.of("--reason"), suggestion.getEntries().stream().map(SuggestionEntry::getEntry).toList());
    }

    @Test
    public void commandsCanBeUnregistered() {
        AnnotationCommand temporary = MinestomCommandLoader.register(commands, new Object() {
            @com.jazzkuh.commandlib.common.annotations.Command("temporary")
            public void run(CommandSender sender) {
                last = List.of("temporary");
            }
        }).getFirst();

        assertTrue(commands.commandExists("temporary"));
        temporary.unregister(commands);
        assertFalse(commands.commandExists("temporary"));
    }

    @Test
    public void returnValuesAreSent() {
        commands.execute(sender, "whois");
        commands.execute(sender, "whois jeb_");

        assertEquals(List.of("Notch is online", "jeb_ is online"), sender.out);
    }

    @Test
    public void argumentsInTheMiddleOfAPath() {
        commands.execute(sender, "maintenance group lobby on 15");
        assertEquals(Arrays.asList("on", "lobby", 15), last);

        commands.execute(sender, "maintenance group survival off");
        assertEquals(List.of("off", "survival"), last);

        commands.execute(sender, "maintenance group list");
        assertEquals(List.of("list"), last);

        Suggestion suggestion = TabCompleteListener.getSuggestion(sender, "/maintenance group lo");
        assertNotNull(suggestion);
        assertEquals(List.of("lobby"), suggestion.getEntries().stream().map(SuggestionEntry::getEntry).toList());
    }

    @Test
    public void oneRootFromSeveralClasses() {
        commands.execute(sender, "atlas servers");
        assertEquals(List.of("servers", SERVERS), last);

        commands.execute(sender, "atlas players Notch kick");
        assertEquals(List.of("kick", "Notch", PLAYERS), last);
    }
}
