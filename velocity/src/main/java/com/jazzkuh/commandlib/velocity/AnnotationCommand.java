package com.jazzkuh.commandlib.velocity;

import com.jazzkuh.commandlib.common.AnnotationCommandImpl;
import com.jazzkuh.commandlib.common.AnnotationCommandParser;
import com.jazzkuh.commandlib.common.AnnotationSubCommand;
import com.jazzkuh.commandlib.common.annotations.Main;
import com.jazzkuh.commandlib.common.annotations.Subcommand;
import com.jazzkuh.commandlib.common.brigadier.BrigadierPlatform;
import com.jazzkuh.commandlib.common.brigadier.BrigadierTreeBuilder;
import com.jazzkuh.commandlib.common.exception.CommandException;
import com.velocitypowered.api.command.BrigadierCommand;
import com.velocitypowered.api.command.CommandManager;
import com.velocitypowered.api.command.CommandMeta;
import com.velocitypowered.api.command.CommandSource;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;

import java.util.ArrayList;
import java.util.List;

public class AnnotationCommand implements AnnotationCommandImpl {
    private static final BrigadierPlatform<CommandSource> PLATFORM = new BrigadierPlatform<>() {
        @Override
        public Object unwrap(CommandSource source) {
            return source;
        }

        @Override
        public boolean hasPermission(CommandSource source, String permission) {
            return source.hasPermission(permission);
        }

        @Override
        public void sendError(CommandSource source, CommandException exception, String message) {
            source.sendMessage(VelocityCommandLoader.getFormattingProvider().formatError(exception, message));
        }

        @Override
        public void sendUsage(CommandSource source, List<String> lines) {
            AnnotationCommand.sendUsage(source, lines);
        }
    };

    protected final String commandName;
    protected final List<AnnotationSubCommand> mainCommands = new ArrayList<>();
    protected final List<AnnotationSubCommand> subCommands = new ArrayList<>();

    public AnnotationCommand() {
        if (!this.getClass().isAnnotationPresent(com.jazzkuh.commandlib.common.annotations.Command.class)) {
            throw new IllegalArgumentException("AnnotationCommand needs to have a @Command annotation!");
        }

        this.commandName = this.getClass().getAnnotation(com.jazzkuh.commandlib.common.annotations.Command.class).value();
        this.mainCommands.addAll(AnnotationCommandParser.parseAll(this, Main.class));
        this.subCommands.addAll(AnnotationCommandParser.parseAll(this, Subcommand.class));
    }

    @Override
    public String getCommandName() {
        return this.commandName;
    }

    public void register(CommandManager commandManager) {
        List<String> allAliases = new ArrayList<>();
        for (AnnotationSubCommand mainCommand : this.mainCommands) {
            allAliases.addAll(mainCommand.getAliases());
        }

        BrigadierCommand command = new BrigadierCommand(new BrigadierTreeBuilder<>(PLATFORM).build(this, this.mainCommands, this.subCommands));
        CommandMeta meta = commandManager.metaBuilder(command).aliases(allAliases.toArray(new String[0])).build();
        commandManager.register(meta, command);
    }

    protected void formatUsage(CommandSource sender) {
        sendUsage(sender, AnnotationCommandParser.usageLines(this.getCommandName(), this.mainCommands, this.subCommands, sender::hasPermission));
    }

    private static void sendUsage(CommandSource sender, List<String> usageMessages) {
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
