package com.jazzkuh.commandlib.common;

import com.jazzkuh.commandlib.common.annotations.Flag;
import com.jazzkuh.commandlib.common.annotations.Greedy;
import com.jazzkuh.commandlib.common.annotations.Range;
import com.jazzkuh.commandlib.common.annotations.Completion;
import com.jazzkuh.commandlib.common.annotations.Switch;
import com.jazzkuh.commandlib.common.exception.ArgumentException;
import com.jazzkuh.commandlib.common.exception.CommandErrors;
import com.jazzkuh.commandlib.common.exception.CommandException;
import com.jazzkuh.commandlib.common.exception.ParameterException;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

public class CommandInputTest {

    public static class Commands {

        public void kick(String sender, String target, Optional<Integer> minutes, @Switch(shorthand = 's') boolean silent,
                         @Switch(shorthand = 'f') boolean force, @Flag(shorthand = 'r') @Completion({"spam", "grief"}) Optional<String> reason) {
        }

        public void say(String sender, @Greedy String message, @Switch(shorthand = 'b') boolean broadcast) {
        }

        public void pause(String sender, @Flag("for") @Range(min = 1, max = 60) int seconds, @Flag Optional<TimeUnit> unit) {
        }

        public void move(String sender, int x, int y) {
        }
    }

    private Object[] resolve(String name, String input) throws CommandException {
        Method method = CommandInputTest.method(name);
        Object[] resolved = new Object[method.getParameterCount()];

        resolved[0] = "bob";
        CommandInput.resolve(method, CommandParameters.positional(method), CommandInput.parse(input), resolved);

        return resolved;
    }

    private static Method method(String name) {
        return Arrays.stream(Commands.class.getMethods()).filter(method -> method.getName().equals(name)).findFirst().orElseThrow();
    }

    private List<String> complete(String name, String input) {
        Method method = CommandInputTest.method(name);

        return CommandInput.complete(method, CommandParameters.positional(method), input, "bob").options();
    }

    @Test
    public void optionalParametersAreEmptyWhenLeftOut() throws CommandException {
        assertArrayEquals(new Object[]{"bob", "steve", Optional.empty(), false, false, Optional.empty()}, this.resolve("kick", "steve"));
        assertArrayEquals(new Object[]{"bob", "steve", Optional.of(5), false, false, Optional.empty()}, this.resolve("kick", "steve 5"));
    }

    @Test
    public void switchesAndFlagsGoAnywhere() throws CommandException {
        Object[] before = this.resolve("kick", "-s steve --reason spam 5");
        Object[] after = this.resolve("kick", "steve 5 --silent -r spam");

        assertArrayEquals(new Object[]{"bob", "steve", Optional.of(5), true, false, Optional.of("spam")}, before);
        assertArrayEquals(before, after);
    }

    @Test
    public void shorthandSwitchesCombine() throws CommandException {
        assertArrayEquals(new Object[]{"bob", "steve", Optional.empty(), true, true, Optional.empty()}, this.resolve("kick", "steve -sf"));
        assertArrayEquals(new Object[]{"bob", "steve", Optional.empty(), true, false, Optional.of("grief")}, this.resolve("kick", "steve -sr grief"));
    }

    @Test
    public void flagValuesCanUseEqualsAndQuotes() throws CommandException {
        assertEquals(Optional.of("being rude"), this.resolve("kick", "steve --reason=\"being rude\"")[5]);
        assertEquals(Optional.of("being rude"), this.resolve("kick", "steve --reason \"being rude\"")[5]);
    }

    @Test
    public void wordsThatAreNoOptionStayPositional() throws CommandException {
        assertArrayEquals(new Object[]{"bob", -5, -3}, this.resolve("move", "-5 -3"));
        assertEquals("-x", this.resolve("kick", "-x")[1]);
        assertEquals("-s", this.resolve("kick", "-- -s")[1]);
    }

    @Test
    public void greedyTextLeavesSwitchesOut() throws CommandException {
        assertArrayEquals(new Object[]{"bob", "hello there world", true}, this.resolve("say", "hello -b there world"));
    }

    @Test
    public void requiredFlagsAndValuesAreChecked() throws CommandException {
        assertThrows(ArgumentException.class, () -> this.resolve("pause", ""));
        assertArrayEquals(new Object[]{"bob", 30, Optional.of(TimeUnit.SECONDS)}, this.resolve("pause", "--for 30 --unit seconds"));

        ParameterException missing = assertThrows(ParameterException.class, () -> this.resolve("pause", "--for"));
        assertEquals("--for needs a value after it", CommandErrors.message(missing));

        ParameterException tooBig = assertThrows(ParameterException.class, () -> this.resolve("pause", "--for 90"));
        assertEquals("90 must not be more than 60", CommandErrors.message(tooBig));
    }

    @Test
    public void completesOptionNamesAndValues() {
        assertEquals(List.of("--silent", "--force", "--reason"), this.complete("kick", "steve -"));
        assertEquals(List.of("--force", "--reason"), this.complete("kick", "steve --silent -"));
        assertEquals(List.of("spam"), this.complete("kick", "steve --reason sp"));
        assertEquals(List.of("spam", "grief"), this.complete("kick", "steve -r "));
        assertEquals(List.of("seconds"), this.complete("pause", "--for 5 --unit sec"));
    }

    @Test
    public void tokenizeKeepsQuotedWordsTogether() {
        List<CommandInput.Token> tokens = CommandInput.tokenize("give \"My Sword\" ");

        assertEquals(List.of(new CommandInput.Token("give", 0, "give"), new CommandInput.Token("My Sword", 5, "\"My Sword\""), new CommandInput.Token("", 16, "")), tokens);
    }
}
