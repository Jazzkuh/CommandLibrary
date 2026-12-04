package com.jazzkuh.commandlib.paper;

import com.destroystokyo.paper.event.brigadier.AsyncPlayerSendCommandsEvent;
import com.jazzkuh.commandlib.common.brigadier.HiddenAliases;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

final class HiddenAliasListener implements Listener {
    private static final Map<String, HiddenAliases> HIDDEN = new ConcurrentHashMap<>();
    private static final Set<String> LISTENING = ConcurrentHashMap.newKeySet();

    static void listen(Plugin plugin) {
        if (LISTENING.add(plugin.getName())) Bukkit.getPluginManager().registerEvents(new HiddenAliasListener(), plugin);
    }

    static void update(Plugin plugin, String commandName, HiddenAliases hidden) {
        String key = plugin.getName() + ":" + commandName;
        if (hidden.isEmpty()) HIDDEN.remove(key);
        else HIDDEN.put(key, hidden);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onSendCommands(AsyncPlayerSendCommandsEvent<?> event) {
        if (!event.isAsynchronous() && event.hasFiredAsync()) return;
        for (HiddenAliases hidden : HIDDEN.values()) hidden.strip(event.getCommandNode());
    }
}
