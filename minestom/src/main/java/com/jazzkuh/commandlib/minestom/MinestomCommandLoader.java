package com.jazzkuh.commandlib.minestom;

import com.jazzkuh.commandlib.common.chat.CommandMessage;
import com.jazzkuh.commandlib.common.chat.CommandMessages;
import com.jazzkuh.commandlib.common.chat.FormattingProvider;
import com.jazzkuh.commandlib.common.resolvers.Resolvers;
import com.jazzkuh.commandlib.minestom.resolvers.GameModeResolver;
import com.jazzkuh.commandlib.minestom.resolvers.PlayerResolver;
import com.jazzkuh.commandlib.minestom.terminal.MinestomTerminal;
import com.jazzkuh.commandlib.minestom.utils.permission.PermissionProvider;
import lombok.Getter;
import lombok.Setter;
import net.minestom.server.entity.GameMode;
import net.minestom.server.entity.Player;

public class MinestomCommandLoader {
    @Getter @Setter
    private static FormattingProvider formattingProvider;

    @Getter @Setter
    private static PermissionProvider permissionProvider;

    @Getter @Setter
    private static boolean debug = true;

    public static void startTerminal() {
        MinestomTerminal.start();
    }

    public static void stopTerminal() {
        MinestomTerminal.stop();
    }

    public static void loadResolvers() {
        Resolvers.register(Player.class, new PlayerResolver(), "players");
        CommandMessages.setArgumentMessage(Player.class, CommandMessage.PLAYER_NOT_FOUND);
        Resolvers.register(GameMode.class, new GameModeResolver(), "gamemodes");
    }
}
