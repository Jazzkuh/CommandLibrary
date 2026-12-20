package com.jazzkuh.commandlib.paper;

import com.jazzkuh.commandlib.common.AnnotationCommandImpl;
import com.jazzkuh.commandlib.common.chat.FormattingProvider;
import com.jazzkuh.commandlib.common.AnnotationCommandParser;
import com.jazzkuh.commandlib.common.AnnotationSubCommand;
import com.jazzkuh.commandlib.common.CommandRoot;
import com.jazzkuh.commandlib.common.brigadier.BrigadierPlatform;
import com.jazzkuh.commandlib.common.brigadier.BrigadierTreeBuilder;
import com.jazzkuh.commandlib.common.brigadier.HiddenAliases;
import com.jazzkuh.commandlib.common.exception.CommandException;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import com.jazzkuh.commandlib.spigot.SpigotCommandLoader;
import com.mojang.brigadier.arguments.ArgumentType;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import io.papermc.paper.command.brigadier.argument.resolvers.selector.EntitySelectorArgumentResolver;
import io.papermc.paper.command.brigadier.argument.resolvers.selector.PlayerSelectorArgumentResolver;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

public class AnnotationCommand implements AnnotationCommandImpl {
    private static BrigadierPlatform<CommandSourceStack> platform(JavaPlugin plugin) {
        return new BrigadierPlatform<>() {
            @Override
            public Object unwrap(CommandSourceStack source) {
                return source.getExecutor() != null ? source.getExecutor() : source.getSender();
            }

            @Override
            public boolean hasPermission(CommandSourceStack source, String permission) {
                return SpigotCommandLoader.hasPermission(source.getSender(), permission);
            }

            @Override
            public void sendError(CommandSourceStack source, CommandException exception, String message) {
                source.getSender().sendMessage(FormattingProvider.orDefault(PaperCommandLoader.getFormattingProvider()).formatError(exception, message));
            }

            @Override
            public boolean isDebug() {
                return PaperCommandLoader.isDebug();
            }

            @Override
            public void sendUsage(CommandSourceStack source, List<String> lines) {
                AnnotationCommand.sendUsage(source.getSender(), lines);
            }

            @Override
            public void sendResponse(CommandSourceStack source, Component component) {
                source.getSender().sendMessage(component);
            }

            @Override
            public ArgumentType<?> argumentType(Class<?> type) {
                if (type == Player.class) return ArgumentTypes.player();
                if (type == Entity.class) return ArgumentTypes.entity();
                if (type == World.class) return ArgumentTypes.world();
                return null;
            }

            @Override
            public Object argument(CommandContext<CommandSourceStack> context, String name, Class<?> type) throws CommandSyntaxException {
                if (type == Player.class) return context.getArgument(name, PlayerSelectorArgumentResolver.class).resolve(context.getSource()).getFirst();
                if (type == Entity.class) return context.getArgument(name, EntitySelectorArgumentResolver.class).resolve(context.getSource()).getFirst();
                return context.getArgument(name, type);
            }

            @Override
            public int execute(CommandContext<CommandSourceStack> context, Command<CommandSourceStack> command) throws CommandSyntaxException {
                if (!PaperCommandLoader.isScheduled()) return command.run(context);

                Bukkit.getScheduler().runTask(plugin, () -> {
                    CommandSender sender = context.getSource().getSender();
                    if (sender instanceof Player player && !player.isOnline()) return;
                    try {
                        command.run(context);
                    } catch (CommandSyntaxException exception) {
                        sender.sendMessage(FormattingProvider.orDefault(PaperCommandLoader.getFormattingProvider())
                                .formatError(new CommandException(exception.getMessage()), exception.getMessage()));
                    }
                });
                return Command.SINGLE_SUCCESS;
            }
        };
    }

    protected final String commandName;
    protected final List<AnnotationSubCommand> mainCommands = new ArrayList<>();
    protected final List<AnnotationSubCommand> subCommands = new ArrayList<>();
    protected CommandRoot root;

    public AnnotationCommand(String commandName) {
        this.commandName = commandName;
        this.init(CommandRoot.of(this, commandName));
    }

    public AnnotationCommand() {
        if (!this.getClass().isAnnotationPresent(com.jazzkuh.commandlib.common.annotations.Command.class)) {
            throw new IllegalArgumentException("AnnotationCommand needs to have a @Command annotation!");
        }

        this.commandName = this.getClass().getAnnotation(com.jazzkuh.commandlib.common.annotations.Command.class).value()[0];
        this.init(CommandRoot.of(this, this.commandName));
    }

    /**
     * Makes the command for one root of a handler, which may be any object; see
     * {@link PaperCommandLoader#register}.
     */
    public AnnotationCommand(CommandRoot root) {
        this.commandName = root.name();
        this.init(root);
    }

    private void init(CommandRoot root) {
        this.root = root;
        this.mainCommands.addAll(root.mainCommands());
        this.subCommands.addAll(root.subCommands());
    }

    /**
     * @return the object whose methods this command runs: the command itself, or the handler it was made for
     */
    public Object getHandler() {
        return this.root.handler();
    }

    @Override
    public String getCommandName() {
        return this.commandName;
    }

    public void register(JavaPlugin plugin) {
        List<String> visibleAliases = this.root.rootAliases();
        List<String> hiddenAliases = AnnotationCommandParser.hiddenRootAliases(this.mainCommands);
        List<String> allAliases = new ArrayList<>(visibleAliases);
        allAliases.addAll(hiddenAliases);
        String description = this.mainCommands.isEmpty() ? null : this.mainCommands.get(0).getDescription();

        boolean hides = !hiddenAliases.isEmpty() || !AnnotationCommandParser.hiddenPrefixes(this.subCommands).isEmpty();
        if (hides) HiddenAliasListener.listen(plugin);

        plugin.getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            Set<String> registered = event.registrar().register(new BrigadierTreeBuilder<>(platform(plugin)).build(this.root), description, allAliases);
            if (hides) {
                Set<String> hiddenLabels = registered.stream().filter(label -> hiddenAliases.contains(label.substring(label.indexOf(':') + 1))).collect(Collectors.toSet());
                Set<String> rootLabels = registered.stream().filter(label -> !hiddenLabels.contains(label)).collect(Collectors.toSet());
                HiddenAliasListener.update(plugin, this.getCommandName(), HiddenAliases.of(rootLabels, hiddenLabels, this.subCommands));
            }

            if (PaperCommandLoader.isDebug()) {
                plugin.getLogger().info("Registered command: " + this.getCommandName());
                if (!visibleAliases.isEmpty()) {
                    plugin.getLogger().info("- Registered aliases: " + String.join(", ", visibleAliases));
                }
                if (!hiddenAliases.isEmpty()) {
                    plugin.getLogger().info("- Registered hidden aliases: " + String.join(", ", hiddenAliases));
                }
            }
        });
    }

    protected void formatUsage(CommandSender sender) {
        sendUsage(sender, AnnotationCommandParser.usageLines(this.getCommandName(), this.mainCommands, this.subCommands, permission -> SpigotCommandLoader.hasPermission(sender, permission)));
    }

    private static void sendUsage(CommandSender sender, List<String> usageMessages) {
        FormattingProvider.usage(PaperCommandLoader.getFormattingProvider(), usageMessages).forEach(sender::sendMessage);
    }
}
