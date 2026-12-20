package com.jazzkuh.commandlib.bungee;

import com.jazzkuh.commandlib.common.AnnotationCommandImpl;
import com.jazzkuh.commandlib.common.AnnotationCommandParser;
import com.jazzkuh.commandlib.common.AnnotationSubCommand;
import com.jazzkuh.commandlib.common.CommandRoot;
import com.jazzkuh.commandlib.common.brigadier.BrigadierPlatform;
import com.jazzkuh.commandlib.common.brigadier.BrigadierTreeBuilder;
import com.jazzkuh.commandlib.common.chat.CommandMessage;
import com.jazzkuh.commandlib.common.chat.CommandMessages;
import com.jazzkuh.commandlib.common.chat.FormattingProvider;
import com.jazzkuh.commandlib.common.exception.CommandException;
import com.jazzkuh.commandlib.common.exception.PermissionException;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.context.CommandContextBuilder;
import com.mojang.brigadier.context.SuggestionContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.LiteralCommandNode;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.plugin.Command;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.api.plugin.TabExecutor;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * A command on BungeeCord. BungeeCord has no Brigadier API for plugins, so the command keeps a Brigadier tree of
 * its own, built like the trees on Paper and Velocity, and runs and completes its input through it.
 */
public class AnnotationCommand extends Command implements TabExecutor, AnnotationCommandImpl {
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.builder()
            .hexColors().useUnusualXRepeatedCharacterHexFormat().build();
    private final BrigadierPlatform<CommandSender> platform = new BrigadierPlatform<>() {
        @Override
        public Object unwrap(CommandSender source) {
            return source;
        }

        @Override
        public boolean hasPermission(CommandSender source, String permission) {
            return BungeeCommandLoader.hasPermission(source, permission);
        }

        @Override
        public void sendError(CommandSender source, CommandException exception, String message) {
            send(source, FormattingProvider.orDefault(BungeeCommandLoader.getFormattingProvider()).formatError(exception, message));
        }

        @Override
        public void sendUsage(CommandSender source, List<String> lines) {
            AnnotationCommand.this.formatUsage(source);
        }

        @Override
        public void sendResponse(CommandSender source, Component component) {
            send(source, component);
        }

        @Override
        public boolean isDebug() {
            return BungeeCommandLoader.isDebug();
        }
    };

    protected final String commandName;
    protected final List<AnnotationSubCommand> mainCommands = new ArrayList<>();
    protected final List<AnnotationSubCommand> subCommands = new ArrayList<>();
    protected final CommandRoot root;
    private final CommandDispatcher<CommandSender> dispatcher = new CommandDispatcher<>();
    private final LiteralCommandNode<CommandSender> node;

    /**
     * Makes the command for one root of a handler, which may be any object; see
     * {@link BungeeCommandLoader#register}.
     */
    public AnnotationCommand(CommandRoot root) {
        super(root.name(), null, aliases(root));

        this.commandName = root.name();
        this.root = root;
        this.mainCommands.addAll(root.mainCommands());
        this.subCommands.addAll(root.subCommands());
        this.node = new BrigadierTreeBuilder<>(this.platform).build(root);
        this.dispatcher.getRoot().addChild(this.node);
    }

    private static String[] aliases(CommandRoot root) {
        List<String> aliases = new ArrayList<>(root.rootAliases());
        aliases.addAll(AnnotationCommandParser.hiddenRootAliases(root.mainCommands()));
        return aliases.toArray(new String[0]);
    }

    /**
     * @return the object whose methods this command runs
     */
    public Object getHandler() {
        return this.root.handler();
    }

    @Override
    public String getCommandName() {
        return this.commandName;
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (!this.node.canUse(sender)) {
            PermissionException exception = new PermissionException(CommandMessages.get(CommandMessage.NO_PERMISSION));
            this.platform.sendError(sender, exception, exception.getMessage());
            return;
        }

        try {
            this.dispatcher.execute(this.input(args), sender);
        } catch (CommandSyntaxException exception) {
            this.formatUsage(sender);
        }
    }

    @Override
    public Iterable<String> onTabComplete(CommandSender sender, String[] args) {
        String input = this.input(args);
        int wordStart = input.lastIndexOf(' ') + 1;
        String before = input.substring(0, wordStart);
        CommandContextBuilder<CommandSender> context = this.dispatcher.parse(input, sender).getContext();
        SuggestionContext<CommandSender> position = context.findSuggestionContext(input.length());
        CommandContext<CommandSender> built = context.build(input);

        return position.parent.getChildren().stream()
                .filter(child -> child.canUse(sender))
                .flatMap(child -> suggestions(child, built, new SuggestionsBuilder(input, Math.min(position.startPos, input.length()))))
                .map(suggestion -> suggestion.apply(input))
                .filter(completed -> completed.startsWith(before))
                .map(completed -> completed.substring(wordStart))
                .distinct()
                .sorted(String::compareToIgnoreCase)
                .toList();
    }

    private static Stream<Suggestion> suggestions(CommandNode<CommandSender> node, CommandContext<CommandSender> context, SuggestionsBuilder builder) {
        try {
            return node.listSuggestions(context, builder).join().getList().stream();
        } catch (CommandSyntaxException exception) {
            return Stream.empty();
        }
    }

    private String input(String[] args) {
        return args.length == 0 ? this.commandName : this.commandName + " " + String.join(" ", args);
    }

    public void register(Plugin plugin) {
        plugin.getProxy().getPluginManager().registerCommand(plugin, this);

        if (BungeeCommandLoader.isDebug()) {
            plugin.getLogger().info("Registered command: " + this.commandName);
            if (this.getAliases().length > 0) {
                plugin.getLogger().info("- Registered aliases: " + String.join(", ", this.getAliases()));
            }
        }
    }

    public void unregister(Plugin plugin) {
        plugin.getProxy().getPluginManager().unregisterCommand(this);

        if (BungeeCommandLoader.isDebug()) {
            plugin.getLogger().info("Unregistered command: " + this.commandName);
        }
    }

    protected void formatUsage(CommandSender sender) {
        sendUsage(sender, AnnotationCommandParser.usageLines(this.commandName, this.mainCommands, this.subCommands,
                permission -> BungeeCommandLoader.hasPermission(sender, permission)));
    }

    private static void sendUsage(CommandSender sender, List<String> lines) {
        FormattingProvider.usage(BungeeCommandLoader.getFormattingProvider(), lines).forEach(component -> send(sender, component));
    }

    protected static void send(CommandSender sender, Component component) {
        sender.sendMessage(TextComponent.fromLegacy(LEGACY.serialize(component)));
    }
}
