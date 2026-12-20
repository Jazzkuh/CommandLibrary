package com.jazzkuh.commandlib.velocity;

import com.jazzkuh.commandlib.common.AnnotationCommandImpl;
import com.jazzkuh.commandlib.common.chat.FormattingProvider;
import com.jazzkuh.commandlib.common.AnnotationCommandParser;
import com.jazzkuh.commandlib.common.AnnotationSubCommand;
import com.jazzkuh.commandlib.common.CommandRoot;
import com.jazzkuh.commandlib.common.brigadier.BrigadierPlatform;
import com.jazzkuh.commandlib.common.brigadier.BrigadierTreeBuilder;
import com.jazzkuh.commandlib.common.brigadier.HiddenAliases;
import com.jazzkuh.commandlib.common.exception.CommandException;
import com.velocitypowered.api.command.BrigadierCommand;
import com.velocitypowered.api.command.CommandManager;
import com.velocitypowered.api.command.CommandMeta;
import com.velocitypowered.api.command.CommandSource;
import net.kyori.adventure.text.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.logging.Logger;

public class AnnotationCommand implements AnnotationCommandImpl {
    private static final Logger LOGGER = Logger.getLogger("CommandLibrary");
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
            source.sendMessage(FormattingProvider.orDefault(VelocityCommandLoader.getFormattingProvider()).formatError(exception, message));
        }

        @Override
        public void sendUsage(CommandSource source, List<String> lines) {
            AnnotationCommand.sendUsage(source, lines);
        }

        @Override
        public void sendResponse(CommandSource source, Component component) {
            source.sendMessage(component);
        }
    };

    protected final String commandName;
    protected final List<AnnotationSubCommand> mainCommands = new ArrayList<>();
    protected final List<AnnotationSubCommand> subCommands = new ArrayList<>();
    protected CommandRoot root;

    public AnnotationCommand() {
        if (!this.getClass().isAnnotationPresent(com.jazzkuh.commandlib.common.annotations.Command.class)) {
            throw new IllegalArgumentException("AnnotationCommand needs to have a @Command annotation!");
        }

        this.commandName = this.getClass().getAnnotation(com.jazzkuh.commandlib.common.annotations.Command.class).value()[0];
        this.init(CommandRoot.of(this, this.commandName));
    }

    /**
     * Makes the command for one root of a handler, which may be any object; see
     * {@link VelocityCommandLoader#register}.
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

    public void register(CommandManager commandManager) {
        List<String> visibleAliases = this.root.rootAliases();
        List<String> hiddenAliases = AnnotationCommandParser.hiddenRootAliases(this.mainCommands);
        List<String> allAliases = new ArrayList<>(visibleAliases);
        allAliases.addAll(hiddenAliases);

        BrigadierCommand command = new BrigadierCommand(new BrigadierTreeBuilder<>(PLATFORM).build(this.root));
        CommandMeta meta = commandManager.metaBuilder(command).aliases(allAliases.toArray(new String[0])).build();
        commandManager.register(meta, command);

        List<String> rootLabels = new ArrayList<>(List.of(this.commandName.toLowerCase(Locale.ROOT)));
        visibleAliases.forEach(alias -> rootLabels.add(alias.toLowerCase(Locale.ROOT)));
        HiddenAliases hidden = HiddenAliases.of(rootLabels, hiddenAliases.stream().map(alias -> alias.toLowerCase(Locale.ROOT)).toList(), this.subCommands);
        VelocityCommandLoader.hide(this.commandName, hidden);
        if (!hidden.isEmpty() && !VelocityCommandLoader.isInitialized()) {
            LOGGER.warning("Hidden aliases of /" + this.commandName + " show in tab completion until VelocityCommandLoader.init(plugin, proxy) is called.");
        }
    }

    protected void formatUsage(CommandSource sender) {
        sendUsage(sender, AnnotationCommandParser.usageLines(this.getCommandName(), this.mainCommands, this.subCommands, sender::hasPermission));
    }

    private static void sendUsage(CommandSource sender, List<String> usageMessages) {
        FormattingProvider.usage(VelocityCommandLoader.getFormattingProvider(), usageMessages).forEach(sender::sendMessage);
    }
}
