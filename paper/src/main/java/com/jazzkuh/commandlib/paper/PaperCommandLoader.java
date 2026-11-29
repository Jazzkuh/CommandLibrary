package com.jazzkuh.commandlib.paper;

import com.jazzkuh.commandlib.common.chat.FormattingProvider;
import com.jazzkuh.commandlib.spigot.SpigotCommandLoader;
import lombok.Getter;
import lombok.Setter;

public class PaperCommandLoader {
    @Getter
    @Setter
    private static FormattingProvider formattingProvider;

    @Getter
    @Setter
    private static boolean debug = true;

    /**
     * Runs commands from the Bukkit scheduler instead of the thread that received them, a tick later at most.
     * Needed on multithreaded forks, where they would otherwise run alongside other plugin code without a lock.
     */
    @Getter
    @Setter
    private static boolean scheduled = false;

    public static void loadResolvers() {
        SpigotCommandLoader.loadResolvers();
    }
}
