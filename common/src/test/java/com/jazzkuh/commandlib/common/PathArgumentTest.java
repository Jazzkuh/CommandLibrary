package com.jazzkuh.commandlib.common;

import com.jazzkuh.commandlib.common.annotations.Command;
import com.jazzkuh.commandlib.common.annotations.Optional;
import com.jazzkuh.commandlib.common.annotations.Subcommand;
import com.jazzkuh.commandlib.common.exception.ArgumentException;
import com.jazzkuh.commandlib.common.exception.CommandException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class PathArgumentTest {
    static Object[] last;

    public static class Maintenance {

        @Command("maintenance group <name> on")
        public void on(String sender, String name, @Optional Integer minutes) {
            last = new Object[]{"on", name, minutes};
        }

        @Command("maintenance group <name> off")
        public void off(String sender, String name) {
            last = new Object[]{"off", name};
        }
    }

    @Command("atlas")
    public static class AtlasServers {

        @Subcommand("servers")
        public void servers(String sender) {
            last = new Object[]{"servers", this};
        }
    }

    public static class AtlasPlayers {

        @Command("atlas players <player> kick")
        public void kick(String sender, String player) {
            last = new Object[]{"kick", player, this};
        }
    }

    public static class Unknown {

        @Command("thing <missing> do")
        public void run(String sender, String name) {
        }
    }

    public static class OptionalInPath {

        @Command("thing <name> do")
        public void run(String sender, @Optional String name) {
        }
    }

    private static AnnotationSubCommand sub(CommandRoot root, String name) {
        return root.subCommands().stream().filter(sub -> sub.getName().equals(name)).findFirst().orElseThrow();
    }

    @Test
    public void pathArgumentsAreLeftOutOfTheTypedArguments() {
        CommandRoot maintenance = CommandRoot.of(new Maintenance()).getFirst();
        AnnotationSubCommand on = sub(maintenance, "group <name> on");

        assertEquals(List.of("name"), on.pathArguments());
        assertEquals(1, on.pathParameter("name"));
        assertEquals(List.of(2), on.positional());
        assertEquals(" [minutes]", on.getUsage());
        assertEquals(List.of("/maintenance group <name> off - No description provided", "/maintenance group <name> on [minutes] - No description provided"),
                AnnotationCommandParser.usageLines("maintenance", maintenance.mainCommands(), maintenance.subCommands(), permission -> true).stream().sorted().toList());
    }

    @Test
    public void pathArgumentsReachTheirParameter() throws CommandException {
        AnnotationSubCommand on = sub(CommandRoot.of(new Maintenance()).getFirst(), "group <name> on");
        AnnotationCommandExecutor<String> executor = new AnnotationCommandExecutor<>(on, new Maintenance());

        executor.execute(new AnnotationCommandSender<>("bob"), new String[]{"group <name> on", "10"}, Map.of("name", "lobby"));
        assertArrayEquals(new Object[]{"on", "lobby", 10}, last);

        assertThrows(ArgumentException.class, () -> executor.execute(new AnnotationCommandSender<>("bob"), new String[]{"group <name> on"}, Map.of()));
    }

    @Test
    public void mistakesInPathsShowWhenParsed() {
        assertThrows(IllegalArgumentException.class, () -> CommandRoot.of(new Unknown()));
        assertThrows(IllegalArgumentException.class, () -> CommandRoot.of(new OptionalInPath()));
    }

    @Test
    public void rootsFromSeveralClassesKeepTheirOwnHandlers() {
        AtlasServers servers = new AtlasServers();
        AtlasPlayers players = new AtlasPlayers();
        List<CommandRoot> roots = CommandRoot.merge(servers, players);
        CommandRoot atlas = roots.getFirst();

        assertEquals(1, roots.size());
        assertEquals(List.of("servers", "players <player> kick"), atlas.subCommands().stream().map(AnnotationSubCommand::getName).toList());
        assertSame(servers, atlas.handlerOf(sub(atlas, "servers")));
        assertSame(players, atlas.handlerOf(sub(atlas, "players <player> kick")));
    }
}
