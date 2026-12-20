package com.jazzkuh.commandlib.neoforge;

import com.jazzkuh.commandlib.common.AnnotationCommandImpl;
import com.jazzkuh.commandlib.common.chat.FormattingProvider;
import com.jazzkuh.commandlib.common.AnnotationCommandParser;
import com.jazzkuh.commandlib.common.AnnotationSubCommand;
import com.jazzkuh.commandlib.common.CommandRoot;
import com.jazzkuh.commandlib.common.brigadier.BrigadierPlatform;
import com.jazzkuh.commandlib.common.brigadier.BrigadierTreeBuilder;
import com.jazzkuh.commandlib.common.exception.CommandException;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.LiteralCommandNode;
import com.mojang.serialization.JsonOps;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

public class AnnotationCommand implements AnnotationCommandImpl {
    private static final Logger LOGGER = LoggerFactory.getLogger("CommandLibrary");
    private static final BrigadierPlatform<CommandSourceStack> PLATFORM = new BrigadierPlatform<>() {
        @Override
        public Object unwrap(CommandSourceStack source) {
            return source.getEntity() instanceof ServerPlayer player ? player : source;
        }

        @Override
        public boolean hasPermission(CommandSourceStack source, String permission) {
            return NeoForgeCommandLoader.hasPermission(source, permission);
        }

        @Override
        public void sendError(CommandSourceStack source, CommandException exception, String message) {
            source.sendFailure(toMinecraft(source, FormattingProvider.orDefault(NeoForgeCommandLoader.getFormattingProvider()).formatError(exception, message)));
        }

        @Override
        public boolean isDebug() {
            return NeoForgeCommandLoader.isDebug();
        }

        @Override
        public void sendUsage(CommandSourceStack source, List<String> lines) {
            AnnotationCommand.sendUsage(source, lines);
        }

        @Override
        public void sendResponse(CommandSourceStack source, net.kyori.adventure.text.Component component) {
            source.sendSystemMessage(toMinecraft(source, component));
        }
    };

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
     * {@link NeoForgeCommandLoader#register}.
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

    public void register() {
        List<String> allAliases = new ArrayList<>(this.root.rootAliases());
        allAliases.addAll(AnnotationCommandParser.hiddenRootAliases(this.mainCommands));
        Stream.concat(this.mainCommands.stream(), this.subCommands.stream())
                .map(AnnotationSubCommand::getPermission)
                .filter(Objects::nonNull)
                .forEach(NeoForgeCommandLoader::declarePermission);

        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, event -> {
            CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
            LiteralCommandNode<CommandSourceStack> node = new BrigadierTreeBuilder<>(PLATFORM).build(this.root);
            dispatcher.getRoot().addChild(node);
            for (String alias : allAliases) {
                dispatcher.register(Commands.literal(alias).requires(node.getRequirement()).executes(node.getCommand()).redirect(node));
            }

            if (NeoForgeCommandLoader.isDebug()) {
                LOGGER.info("Registered command: {}", this.getCommandName());
                if (!allAliases.isEmpty()) LOGGER.info("- Registered aliases: {}", String.join(", ", allAliases));
            }
        });
    }

    private static Component toMinecraft(CommandSourceStack source, net.kyori.adventure.text.Component component) {
        return ComponentSerialization.CODEC
                .parse(source.getServer().registryAccess().createSerializationContext(JsonOps.INSTANCE), GsonComponentSerializer.gson().serializeToTree(component))
                .getOrThrow();
    }

    private static void sendUsage(CommandSourceStack source, List<String> usageMessages) {
        List<net.kyori.adventure.text.Component> components = FormattingProvider.usage(NeoForgeCommandLoader.getFormattingProvider(), usageMessages);
        if (usageMessages.isEmpty()) source.sendFailure(toMinecraft(source, components.get(0)));
        else components.forEach(component -> source.sendSystemMessage(toMinecraft(source, component)));
    }
}
