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

    @Getter
    @Setter
    private static boolean scheduled = false;

    public static void loadResolvers() {
        SpigotCommandLoader.loadResolvers();
    }
}
