package com.jazzkuh.commandlib.minestom;

import com.jazzkuh.commandlib.common.annotations.Command;
import com.jazzkuh.commandlib.common.annotations.Completion;
import com.jazzkuh.commandlib.common.annotations.Main;
import com.jazzkuh.commandlib.common.annotations.Optional;
import com.jazzkuh.commandlib.common.annotations.Permission;
import com.jazzkuh.commandlib.common.annotations.Subcommand;
import com.jazzkuh.commandlib.common.annotations.Switch;
import net.minestom.server.MinecraftServer;
import net.minestom.server.command.builder.suggestion.Suggestion;
import net.minestom.server.command.builder.suggestion.SuggestionEntry;
import net.minestom.server.coordinate.Pos;
import net.minestom.server.entity.Player;
import net.minestom.server.listener.TabCompleteListener;
import net.minestom.server.network.packet.server.play.DeclareCommandsPacket;
import net.minestom.testing.Env;
import net.minestom.testing.EnvTest;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@EnvTest
public class ClientCompletionTest {

    @Command("warp")
    public static class Warp {
        @Main
        public void warp(Player player, @Completion("spawn|mine") String name) {
        }

        @Subcommand("set")
        @Permission("warp.set")
        public void set(Player player, String name, @Switch boolean server) {
        }
    }

    public static class Group {
        @Command("group <name> on")
        public void on(Player player, @Completion("lobby|survival") String name, @Optional Integer minutes) {
        }
    }

    private static List<String> literals(DeclareCommandsPacket packet) {
        return packet.nodes().stream().map(DeclareCommandsPacket.Node::name).filter(name -> name != null && !name.isEmpty()).toList();
    }

    private static List<String> suggest(Player player, String text) {
        Suggestion suggestion = TabCompleteListener.getSuggestion(player, text);
        return suggestion == null ? List.of() : suggestion.getEntries().stream().map(SuggestionEntry::getEntry).toList();
    }

    @Test
    public void playersGetTheCommandTreeAndSuggestionsWithoutAPermissionProvider(Env env) {
        MinestomCommandLoader.setPermissionProvider(null);
        MinestomCommandLoader.register(MinecraftServer.getCommandManager(), new Warp(), new Group());
        Player player = env.createPlayer(env.createFlatInstance(), new Pos(0, 42, 0));
        DeclareCommandsPacket packet = MinecraftServer.getCommandManager().createDeclareCommandsPacket(player);

        assertTrue(literals(packet).containsAll(List.of("warp", "group")), literals(packet).toString());
        assertEquals(List.of("spawn"), suggest(player, "/warp sp"));
        assertEquals(List.of("lobby"), suggest(player, "/group lo"));
    }

    @Test
    public void aFailingPermissionProviderDoesNotBreakTheCommandTree(Env env) {
        MinestomCommandLoader.setPermissionProvider((permissable, permission) -> {
            throw new IllegalStateException("permissions not loaded yet");
        });
        MinestomCommandLoader.register(MinecraftServer.getCommandManager(), new Warp());
        Player player = env.createPlayer(env.createFlatInstance(), new Pos(0, 42, 0));
        DeclareCommandsPacket packet = MinecraftServer.getCommandManager().createDeclareCommandsPacket(player);

        assertTrue(literals(packet).contains("warp"), literals(packet).toString());
        MinestomCommandLoader.setPermissionProvider(null);
    }
}
