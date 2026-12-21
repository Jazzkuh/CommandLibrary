package com.jazzkuh.commandlib.minestom.utils.permission;

import com.jazzkuh.commandlib.minestom.MinestomCommandLoader;
import lombok.AllArgsConstructor;
import lombok.Getter;
import net.kyori.adventure.text.logger.slf4j.ComponentLogger;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

@Getter
@AllArgsConstructor
public class Permissable {
    private static final ComponentLogger LOGGER = ComponentLogger.logger("CommandLibrary");
    private static final AtomicBoolean WARNED = new AtomicBoolean();

    private final UUID uuid;

    /**
     * Asks the {@link PermissionProvider} whether this player has the permission; the console has every one.
     * Without a provider, or when it fails, the player doesn't have it: Minestom asks while it builds a player's
     * command tree, and an exception there would leave the player without any commands or suggestions.
     */
    public boolean hasPermission(String permission) {
        if (this.uuid == null) return true;

        PermissionProvider provider = MinestomCommandLoader.getPermissionProvider();

        if (provider == null) {
            if (!WARNED.getAndSet(true)) {
                LOGGER.warn("No PermissionProvider is set, so players have no command permissions. Set one with MinestomCommandLoader.setPermissionProvider.");
            }

            return false;
        }

        try {
            return provider.hasPermission(this, permission);
        } catch (RuntimeException exception) {
            LOGGER.error("The PermissionProvider failed on {} for {}", permission, this.uuid, exception);

            return false;
        }
    }
}
