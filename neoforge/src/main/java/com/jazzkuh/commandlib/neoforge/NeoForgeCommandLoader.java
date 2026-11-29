package com.jazzkuh.commandlib.neoforge;

import com.jazzkuh.commandlib.common.chat.CommandMessage;
import com.jazzkuh.commandlib.common.chat.CommandMessages;
import com.jazzkuh.commandlib.common.chat.FormattingProvider;
import com.jazzkuh.commandlib.common.resolvers.Resolvers;
import com.jazzkuh.commandlib.neoforge.resolvers.ServerPlayerResolver;
import lombok.Getter;
import lombok.Setter;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.server.permission.PermissionAPI;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import net.neoforged.neoforge.server.permission.nodes.PermissionTypes;

import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class NeoForgeCommandLoader {
    @Getter
    @Setter
    private static FormattingProvider formattingProvider;

    @Getter
    @Setter
    private static boolean debug = true;

    @Getter
    private static MinecraftServer server;

    private static final Map<String, PermissionNode<Boolean>> PERMISSION_NODES = new ConcurrentHashMap<>();

    static {
        NeoForge.EVENT_BUS.addListener(ServerStartingEvent.class, event -> server = event.getServer());
        NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> server = null);
        NeoForge.EVENT_BUS.addListener(PermissionGatherEvent.Nodes.class, event -> event.addNodes(new ArrayList<PermissionNode<?>>(PERMISSION_NODES.values())));
    }

    public static void loadResolvers() {
        Resolvers.register(ServerPlayer.class, new ServerPlayerResolver());
        CommandMessages.setArgumentMessage(ServerPlayer.class, CommandMessage.PLAYER_NOT_FOUND);
    }

    static void declarePermission(String permission) {
        int dot = permission.indexOf('.');
        String namespace = dot < 0 ? "" : permission.substring(0, dot);
        String path = permission.substring(dot + 1);
        if (dot < 0 || !Identifier.isValidNamespace(namespace) || !Identifier.isValidPath(path)) {
            throw new IllegalArgumentException("NeoForge permissions must look like 'namespace.path' using a-z, 0-9, '_', '-' and '.', got: " + permission);
        }

        PERMISSION_NODES.computeIfAbsent(permission, key -> new PermissionNode<>(namespace, path, PermissionTypes.BOOLEAN,
                (player, uuid, contexts) -> player != null && player.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)));
    }

    static boolean hasPermission(CommandSourceStack source, String permission) {
        PermissionNode<Boolean> node = PERMISSION_NODES.get(permission);
        if (node != null && source.getEntity() instanceof ServerPlayer player && PermissionAPI.getRegisteredNodes().contains(node)) {
            return PermissionAPI.getPermission(player, node);
        }
        return source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }
}
