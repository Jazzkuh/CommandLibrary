package com.jazzkuh.commandlib.paper;

import com.jazzkuh.commandlib.common.AnnotationCommandImpl;
import com.jazzkuh.commandlib.common.AnnotationCommandParser;
import com.jazzkuh.commandlib.common.AnnotationSubCommand;
import com.jazzkuh.commandlib.common.annotations.Main;
import com.jazzkuh.commandlib.common.annotations.Subcommand;
import com.jazzkuh.commandlib.common.brigadier.BrigadierPlatform;
import com.jazzkuh.commandlib.common.brigadier.BrigadierTreeBuilder;
import com.jazzkuh.commandlib.common.exception.CommandException;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.List;

public class AnnotationCommand implements AnnotationCommandImpl {
    private static BrigadierPlatform<CommandSourceStack> platform(JavaPlugin plugin) {
        return new BrigadierPlatform<>() {
            @Override
            public Object unwrap(CommandSourceStack source) {
                // The executor is the target of "/execute as <entity> run ...", the sender otherwise.
                return source.getExecutor() != null ? source.getExecutor() : source.getSender();
            }

            @Override
            public boolean hasPermission(CommandSourceStack source, String permission) {
                return source.getSender().hasPermission(permission);
            }

            @Override
            public void sendError(CommandSourceStack source, CommandException exception, String message) {
                source.getSender().sendMessage(PaperCommandLoader.getFormattingProvider().formatError(exception, message));
            }

            @Override
            public void sendUsage(CommandSourceStack source, List<String> lines) {
                AnnotationCommand.sendUsage(source.getSender(), lines);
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
                        sender.sendMessage(Component.text(exception.getMessage(), TextColor.fromHexString("#FF6B6B")));
                    }
                });
                return Command.SINGLE_SUCCESS;
            }
        };
    }

    protected final String commandName;
    protected final List<AnnotationSubCommand> mainCommands = new ArrayList<>();
    protected final List<AnnotationSubCommand> subCommands = new ArrayList<>();

    public AnnotationCommand(String commandName) {
        this.commandName = commandName;
        this.init();
    }

    public AnnotationCommand() {
        if (!this.getClass().isAnnotationPresent(com.jazzkuh.commandlib.common.annotations.Command.class)) {
            throw new IllegalArgumentException("AnnotationCommand needs to have a @Command annotation!");
        }

        this.commandName = this.getClass().getAnnotation(com.jazzkuh.commandlib.common.annotations.Command.class).value();
        this.init();
    }

    private void init() {
        this.mainCommands.addAll(AnnotationCommandParser.parseAll(this, Main.class));
        this.subCommands.addAll(AnnotationCommandParser.parseAll(this, Subcommand.class));
    }

    @Override
    public String getCommandName() {
        return this.commandName;
    }

    /**
     * Must be called while the plugin is enabling (onEnable) or from a PluginBootstrap; Paper only accepts
     * command registrations through the COMMANDS lifecycle event.
     */
    public void register(JavaPlugin plugin) {
        List<String> allAliases = new ArrayList<>();
        for (AnnotationSubCommand mainCommand : this.mainCommands) {
            allAliases.addAll(mainCommand.getAliases());
        }
        String description = this.mainCommands.isEmpty() ? null : this.mainCommands.get(0).getDescription();

        // Fires again on /minecraft:reload; building a fresh tree each time keeps that idempotent.
        plugin.getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            event.registrar().register(new BrigadierTreeBuilder<>(platform(plugin)).build(this, this.mainCommands, this.subCommands), description, allAliases);

            if (PaperCommandLoader.isDebug()) {
                plugin.getLogger().info("Registered command: " + this.getCommandName());
                if (!allAliases.isEmpty()) {
                    plugin.getLogger().info("- Registered aliases: " + String.join(", ", allAliases));
                }
            }
        });
    }

    protected void formatUsage(CommandSender sender) {
        sendUsage(sender, AnnotationCommandParser.usageLines(this.getCommandName(), this.mainCommands, this.subCommands, sender::hasPermission));
    }

    private static void sendUsage(CommandSender sender, List<String> usageMessages) {
        if (usageMessages.isEmpty()) {
            sender.sendMessage(Component.text("No available command syntaxes.", TextColor.fromHexString("#FF6B6B")));
            return;
        }

        if (usageMessages.size() == 1) {
            sender.sendMessage(Component.text("Invalid command syntax. Correct command syntax is: ", TextColor.fromHexString("#FBFB00")));
            sender.sendMessage(Component.text(usageMessages.get(0), TextColor.fromHexString("#FBFB00")));
        } else {
            sender.sendMessage(Component.text("Invalid command syntax. Correct command syntax's are:", TextColor.fromHexString("#FBFB00")));
            for (String usage : usageMessages) {
                sender.sendMessage(Component.text(usage, TextColor.fromHexString("#FBFB00")));
            }
        }
    }
}
