package com.jazzkuh.commandlib.common;

import com.jazzkuh.commandlib.common.annotations.*;
import com.jazzkuh.commandlib.common.exception.*;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

public class AnnotationCommandExecutorTest {
    static Object[] last;

    @Command("test")
    public static class TestCommand implements AnnotationCommandImpl {
        @Main
        public void main(String sender, int amount, @Optional TimeUnit unit) {
            last = new Object[]{sender, amount, unit};
        }

        @Subcommand("say")
        @Permission("test.say")
        public void say(String sender, @Greedy String message) {
            last = new Object[]{sender, message};
        }

        @Subcommand("boom")
        public void boom(String sender) {
            throw new IllegalStateException("kaboom");
        }
    }

    private final TestCommand command = new TestCommand();
    private final List<AnnotationSubCommand> mains = AnnotationCommandParser.parseAll(command, Main.class);
    private final List<AnnotationSubCommand> subs = AnnotationCommandParser.parseAll(command, Subcommand.class);

    private void run(AnnotationSubCommand sub, Object sender, String... args) throws CommandException {
        new AnnotationCommandExecutor<>(sub, command).execute(new AnnotationCommandSender<>(sender), args);
    }

    private AnnotationSubCommand sub(String name) {
        return subs.stream().filter(s -> s.getName().equals(name)).findFirst().orElseThrow();
    }

    @Test
    public void resolvesMainWithOptionalEnum() throws CommandException {
        run(mains.get(0), "bob", "5");
        assertArrayEquals(new Object[]{"bob", 5, null}, last);

        run(mains.get(0), "bob", "5", "seconds");
        assertArrayEquals(new Object[]{"bob", 5, TimeUnit.SECONDS}, last);
    }

    @Test
    public void greedyJoinsRest() throws CommandException {
        run(sub("say"), "bob", "say", "hello", "world");
        assertArrayEquals(new Object[]{"bob", "hello world"}, last);
    }

    @Test
    public void errorsMapToMessages() {
        CommandException missing = assertThrows(CommandException.class, () -> run(mains.get(0), "bob"));
        assertNull(CommandErrors.message(missing));

        CommandException badInt = assertThrows(ParameterException.class, () -> run(mains.get(0), "bob", "abc"));
        assertEquals("Cannot resolver parameter abc for type int", CommandErrors.message(badInt));

        assertThrows(PermissionException.class, () -> run(mains.get(0), 42, "5"));

        CommandException boom = assertThrows(ErrorException.class, () -> run(sub("boom"), "bob", "boom"));
        assertEquals("An error occurred while executing this subcommand: kaboom", CommandErrors.message(boom));
    }

    @Test
    public void usageLinesFilterPermissions() {
        assertEquals(List.of("/test <amount> <unit> - No description provided", "/test boom - No description provided"),
                AnnotationCommandParser.usageLines("test", mains, subs, perm -> false).stream().sorted().toList());
    }
}
