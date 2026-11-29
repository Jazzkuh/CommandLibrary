package com.jazzkuh.commandlib.fabric;

import com.jazzkuh.commandlib.common.AnnotationCommandImpl;
import com.jazzkuh.commandlib.common.AnnotationCommandParser;
import com.jazzkuh.commandlib.common.AnnotationSubCommand;
import com.jazzkuh.commandlib.common.annotations.Main;
import com.jazzkuh.commandlib.common.annotations.Subcommand;
import com.jazzkuh.commandlib.common.brigadier.BrigadierPlatform;
import com.jazzkuh.commandlib.common.brigadier.BrigadierTreeBuilder;
import com.jazzkuh.commandlib.common.exception.CommandException;
import com.mojang.brigadier.tree.LiteralCommandNode;
import com.mojang.serialization.JsonOps;
import me.lucko.fabric.api.permissions.v0.Permissions;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

public class AnnotationCommand implements AnnotationCommandImpl {
    private static final Logger LOGGER = LoggerFactory.getLogger("CommandLibrary");
    private static final BrigadierPlatform<CommandSourceStack> PLATFORM = new BrigadierPlatform<>() {
        @Override
        public Object unwrap(CommandSourceStack source) {
            // Methods declare ServerPlayer for player-only commands, or CommandSourceStack for everyone.
            return source.getEntity() instanceof ServerPlayer player ? player : source;
        }

        @Override
        public boolean hasPermission(CommandSourceStack source, String permission) {
            // Falls back to op level 2 when no permissions mod (e.g. LuckPerms) is installed.
            return Permissions.check(source, permission, PermissionLevel.GAMEMASTERS);
        }

        @Override
        public void sendError(CommandSourceStack source, CommandException exception, String message) {
            source.sendFailure(toMinecraft(source, FabricCommandLoader.getFormattingProvider().formatError(exception, message)));
        }

        @Override
        public void sendUsage(CommandSourceStack source, List<String> lines) {
            AnnotationCommand.sendUsage(source, lines);
        }
    };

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
     * Call from your mod initializer. The command is (re-)added every time the server builds its dispatcher.
     */
    public void register() {
        List<String> allAliases = new ArrayList<>();
        for (AnnotationSubCommand mainCommand : this.mainCommands) {
            allAliases.addAll(mainCommand.getAliases());
            allAliases.addAll(mainCommand.getHiddenAliases());
        }

        CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, selection) -> {
            LiteralCommandNode<CommandSourceStack> node = new BrigadierTreeBuilder<>(PLATFORM).build(this, this.mainCommands, this.subCommands);
            dispatcher.getRoot().addChild(node);
            for (String alias : allAliases) {
                // Executes/requires copied so the bare alias works too; a redirect alone only forwards arguments.
                dispatcher.register(Commands.literal(alias).requires(node.getRequirement()).executes(node.getCommand()).redirect(node));
            }

            if (FabricCommandLoader.isDebug()) {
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
        if (usageMessages.isEmpty()) {
            source.sendFailure(toMinecraft(source, net.kyori.adventure.text.Component.text("No available command syntaxes.", TextColor.fromHexString("#FF6B6B"))));
            return;
        }

        String header = usageMessages.size() == 1 ? "Invalid command syntax. Correct command syntax is: " : "Invalid command syntax. Correct command syntax's are:";
        source.sendSystemMessage(toMinecraft(source, net.kyori.adventure.text.Component.text(header, TextColor.fromHexString("#FBFB00"))));
        for (String usage : usageMessages) {
            source.sendSystemMessage(toMinecraft(source, net.kyori.adventure.text.Component.text(usage, TextColor.fromHexString("#FBFB00"))));
        }
    }
}
