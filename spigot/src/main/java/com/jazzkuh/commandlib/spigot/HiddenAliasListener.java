package com.jazzkuh.commandlib.spigot;

import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandSendEvent;
import org.bukkit.plugin.Plugin;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

final class HiddenAliasListener implements Listener {
    private static final Set<String> HIDDEN = ConcurrentHashMap.newKeySet();
    private static final Set<String> LISTENING = ConcurrentHashMap.newKeySet();

    static void hide(Plugin plugin, Set<String> labels) {
        if (labels.isEmpty()) return;
        HIDDEN.addAll(labels);
        if (LISTENING.add(plugin.getName())) Bukkit.getPluginManager().registerEvents(new HiddenAliasListener(), plugin);
    }

    @EventHandler
    public void onSendCommands(PlayerCommandSendEvent event) {
        event.getCommands().removeAll(HIDDEN);
    }
}
