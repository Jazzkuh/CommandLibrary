package com.jazzkuh.commandlib.common;

import com.jazzkuh.commandlib.common.annotations.Async;
import com.jazzkuh.commandlib.common.annotations.Command;
import com.jazzkuh.commandlib.common.annotations.Cooldown;
import com.jazzkuh.commandlib.common.annotations.Default;
import com.jazzkuh.commandlib.common.annotations.Greedy;
import com.jazzkuh.commandlib.common.annotations.SuggestWith;
import com.jazzkuh.commandlib.common.chat.FormattingProvider;
import com.jazzkuh.commandlib.common.exception.CommandErrors;
import com.jazzkuh.commandlib.common.exception.CommandException;
import com.jazzkuh.commandlib.common.exception.CooldownException;
import com.jazzkuh.commandlib.common.exception.ErrorException;
import com.jazzkuh.commandlib.common.exception.PermissionException;
import com.jazzkuh.commandlib.common.exception.ReplyException;
import com.jazzkuh.commandlib.common.resolvers.ContextualCompletionResolver;
import com.jazzkuh.commandlib.common.resolvers.Resolvers;
import com.jazzkuh.commandlib.common.resolvers.SuggestionContext;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

public class CommandExtrasTest {

    record Point(int x, int y) {
    }

    record Actor(String name) {
    }

    static class NotAllowed extends RuntimeException {
    }

    public static class Lore implements ContextualCompletionResolver<Object> {

        @Override
        public List<String> resolve(AnnotationCommandSender<Object> sender, String arg, SuggestionContext context) {
            String item = context.raw("item").orElse("nothing");

            return List.of(item + "-lore");
        }
    }

    public static class Commands {

        @Command("greet")
        public String greet(Actor actor, @Default("world") String target) {
            return "Hello " + target + " from " + actor.name();
        }

        @Command("shout")
        public List<Object> shout(String sender, @Greedy @Default("hey there") String message, @Default("2") int times) {
            List<Object> lines = new ArrayList<>();

            for (int i = 0; i < times; i++) {
                lines.add(Component.text(message));
            }

            return lines;
        }

        @Command("where")
        public Point where(String sender) {
            return new Point(1, 2);
        }

        @Command("nope")
        public void nope(String sender) {
            throw new NotAllowed();
        }

        @Command("crash")
        public void crash(String sender) {
            throw new IllegalStateException("broken");
        }

        @Command("heal")
        @Cooldown(value = 30, unit = TimeUnit.SECONDS)
        public String heal(String sender) {
            return "healed";
        }

        @Command("lookup")
        @Async
        public String lookup(String sender, String name) {
            if (name.equals("missing")) {
                throw new IllegalArgumentException("no such player");
            }

            return Thread.currentThread().getName().startsWith("async-test") ? "found " + name : "wrong thread";
        }

        @Command("lore")
        public void lore(String sender, String item, @SuggestWith(Lore.class) String line) {
        }
    }

    private final Commands handler = new Commands();
    private final List<CommandRoot> roots = CommandRoot.of(this.handler);
    private final List<Component> replies = new ArrayList<>();
    private final List<String> errors = new ArrayList<>();

    @AfterEach
    public void reset() {
        CommandErrors.unhandle(NotAllowed.class);
        CommandCooldowns.reset();
        CommandCooldowns.setClock(Clock.systemUTC());
        CommandResponses.setAsyncExecutor(null);
    }

    private AnnotationCommandExecutor<Object> executor(String name) {
        AnnotationSubCommand main = this.roots.stream().filter(root -> root.name().equals(name)).findFirst().orElseThrow().mainCommands().getFirst();

        return new AnnotationCommandExecutor<>(main, this.handler);
    }

    private Object run(String name, Object sender, String... args) throws CommandException {
        return this.executor(name).executeForResult(new AnnotationCommandSender<>(sender), args);
    }

    private void deliver(Object result) {
        CommandResponses.deliver(result, this.replies::add, (exception, message) -> this.errors.add(message));
    }

    private static String text(Component component) {
        return ((TextComponent) component).content();
    }

    @Test
    public void returnValuesAreSent() throws CommandException {
        Resolvers.registerSender(Actor.class, sender -> sender instanceof String name ? new Actor(name) : null);
        CommandResponses.register(Point.class, point -> Component.text(point.x() + ", " + point.y()));

        this.deliver(this.run("greet", "bob"));
        this.deliver(this.run("shout", "bob"));
        this.deliver(this.run("where", "bob"));
        this.deliver(Optional.empty());
        this.deliver(true);
        this.deliver(42);

        assertEquals(List.of("Hello world from bob", "hey there", "hey there", "1, 2"), this.replies.stream().map(CommandExtrasTest::text).toList());
    }

    @Test
    public void defaultsAreReadAsTyped() throws CommandException {
        this.deliver(this.run("shout", "bob", "hi"));

        assertEquals(List.of("hi", "hi"), this.replies.stream().map(CommandExtrasTest::text).toList());
    }

    @Test
    public void sendersThatCantBeMadeAreRefused() {
        Resolvers.registerSender(Actor.class, sender -> sender instanceof String name ? new Actor(name) : null);

        assertThrows(PermissionException.class, () -> this.run("greet", 42));
    }

    @Test
    public void exceptionsGoThroughTheirHandler() {
        Component denied = Component.text("You may not.");

        assertInstanceOf(ErrorException.class, assertThrows(CommandException.class, () -> this.run("nope", "bob")));

        CommandErrors.handle(NotAllowed.class, exception -> denied);

        ReplyException reply = assertInstanceOf(ReplyException.class, assertThrows(CommandException.class, () -> this.run("nope", "bob")));
        assertSame(denied, FormattingProvider.orDefault(null).formatError(reply, CommandErrors.message(reply)));

        CommandErrors.handle(RuntimeException.class, exception -> "Something broke: " + exception.getMessage());

        CommandException crash = assertThrows(CommandException.class, () -> this.run("crash", "bob"));
        assertEquals("Something broke: broken", CommandErrors.message(crash));

        CommandErrors.unhandle(RuntimeException.class);
    }

    @Test
    public void cooldownsKeepSendersApart() throws CommandException {
        Instant start = Instant.parse("2026-12-20T12:00:00Z");

        CommandCooldowns.setClock(Clock.fixed(start, ZoneOffset.UTC));

        assertEquals("healed", this.run("heal", "bob"));
        assertEquals("healed", this.run("heal", "alice"));

        CooldownException wait = assertThrows(CooldownException.class, () -> this.run("heal", "bob"));
        assertEquals(Duration.ofSeconds(30), wait.remaining());
        assertEquals("You can use this command again in 30s.", wait.getMessage());

        CommandCooldowns.setClock(Clock.fixed(start.plusSeconds(31), ZoneOffset.UTC));
        assertEquals("healed", this.run("heal", "bob"));
    }

    @Test
    public void asyncCommandsReplyWhenDone() throws Exception {
        CommandResponses.setAsyncExecutor(task -> new Thread(task, "async-test").start());

        Object found = this.run("lookup", "bob", "Notch");
        Object missing = this.run("lookup", "bob", "missing");

        assertInstanceOf(CompletableFuture.class, found);
        ((CompletableFuture<?>) found).handle((value, thrown) -> value).get(5, TimeUnit.SECONDS);
        ((CompletableFuture<?>) missing).handle((value, thrown) -> value).get(5, TimeUnit.SECONDS);

        this.deliver(found);
        this.deliver(missing);

        assertEquals(List.of("found Notch"), this.replies.stream().map(CommandExtrasTest::text).toList());
        assertEquals(List.of("An error occurred while executing this subcommand: no such player"), this.errors);
    }

    @Test
    public void suggestionsSeeEarlierArguments() {
        Method lore = this.executor("lore").subCommand().getMethod();

        assertEquals(List.of("sword-lore"), CommandInput.complete(lore, CommandParameters.positional(lore), "sword ", "bob").options());
    }
}
