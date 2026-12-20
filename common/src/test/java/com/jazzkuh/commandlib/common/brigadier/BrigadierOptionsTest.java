package com.jazzkuh.commandlib.common.brigadier;

import com.jazzkuh.commandlib.common.CommandRoot;
import com.jazzkuh.commandlib.common.annotations.Command;
import com.jazzkuh.commandlib.common.annotations.Flag;
import com.jazzkuh.commandlib.common.annotations.Greedy;
import com.jazzkuh.commandlib.common.annotations.Permission;
import com.jazzkuh.commandlib.common.annotations.Range;
import com.jazzkuh.commandlib.common.annotations.Completion;
import com.jazzkuh.commandlib.common.annotations.Switch;
import com.jazzkuh.commandlib.common.exception.CommandException;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestion;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

public class BrigadierOptionsTest {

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

    public static class Warps {

        @Command("warp")
        public void warp(String sender, @Completion("spawn|mine") String name) {
            last = List.of("warp", name);
        }

        @Command("warp set")
        @Permission("warps.set")
        public void set(String sender, String name, @Switch(shorthand = 's') boolean server) {
            last = List.of("set", name, server);
        }

        @Command(value = "give", aliases = {"g"})
        public void give(String sender, String item, Optional<Integer> amount, @Flag(shorthand = 'n') Optional<String> name, @Switch(shorthand = 'q') boolean quiet) {
            last = Arrays.asList("give", item, amount, name, quiet);
        }

        @Command("speed")
        public void speed(String sender, @Range(min = 1, max = 10) Optional<Integer> speed) {
            last = Arrays.asList("speed", speed);
        }

        @Command("broadcast")
        public void broadcast(String sender, @Greedy String message, @Switch(shorthand = 'u') boolean urgent) {
            last = Arrays.asList("broadcast", message, urgent);
        }
    }

    private final CommandDispatcher<FakeSource> dispatcher = new CommandDispatcher<>();
    private final FakeSource player = new FakeSource("bob");
    private final FakeSource admin = new FakeSource("alice", "warps.set");

    @BeforeEach
    public void setUp() {
        last = null;

        for (CommandRoot root : CommandRoot.of(new Warps())) {
            this.dispatcher.getRoot().addChild(new BrigadierTreeBuilder<>(PLATFORM).build(root));
        }
    }

    private List<String> suggest(String input, FakeSource source) throws Exception {
        return this.dispatcher.getCompletionSuggestions(this.dispatcher.parse(input, source)).get()
                .getList().stream().map(Suggestion::getText).toList();
    }

    @Test
    public void oneHandlerHoldsSeveralRoots() throws CommandSyntaxException {
        this.dispatcher.execute("warp spawn", this.player);
        assertEquals(List.of("warp", "spawn"), last);

        this.dispatcher.execute("warp set home", this.admin);
        assertEquals(List.of("set", "home", false), last);

        this.dispatcher.execute("g stone", this.player);
        assertEquals(Arrays.asList("give", "stone", Optional.empty(), Optional.empty(), false), last);
    }

    @Test
    public void switchesAndFlagsFollowTheArguments() throws CommandSyntaxException {
        this.dispatcher.execute("warp set home -s", this.admin);
        assertEquals(List.of("set", "home", true), last);

        this.dispatcher.execute("give stone 5 --name \"My Stone\" -q", this.player);
        assertEquals(Arrays.asList("give", "stone", Optional.of(5), Optional.of("My Stone"), true), last);

        this.dispatcher.execute("give stone -q 5", this.player);
        assertEquals(Arrays.asList("give", "stone", Optional.of(5), Optional.empty(), true), last);

        this.dispatcher.execute("broadcast server -u restarts soon", this.player);
        assertEquals(Arrays.asList("broadcast", "server restarts soon", true), last);
    }

    @Test
    public void optionalTypedArgumentsAreWrapped() throws CommandSyntaxException {
        this.dispatcher.execute("speed", this.player);
        assertEquals(Arrays.asList("speed", Optional.empty()), last);

        this.dispatcher.execute("speed 4", this.player);
        assertEquals(Arrays.asList("speed", Optional.of(4)), last);

        assertThrows(CommandSyntaxException.class, () -> this.dispatcher.execute("speed 40", this.player));
    }

    @Test
    public void wrongOptionValuesGoThroughThePlatform() throws CommandSyntaxException {
        this.dispatcher.execute("give stone --name", this.player);

        assertEquals(List.of("error: --name needs a value after it"), this.player.out());
    }

    @Test
    public void suggestsValuesAndOptions() throws Exception {
        assertEquals(List.of("spawn"), this.suggest("warp sp", this.player));
        assertEquals(List.of("--name", "--quiet"), this.suggest("give stone 5 --", this.player));
        assertEquals(List.of("--name"), this.suggest("give stone -q --n", this.player));
        assertEquals(List.of("--server"), this.suggest("warp set home -", this.admin));
    }

    @Test
    public void usageShowsOptions() throws CommandSyntaxException {
        this.dispatcher.execute("warp set", this.admin);

        assertEquals(List.of("usage: /warp <name> - No description provided | /warp set <name> [-s] - No description provided"), this.admin.out());
    }
}
