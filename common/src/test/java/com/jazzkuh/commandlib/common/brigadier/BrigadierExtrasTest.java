package com.jazzkuh.commandlib.common.brigadier;

import com.jazzkuh.commandlib.common.AnnotationCommandSender;
import com.jazzkuh.commandlib.common.CommandRoot;
import com.jazzkuh.commandlib.common.annotations.Command;
import com.jazzkuh.commandlib.common.annotations.SuggestWith;
import com.jazzkuh.commandlib.common.exception.CommandException;
import com.jazzkuh.commandlib.common.resolvers.ContextualCompletionResolver;
import com.jazzkuh.commandlib.common.resolvers.SuggestionContext;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestion;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class BrigadierExtrasTest {

    record Level(int number) {
    }

    static final List<String> OUT = new ArrayList<>();

    static final BrigadierPlatform<String> PLATFORM = new BrigadierPlatform<>() {
        public Object unwrap(String source) {
            return source;
        }

        public boolean hasPermission(String source, String permission) {
            return true;
        }

        public void sendError(String source, CommandException exception, String message) {
            OUT.add("error: " + message);
        }

        public void sendUsage(String source, List<String> lines) {
            OUT.add("usage");
        }

        @Override
        public void sendResponse(String source, Component component) {
            OUT.add(((TextComponent) component).content());
        }

        @Override
        public ArgumentType<?> argumentType(Class<?> type) {
            return type == Level.class ? IntegerArgumentType.integer(1, 5) : null;
        }

        @Override
        public Object argument(CommandContext<String> context, String name, Class<?> type) {
            return new Level(context.getArgument(name, Integer.class));
        }
    };

    public static class Enchants implements ContextualCompletionResolver<Object> {

        @Override
        public List<String> resolve(AnnotationCommandSender<Object> sender, String arg, SuggestionContext context) {
            return context.raw("item").filter("sword"::equals).map(item -> List.of("sharpness")).orElse(List.of("efficiency"));
        }
    }

    public static class Commands {

        @Command("level")
        public String level(String sender, Level level) {
            return sender + " is level " + level.number();
        }

        @Command("enchant")
        public void enchant(String sender, String item, @SuggestWith(Enchants.class) String enchantment) {
        }
    }

    private final CommandDispatcher<String> dispatcher = new CommandDispatcher<>();

    @BeforeEach
    public void setUp() {
        OUT.clear();

        for (CommandRoot root : CommandRoot.of(new Commands())) {
            this.dispatcher.getRoot().addChild(new BrigadierTreeBuilder<>(PLATFORM).build(root));
        }
    }

    @Test
    public void platformTypesAndRepliesWork() throws CommandSyntaxException {
        this.dispatcher.execute("level 3", "bob");

        assertEquals(List.of("bob is level 3"), OUT);
        assertThrows(CommandSyntaxException.class, () -> this.dispatcher.execute("level 9", "bob"));
    }

    @Test
    public void suggestionsSeeEarlierArguments() throws Exception {
        List<String> sword = this.dispatcher.getCompletionSuggestions(this.dispatcher.parse("enchant sword ", "bob")).get()
                .getList().stream().map(Suggestion::getText).toList();
        List<String> pickaxe = this.dispatcher.getCompletionSuggestions(this.dispatcher.parse("enchant pickaxe ", "bob")).get()
                .getList().stream().map(Suggestion::getText).toList();

        assertEquals(List.of("sharpness"), sword);
        assertEquals(List.of("efficiency"), pickaxe);
    }
}
