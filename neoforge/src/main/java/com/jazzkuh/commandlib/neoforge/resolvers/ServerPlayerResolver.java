package com.jazzkuh.commandlib.neoforge.resolvers;

import com.jazzkuh.commandlib.common.AnnotationCommandSender;
import com.jazzkuh.commandlib.common.resolvers.CompletionResolver;
import com.jazzkuh.commandlib.common.resolvers.ContextResolver;
import com.jazzkuh.commandlib.neoforge.NeoForgeCommandLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

public final class ServerPlayerResolver implements ContextResolver<ServerPlayer>, CompletionResolver<Object> {
    @Override
    public List<String> resolve(AnnotationCommandSender<Object> sender, String arg) {
        MinecraftServer server = NeoForgeCommandLoader.getServer();
        return server == null ? List.of() : List.of(server.getPlayerNames());
    }

    @Override
    public ServerPlayer resolve(String arg) {
        MinecraftServer server = NeoForgeCommandLoader.getServer();
        return server == null ? null : server.getPlayerList().getPlayerByName(arg);
    }
}
