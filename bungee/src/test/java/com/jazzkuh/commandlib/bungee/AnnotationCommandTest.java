package com.jazzkuh.commandlib.bungee;

import com.jazzkuh.commandlib.common.CommandRoot;
import com.jazzkuh.commandlib.common.annotations.Command;
import com.jazzkuh.commandlib.common.annotations.Completion;
import com.jazzkuh.commandlib.common.annotations.Greedy;
import com.jazzkuh.commandlib.common.annotations.Main;
import com.jazzkuh.commandlib.common.annotations.Permission;
import com.jazzkuh.commandlib.common.annotations.Subcommand;
import com.jazzkuh.commandlib.common.resolvers.Resolvers;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.chat.BaseComponent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class AnnotationCommandTest {
    static List<Object> last;

    @Command("party")
    public static class PartyCommand {
        @Main
        public void main(CommandSender sender) {
            last = List.of("main", sender.getName());
        }

        @Subcommand("join")
        public void join(CommandSender sender, @Greedy @Completion("parties") String party) {
            last = List.of("join", party);
        }

        @Subcommand("kick")
        @Permission("party.admin")
        public void kick(CommandSender sender, String name) {
            last = List.of("kick", name);
        }

        @Subcommand("size")
        public void size(CommandSender sender, int size) {
            last = List.of("size", size);
        }
    }

    @Command("secret")
    public static class SecretCommand {
        @Main
        @Permission("secret.use")
        public void main(CommandSender sender) {
            last = List.of("secret");
        }
    }

    record Sender(String name, Set<String> permissions, List<String> out) implements CommandSender {
        Sender(String name, String... permissions) {
            this(name, Set.of(permissions), new ArrayList<>());
        }

        public String getName() {
            return this.name;
        }

        public void sendMessage(String message) {
            this.out.add(message);
        }

        public void sendMessages(String... messages) {
            this.out.addAll(List.of(messages));
        }

        public void sendMessage(BaseComponent... message) {
            for (BaseComponent component : message) this.out.add(component.toPlainText());
        }

        public void sendMessage(BaseComponent message) {
            this.out.add(message.toPlainText());
        }

        public Collection<String> getGroups() {
            return List.of();
        }

        public void addGroups(String... groups) {
        }

        public void removeGroups(String... groups) {
        }

        public boolean hasPermission(String permission) {
            return this.permissions.contains(permission);
        }

        public void setPermission(String permission, boolean value) {
        }

        public Collection<String> getPermissions() {
            return this.permissions;
        }
    }

    private AnnotationCommand party;
    private AnnotationCommand secret;

    @BeforeEach
    public void setUp() {
        last = null;
        Resolvers.register((sender, argument) -> List.of("red team", "blue team"), "parties");
        this.party = new AnnotationCommand(CommandRoot.of(new PartyCommand()).getFirst());
        this.secret = new AnnotationCommand(CommandRoot.of(new SecretCommand()).getFirst());
    }

    private static List<String> list(Iterable<String> values) {
        List<String> list = new ArrayList<>();
        values.forEach(list::add);
        return list;
    }

    @Test
    public void runsMainAndSubcommands() {
        Sender sender = new Sender("bob");

        this.party.execute(sender, new String[0]);
        assertEquals(List.of("main", "bob"), last);

        this.party.execute(sender, new String[]{"join", "red", "team"});
        assertEquals(List.of("join", "red team"), last);

        this.party.execute(sender, new String[]{"size", "4"});
        assertEquals(List.of("size", 4), last);
    }

    @Test
    public void showsUsageForInputThatDoesNotParse() {
        Sender sender = new Sender("bob");

        this.party.execute(sender, new String[]{"size", "four"});

        assertNull(last);
        assertTrue(String.join("\n", sender.out()).contains("party size"));
    }

    @Test
    public void refusesWhoLacksThePermission() {
        Sender sender = new Sender("bob");

        this.secret.execute(sender, new String[0]);
        assertNull(last);
        assertEquals(1, sender.out().size());

        this.secret.execute(new Sender("alice", "secret.use"), new String[0]);
        assertEquals(List.of("secret"), last);
    }

    @Test
    public void completesTheLastWordOnly() {
        Sender sender = new Sender("bob");

        assertEquals(List.of("join", "size"), list(this.party.onTabComplete(sender, new String[]{""})));
        assertEquals(List.of("kick"), list(this.party.onTabComplete(new Sender("alice", "party.admin"), new String[]{"k"})));
        assertEquals(List.of("team"), list(this.party.onTabComplete(sender, new String[]{"join", "red", "t"})));
        assertEquals(List.of("blue team", "red team"), list(this.party.onTabComplete(sender, new String[]{"join", ""})));
    }

    static final class MenuCommand extends AnnotationCommand {
        final List<String> menus = new ArrayList<>();

        MenuCommand(CommandRoot root) {
            super(root);
        }

        @Override
        protected void formatUsage(CommandSender sender) {
            this.menus.add(sender.getName());
        }
    }

    @Test
    public void usageGoesThroughAnOverriddenFormatUsage() {
        MenuCommand party = new MenuCommand(CommandRoot.of(new PartyCommand()).getFirst());
        Sender sender = new Sender("bob");

        party.execute(sender, new String[]{"size"});
        party.execute(sender, new String[]{"size", "big"});

        assertEquals(List.of("bob", "bob"), party.menus);
        assertTrue(sender.out().isEmpty());
        assertNull(last);
    }
}
