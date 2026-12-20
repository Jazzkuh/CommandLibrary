package com.jazzkuh.commandlib.common.brigadier;

import com.jazzkuh.commandlib.common.CommandRoot;
import com.jazzkuh.commandlib.common.annotations.Command;
import com.jazzkuh.commandlib.common.annotations.Completion;
import com.jazzkuh.commandlib.common.annotations.Optional;
import com.jazzkuh.commandlib.common.annotations.Subcommand;
import com.jazzkuh.commandlib.common.exception.CommandException;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class BrigadierPathTest {

    static final List<String> OUT = new ArrayList<>();
    static List<Object> last;

    static final BrigadierPlatform<String> PLATFORM = new BrigadierPlatform<>() {
        public Object unwrap(String source) {
            return source;
        }

        public boolean hasPermission(String source, String permission) {
            return true;
        }

        public void sendError(String source, CommandException exception, String message) {
            OUT.add("error: " + message);
        }

        public void sendUsage(String source, List<String> lines) {
            OUT.add("usage");
        }
    };

    public static class Maintenance {

        @Command("maintenance group <name> on")
        public void on(String sender, @Completion("lobby|survival") String name, @Optional Integer minutes) {
            last = Arrays.asList("on", name, minutes);
        }

        @Command("maintenance group <name> off")
        public void off(String sender, String name) {
            last = Arrays.asList("off", name);
        }

        @Command("maintenance group list")
        public void list(String sender) {
            last = List.of("list");
        }

        @Command("maintenance level <level> set")
        public void level(String sender, int level) {
            last = List.of("level", level);
        }
    }

    @Command("atlas")
    public static class AtlasServers {

        @Subcommand("servers")
        public void servers(String sender) {
            last = List.of("servers", this);
        }
    }

    public static class AtlasPlayers {

        @Command("atlas players <player> kick")
        public void kick(String sender, String player) {
            last = List.of("kick", player, this);
        }
    }

    private final CommandDispatcher<String> dispatcher = new CommandDispatcher<>();
    private final AtlasServers servers = new AtlasServers();
    private final AtlasPlayers players = new AtlasPlayers();

    @BeforeEach
    public void setUp() {
        OUT.clear();
        last = null;

        for (CommandRoot root : CommandRoot.merge(new Maintenance(), this.servers, this.players)) {
            this.dispatcher.getRoot().addChild(new BrigadierTreeBuilder<>(PLATFORM).build(root));
        }
    }

    private List<String> suggest(String input) throws Exception {
        return this.dispatcher.getCompletionSuggestions(this.dispatcher.parse(input, "bob")).get().getList().stream().map(Suggestion::getText).toList();
    }

    @Test
    public void argumentsInTheMiddleOfAPath() throws CommandSyntaxException {
        this.dispatcher.execute("maintenance group lobby on", "bob");
        assertEquals(Arrays.asList("on", "lobby", null), last);

        this.dispatcher.execute("maintenance group lobby on 15", "bob");
        assertEquals(Arrays.asList("on", "lobby", 15), last);

        this.dispatcher.execute("maintenance group survival off", "bob");
        assertEquals(List.of("off", "survival"), last);

        this.dispatcher.execute("maintenance group list", "bob");
        assertEquals(List.of("list"), last);

        this.dispatcher.execute("maintenance level 3 set", "bob");
        assertEquals(List.of("level", 3), last);
    }

    @Test
    public void aPathCutShortShowsTheUsage() throws CommandSyntaxException {
        this.dispatcher.execute("maintenance group lobby", "bob");

        assertNull(last);
        assertEquals(List.of("usage"), OUT);
    }

    @Test
    public void suggestsForPathArguments() throws Exception {
        assertEquals(List.of("list", "lobby", "survival"), this.suggest("maintenance group ").stream().sorted().toList());
        assertEquals(List.of("off", "on"), this.suggest("maintenance group lobby ").stream().sorted().toList());
    }

    @Test
    public void oneRootFromSeveralClasses() throws CommandSyntaxException {
        this.dispatcher.execute("atlas servers", "bob");
        assertEquals(List.of("servers", this.servers), last);

        this.dispatcher.execute("atlas players Notch kick", "bob");
        assertEquals(List.of("kick", "Notch", this.players), last);
    }
}
