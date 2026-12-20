package com.jazzkuh.commandlib.spigot;

import com.jazzkuh.commandlib.common.CommandRoot;
import com.jazzkuh.commandlib.common.annotations.Command;
import com.jazzkuh.commandlib.common.annotations.Completion;
import com.jazzkuh.commandlib.common.annotations.Optional;
import com.jazzkuh.commandlib.common.annotations.Subcommand;
import org.bukkit.command.CommandSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class AnnotationCommandTest {
    static List<Object> last;

    public static class Maintenance {

        @Command("maintenance group <name> on")
        public void on(CommandSender sender, @Completion("lobby|survival") String name, @Optional Integer minutes) {
            last = Arrays.asList("on", name, minutes);
        }

        @Command("maintenance group <name> off")
        public void off(CommandSender sender, String name) {
            last = List.of("off", name);
        }

        @Command("maintenance group list")
        public void list(CommandSender sender) {
            last = List.of("list");
        }
    }

    @Command("atlas")
    public static class AtlasServers {

        @Subcommand("servers")
        public void servers(CommandSender sender) {
            last = List.of("servers", this);
        }
    }

    public static class AtlasPlayers {

        @Command("atlas players <player> kick")
        public void kick(CommandSender sender, String player) {
            last = List.of("kick", player, this);
        }
    }

    private final List<String> messages = new ArrayList<>();
    private final AtlasServers servers = new AtlasServers();
    private final AtlasPlayers players = new AtlasPlayers();
    private CommandSender sender;
    private AnnotationCommand maintenance;
    private AnnotationCommand atlas;

    @BeforeEach
    public void setUp() {
        last = null;
        this.sender = (CommandSender) Proxy.newProxyInstance(CommandSender.class.getClassLoader(), new Class<?>[]{CommandSender.class}, (proxy, method, args) -> switch (method.getName()) {
            case "hasPermission", "isOp" -> true;
            case "getName" -> "bob";
            case "sendMessage" -> {
                if (args[0] instanceof String text) this.messages.add(text);
                yield null;
            }
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> "bob";
            default -> null;
        });

        List<CommandRoot> roots = CommandRoot.merge(new Maintenance(), this.servers, this.players);
        this.maintenance = new AnnotationCommand(roots.stream().filter(root -> root.name().equals("maintenance")).findFirst().orElseThrow());
        this.atlas = new AnnotationCommand(roots.stream().filter(root -> root.name().equals("atlas")).findFirst().orElseThrow());
    }

    @Test
    public void argumentsInTheMiddleOfAPath() {
        this.maintenance.execute(this.sender, "maintenance", new String[]{"group", "lobby", "on", "15"});
        assertEquals(Arrays.asList("on", "lobby", 15), last);

        this.maintenance.execute(this.sender, "maintenance", new String[]{"group", "survival", "off"});
        assertEquals(List.of("off", "survival"), last);

        this.maintenance.execute(this.sender, "maintenance", new String[]{"group", "list"});
        assertEquals(List.of("list"), last);
    }

    @Test
    public void completesPathArguments() {
        assertEquals(List.of("list", "lobby"), this.maintenance.tabComplete(this.sender, "maintenance", new String[]{"group", "l"}).stream().sorted().toList());
        assertEquals(List.of("off", "on"), this.maintenance.tabComplete(this.sender, "maintenance", new String[]{"group", "lobby", "o"}).stream().sorted().toList());
    }

    @Test
    public void oneRootFromSeveralClasses() {
        this.atlas.execute(this.sender, "atlas", new String[]{"servers"});
        assertEquals(List.of("servers", this.servers), last);

        this.atlas.execute(this.sender, "atlas", new String[]{"players", "Notch", "kick"});
        assertEquals(List.of("kick", "Notch", this.players), last);
    }
}
