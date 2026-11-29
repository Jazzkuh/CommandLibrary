package com.jazzkuh.commandlib.fabric;

import com.jazzkuh.commandlib.common.chat.CommandMessage;
import com.jazzkuh.commandlib.common.chat.CommandMessages;
import com.jazzkuh.commandlib.common.chat.FormattingProvider;
import com.jazzkuh.commandlib.common.resolvers.Resolvers;
import com.jazzkuh.commandlib.fabric.resolvers.ServerPlayerResolver;
import lombok.Getter;
import lombok.Setter;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public class FabricCommandLoader {
    @Getter
    @Setter
    private static FormattingProvider formattingProvider;

    @Getter
    @Setter
    private static boolean debug = true;

    /**
     * Set once the server starts; resolvers only get a String, so they look players up through this.
     */
    @Getter
    private static MinecraftServer server;

    static {
        ServerLifecycleEvents.SERVER_STARTING.register(starting -> server = starting);
        ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> server = null);
    }

    public static void loadResolvers() {
        Resolvers.register(ServerPlayer.class, new ServerPlayerResolver());
        CommandMessages.setArgumentMessage(ServerPlayer.class, CommandMessage.PLAYER_NOT_FOUND);
    }
}
