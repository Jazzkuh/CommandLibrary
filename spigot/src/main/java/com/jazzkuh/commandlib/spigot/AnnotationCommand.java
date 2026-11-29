package com.jazzkuh.commandlib.spigot;

import com.jazzkuh.commandlib.common.chat.CommandMessage;
import com.jazzkuh.commandlib.common.chat.CommandMessages;
import com.jazzkuh.commandlib.common.*;
import com.jazzkuh.commandlib.common.chat.FormattingProvider;
import com.jazzkuh.commandlib.common.annotations.Main;
import com.jazzkuh.commandlib.common.annotations.Subcommand;
import com.jazzkuh.commandlib.common.exception.CommandErrors;
import com.jazzkuh.commandlib.common.exception.CommandException;
import com.jazzkuh.commandlib.common.exception.PermissionException;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class AnnotationCommand extends Command implements AnnotationCommandImpl {
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.builder()
            .hexColors().useUnusualXRepeatedCharacterHexFormat().build();

    protected final String commandName;
    protected final List<AnnotationSubCommand> mainCommands = new ArrayList<>();
    protected final List<AnnotationSubCommand> subCommands = new ArrayList<>();

    public AnnotationCommand(String commandName) {
        super(commandName);

        this.commandName = commandName;
        this.setName(commandName);
        this.init();
    }

    public AnnotationCommand() {
        super("__annotation_command__");
        if (!this.getClass().isAnnotationPresent(com.jazzkuh.commandlib.common.annotations.Command.class)) {
            throw new IllegalArgumentException("AnnotationCommand needs to have a @Command annotation!");
        }

        this.commandName = this.getClass().getAnnotation(com.jazzkuh.commandlib.common.annotations.Command.class).value();
        this.setName(this.commandName);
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

    @Override
    public boolean execute(@NotNull CommandSender sender, @NotNull String label, @NotNull String[] args) {
        if (args.length < 1) {
            if (this.mainCommands.isEmpty()) {
                this.formatUsage(sender);
                return true;
            }

            if (this.mainCommands.size() == 1) {
                if (this.showsUsageInstead(sender)) this.formatUsage(sender);
                else this.executeCommand(this.mainCommands.get(0), sender, args);
                return true;
            }

            this.formatUsage(sender);
            return true;
        }

        AnnotationSubCommand match = null;
        int matchLength = 0;
        for (AnnotationSubCommand subCommand : subCommands) {
            int length = matchLength(subCommand, args);
            if (length > matchLength) {
                match = subCommand;
                matchLength = length;
            }
        }

        if (match != null) {
            String[] effectiveArgs = matchLength > 1 ? collapse(args, matchLength, match.getName()) : args;
            this.executeCommand(match, sender, effectiveArgs);
            return true;
        }

        if (!this.mainCommands.isEmpty()) {
            if (this.mainCommands.size() == 1) {
                this.executeCommand(this.mainCommands.get(0), sender, args);
                return true;
            }

            this.formatUsage(sender);
            return true;
        }

        this.formatUsage(sender);
        return true;
    }

    private boolean showsUsageInstead(CommandSender sender) {
        return !AnnotationCommandParser.permitted(this.mainCommands.get(0), this.mainCommands, sender::hasPermission)
                && AnnotationCommandParser.anyPermitted(this.mainCommands, this.subCommands, sender::hasPermission);
    }

    private void executeCommand(AnnotationSubCommand subCommand, CommandSender sender, String[] args) {
        if (!AnnotationCommandParser.permitted(subCommand, this.mainCommands, sender::hasPermission)) {
            PermissionException permissionException = new PermissionException(CommandMessages.get(CommandMessage.NO_PERMISSION));
            send(sender, FormattingProvider.orDefault(SpigotCommandLoader.getFormattingProvider()).formatError(permissionException, permissionException.getMessage()));
            return;
        }

        AnnotationCommandExecutor<CommandSender> commandExecutor = new AnnotationCommandExecutor<>(subCommand, this);
        AnnotationCommandSender<CommandSender> commandSender = new AnnotationCommandSender<>(sender);

        try {
            commandExecutor.execute(commandSender, args);
        } catch (CommandException commandException) {
            String message = CommandErrors.message(commandException);
            if (message == null) this.formatUsage(sender);
            else send(sender, FormattingProvider.orDefault(SpigotCommandLoader.getFormattingProvider()).formatError(commandException, message));
        }
    }

    @Override
    @NotNull
    public List<String> tabComplete(@NotNull CommandSender sender, @NotNull String alias, @NotNull String[] args) {
        Set<String> options = new LinkedHashSet<>();
        AnnotationCommandSender<CommandSender> commandSender = new AnnotationCommandSender<>(sender);

        for (AnnotationSubCommand mainCommand : this.mainCommands) {
            if (mainCommand.getPermission() == null || sender.hasPermission(mainCommand.getPermission())) {
                AnnotationCommandExecutor<CommandSender> mainCommandExecutor = new AnnotationCommandExecutor<>(mainCommand, this);
                options.addAll(mainCommandExecutor.complete(commandSender, args));
            }
        }

        int index = args.length - 1;
        if (index < 0) return new ArrayList<>(options);
        String partial = args[index];

        for (AnnotationSubCommand subCommand : this.subCommands) {
            if (!AnnotationCommandParser.permitted(subCommand, this.mainCommands, sender::hasPermission)) continue;
            for (String label : subCommand.labels()) {
                String[] name = AnnotationCommandParser.tokens(label);

                if (name.length <= index && prefixMatches(args, name, name.length)) {
                    String[] effectiveArgs = name.length > 1 ? collapse(args, name.length, subCommand.getName()) : args;
                    AnnotationCommandExecutor<CommandSender> subCommandExecutor = new AnnotationCommandExecutor<>(subCommand, this);
                    options.addAll(subCommandExecutor.complete(commandSender, effectiveArgs));
                } else if (name.length > index && prefixMatches(args, name, index)
                        && startsWithIgnoreCase(name[index], partial) && subCommand.visibleLabels().contains(label)) {
                    options.add(name[index]);
                }
            }
        }
        return new ArrayList<>(options);
    }

    private static boolean prefixMatches(String[] args, String[] name, int count) {
        if (args.length < count || name.length < count) return false;
        for (int i = 0; i < count; i++) {
            if (!name[i].equalsIgnoreCase(args[i])) return false;
        }
        return true;
    }

    private static int matchLength(AnnotationSubCommand subCommand, String[] args) {
        int length = 0;
        for (String label : subCommand.labels()) {
            String[] name = AnnotationCommandParser.tokens(label);
            if (name.length > length && name.length <= args.length && prefixMatches(args, name, name.length)) length = name.length;
        }
        return length;
    }

    private static String[] collapse(String[] args, int count, String name) {
        String[] collapsed = new String[args.length - count + 1];
        collapsed[0] = name;
        System.arraycopy(args, count, collapsed, 1, args.length - count);
        return collapsed;
    }

    private static boolean startsWithIgnoreCase(String value, String prefix) {
        return value.length() >= prefix.length() && value.regionMatches(true, 0, prefix, 0, prefix.length());
    }

    public void register(JavaPlugin plugin) {
        try {
            List<String> allAliases = AnnotationCommandParser.rootAliases(this.mainCommands);
            List<String> hiddenAliases = AnnotationCommandParser.hiddenRootAliases(this.mainCommands);
            List<String> registeredAliases = new ArrayList<>(allAliases);
            registeredAliases.addAll(hiddenAliases);
            this.setAliases(registeredAliases);

            boolean allMainCommandsHavePermissions = !this.mainCommands.isEmpty() &&
                    this.mainCommands.stream().allMatch(cmd -> cmd.getPermission() != null)
                    && this.subCommands.stream().allMatch(cmd -> cmd.getPermission() == null);

            if (allMainCommandsHavePermissions) {
                this.setPermission(this.mainCommands.get(0).getPermission());
                String message = CommandMessages.get(CommandMessage.NO_PERMISSION);
                FormattingProvider provider = SpigotCommandLoader.getFormattingProvider();
                this.setPermissionMessage(LEGACY.serialize(provider == null ? Component.text(message, TextColor.fromHexString("#FB465C"))
                        : provider.formatError(new PermissionException(message), message)));
            }

            Field bukkitCommandMap = Bukkit.getServer().getClass().getDeclaredField("commandMap");
            bukkitCommandMap.setAccessible(true);

            CommandMap commandMap = (CommandMap) bukkitCommandMap.get(Bukkit.getServer());
            commandMap.register(plugin.getName(), this);

            String namespace = plugin.getName().toLowerCase(Locale.ROOT) + ":";
            Set<String> hiddenLabels = new HashSet<>();
            for (String alias : hiddenAliases) {
                String label = alias.toLowerCase(Locale.ROOT);
                if (this.getAliases().contains(alias)) hiddenLabels.add(label);
                hiddenLabels.add(namespace + label);
            }
            HiddenAliasListener.hide(plugin, hiddenLabels);

            if (SpigotCommandLoader.isDebug()) {
                plugin.getLogger().info("Registered command: " + this.getCommandName());
                if (!allAliases.isEmpty()) {
                    plugin.getLogger().info("- Registered aliases: " + String.join(", ", allAliases));
                }
            }
        } catch (Exception exception) {
            plugin.getLogger().severe("Unable to register command: " + this.getCommandName());
        }
    }

    protected void formatUsage(CommandSender sender) {
        List<String> usageMessages = AnnotationCommandParser.usageLines(this.getCommandName(), this.mainCommands, this.subCommands, sender::hasPermission);
        FormattingProvider.usage(SpigotCommandLoader.getFormattingProvider(), usageMessages).forEach(component -> send(sender, component));
    }

    // ponytail: legacy strings drop click/hover events; Spigot has no Component API and adventure-platform-bukkit is 4.x only.
    protected static void send(CommandSender sender, Component component) {
        sender.sendMessage(LEGACY.serialize(component));
    }
}
