package com.jazzkuh.commandlib.velocity;

import com.jazzkuh.commandlib.common.brigadier.HiddenAliases;
import com.jazzkuh.commandlib.common.chat.FormattingProvider;
import com.velocitypowered.api.event.command.PlayerAvailableCommandsEvent;
import com.velocitypowered.api.proxy.ProxyServer;
import lombok.Getter;
import lombok.Setter;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class VelocityCommandLoader {
    private static final Map<String, HiddenAliases> HIDDEN = new ConcurrentHashMap<>();

    @Getter
    @Setter
    private static FormattingProvider formattingProvider;

    @Getter
    private static boolean initialized = false;

    public static synchronized void init(Object plugin, ProxyServer proxy) {
        if (initialized) return;
        initialized = true;
        proxy.getEventManager().register(plugin, PlayerAvailableCommandsEvent.class,
                event -> HIDDEN.values().forEach(hidden -> hidden.strip(event.getRootNode())));
    }

    static void hide(String commandName, HiddenAliases hidden) {
        if (hidden.isEmpty()) HIDDEN.remove(commandName);
        else HIDDEN.put(commandName, hidden);
    }
}
