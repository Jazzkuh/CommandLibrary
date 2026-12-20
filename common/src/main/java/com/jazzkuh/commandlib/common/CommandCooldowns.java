package com.jazzkuh.commandlib.common;

import com.jazzkuh.commandlib.common.annotations.Cooldown;
import com.jazzkuh.commandlib.common.chat.CommandMessage;
import com.jazzkuh.commandlib.common.chat.CommandMessages;
import com.jazzkuh.commandlib.common.exception.CooldownException;

import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Keeps track of when each sender last ran a {@link Cooldown} command.
 *
 * <p>Senders are told apart by their unique id when they have a {@code getUniqueId()}, {@code getUuid()} or
 * {@code uuid()} method, as Bukkit, Minestom and Velocity players do, and otherwise by the sender object itself.
 */
public final class CommandCooldowns {
    private static final List<String> ID_METHODS = List.of("getUniqueId", "getUuid", "uuid", "getUUID");
    private static final Map<Key, Instant> LAST_RUN = new ConcurrentHashMap<>();
    private static volatile Function<Object, Object> identity = CommandCooldowns::defaultIdentity;
    private static volatile Clock clock = Clock.systemUTC();

    private CommandCooldowns() {
    }

    private record Key(Method method, Object sender) {
    }

    /**
     * Sets how senders are told apart, for a platform or wrapper the default doesn't recognise.
     */
    public static void setIdentity(Function<Object, Object> senderIdentity) {
        identity = senderIdentity == null ? CommandCooldowns::defaultIdentity : senderIdentity;
    }

    static void setClock(Clock newClock) {
        clock = newClock;
    }

    /**
     * Forgets every cooldown, such as when a plugin reloads.
     */
    public static void reset() {
        LAST_RUN.clear();
    }

    /**
     * Starts the cooldown of {@code method} for {@code sender}, or refuses when it is still running.
     *
     * @throws CooldownException with the time left, when the sender has to wait
     */
    public static void check(Method method, Object sender) throws CooldownException {
        Cooldown cooldown = method.getAnnotation(Cooldown.class);

        if (cooldown == null) {
            return;
        }

        Duration length = Duration.ofMillis(cooldown.unit().toMillis(cooldown.value()));
        Key key = new Key(method, identity.apply(sender));
        Instant now = clock.instant();
        Instant last = LAST_RUN.get(key);

        if (last != null && last.plus(length).isAfter(now)) {
            Duration remaining = Duration.between(now, last.plus(length));

            throw new CooldownException(CommandMessages.get(CommandMessage.COOLDOWN, CommandCooldowns.format(remaining)), remaining);
        }

        LAST_RUN.put(key, now);
    }

    /**
     * @return the time left, such as {@code 1m 5s}, rounded up to whole seconds
     */
    public static String format(Duration remaining) {
        long seconds = Math.max(1, (remaining.toMillis() + 999) / 1000);
        long hours = seconds / 3600;
        long minutes = seconds % 3600 / 60;
        StringBuilder text = new StringBuilder();

        if (hours > 0) {
            text.append(hours).append("h ");
        }

        if (minutes > 0) {
            text.append(minutes).append("m ");
        }

        if (seconds % 60 > 0 || text.isEmpty()) {
            text.append(seconds % 60).append("s");
        }

        return text.toString().trim();
    }

    private static Object defaultIdentity(Object sender) {
        for (String name : ID_METHODS) {
            try {
                Object id = sender.getClass().getMethod(name).invoke(sender);

                return Objects.requireNonNullElse(id, sender);
            } catch (ReflectiveOperationException | RuntimeException ignored) {
            }
        }

        return sender;
    }
}
