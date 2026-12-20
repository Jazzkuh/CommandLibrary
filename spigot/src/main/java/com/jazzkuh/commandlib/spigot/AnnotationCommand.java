package com.jazzkuh.commandlib.spigot;

import com.jazzkuh.commandlib.common.chat.CommandMessage;
import com.jazzkuh.commandlib.common.chat.CommandMessages;
import com.jazzkuh.commandlib.common.*;
import com.jazzkuh.commandlib.common.chat.FormattingProvider;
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
import org.bukkit.command.SimpleCommandMap;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

public class AnnotationCommand extends Command implements AnnotationCommandImpl {
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.builder()
            .hexColors().useUnusualXRepeatedCharacterHexFormat().build();

    protected final String commandName;
    protected final List<AnnotationSubCommand> mainCommands = new ArrayList<>();
    protected final List<AnnotationSubCommand> subCommands = new ArrayList<>();
    protected final List<String> rootAliases = new ArrayList<>();
    protected Object handler = this;
    protected CommandRoot root;

    public AnnotationCommand(String commandName) {
        super(commandName);

        this.commandName = commandName;
        this.setName(commandName);
        this.init(CommandRoot.of(this, commandName));
    }

    /**
     * Makes the command for one root of a handler, which may be any object; see
     * {@link SpigotCommandLoader#register(JavaPlugin, Object)}.
     */
    public AnnotationCommand(CommandRoot root) {
        super(root.name());

        this.commandName = root.name();
        this.handler = root.handler();
        this.setName(this.commandName);
        this.init(root);
    }

    public AnnotationCommand() {
        super("__annotation_command__");
        if (!this.getClass().isAnnotationPresent(com.jazzkuh.commandlib.common.annotations.Command.class)) {
            throw new IllegalArgumentException("AnnotationCommand needs to have a @Command annotation!");
        }

        this.commandName = this.getClass().getAnnotation(com.jazzkuh.commandlib.common.annotations.Command.class).value();
        this.setName(this.commandName);
        this.init(CommandRoot.of(this, this.commandName));
    }

    private void init(CommandRoot root) {
        this.root = root;
        this.mainCommands.addAll(root.mainCommands());
        this.subCommands.addAll(root.subCommands());
        this.rootAliases.addAll(root.rootAliases());
    }

    /**
     * @return the object whose methods this command runs: the command itself, or the handler it was made for
     */
    public Object getHandler() {
        return this.handler;
    }

    /**
     * @return the object whose method runs {@code command}, which for a root built from several classes is the
     * one that declares it
     */
    protected Object handlerOf(AnnotationSubCommand command) {
        return this.root == null ? this.handler : this.root.handlerOf(command);
    }

    private static Predicate<String> permissions(CommandSender sender) {
        return permission -> SpigotCommandLoader.hasPermission(sender, permission);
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

        Match match = null;
        for (AnnotationSubCommand subCommand : subCommands) {
            for (String path : subCommand.labels()) {
                String[] name = AnnotationCommandParser.tokens(path);
                if (name.length > args.length || !prefixMatches(args, name, name.length)) continue;

                Match candidate = new Match(subCommand, name);
                if (match == null || candidate.score() > match.score()) match = candidate;
            }
        }

        if (match != null) {
            int length = match.path().length;
            String[] effectiveArgs = length > 1 ? collapse(args, length, match.command().getName()) : args;
            this.executeCommand(match.command(), sender, effectiveArgs, match.values(args));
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
        return !AnnotationCommandParser.permitted(this.mainCommands.get(0), this.mainCommands, permissions(sender))
                && AnnotationCommandParser.anyPermitted(this.mainCommands, this.subCommands, permissions(sender));
    }

    /**
     * A subcommand whose path fits what was typed. A longer path fits better, and between paths of the same
     * length the one with more literal words, so {@code group list} wins over {@code group <name>}.
     */
    private record Match(AnnotationSubCommand command, String[] path) {
        int score() {
            int literals = (int) Arrays.stream(this.path).filter(token -> !AnnotationCommandParser.isPathArgument(token)).count();
            return this.path.length * 1000 + literals;
        }

        Map<String, String> values(String[] args) {
            Map<String, String> values = new HashMap<>();
            for (int i = 0; i < this.path.length; i++) {
                if (AnnotationCommandParser.isPathArgument(this.path[i])) values.put(AnnotationCommandParser.pathArgumentName(this.path[i]), args[i]);
            }
            return values;
        }
    }

    private void executeCommand(AnnotationSubCommand subCommand, CommandSender sender, String[] args) {
        this.executeCommand(subCommand, sender, args, Map.of());
    }

    private void executeCommand(AnnotationSubCommand subCommand, CommandSender sender, String[] args, Map<String, String> path) {
        if (!AnnotationCommandParser.permitted(subCommand, this.mainCommands, permissions(sender))) {
            PermissionException permissionException = new PermissionException(CommandMessages.get(CommandMessage.NO_PERMISSION));
            send(sender, FormattingProvider.orDefault(SpigotCommandLoader.getFormattingProvider()).formatError(permissionException, permissionException.getMessage()));
            return;
        }

        AnnotationCommandExecutor<CommandSender> commandExecutor = new AnnotationCommandExecutor<>(subCommand, this.handlerOf(subCommand));
        AnnotationCommandSender<CommandSender> commandSender = new AnnotationCommandSender<>(sender);

        try {
            Object result = commandExecutor.executeForResult(commandSender, args, path);
            CommandResponses.deliver(result, component -> send(sender, component), (exception, message) -> sendError(sender, exception, message));
        } catch (CommandException commandException) {
            String message = CommandErrors.message(commandException);
            if (message == null) this.formatUsage(sender);
            else sendError(sender, commandException, message);
        }
    }

    private static void sendError(CommandSender sender, CommandException exception, String message) {
        send(sender, FormattingProvider.orDefault(SpigotCommandLoader.getFormattingProvider()).formatError(exception, message));
    }

    @Override
    @NotNull
    public List<String> tabComplete(@NotNull CommandSender sender, @NotNull String alias, @NotNull String[] args) {
        Set<String> options = new LinkedHashSet<>();
        AnnotationCommandSender<CommandSender> commandSender = new AnnotationCommandSender<>(sender);

        for (AnnotationSubCommand mainCommand : this.mainCommands) {
            if (mainCommand.getPermission() == null || SpigotCommandLoader.hasPermission(sender, mainCommand.getPermission())) {
                AnnotationCommandExecutor<CommandSender> mainCommandExecutor = new AnnotationCommandExecutor<>(mainCommand, this.handlerOf(mainCommand));
                options.addAll(mainCommandExecutor.complete(commandSender, args));
            }
        }

        int index = args.length - 1;
        if (index < 0) return new ArrayList<>(options);
        String partial = args[index];

        for (AnnotationSubCommand subCommand : this.subCommands) {
            if (!AnnotationCommandParser.permitted(subCommand, this.mainCommands, permissions(sender))) continue;
            for (String label : subCommand.labels()) {
                String[] name = AnnotationCommandParser.tokens(label);

                if (name.length <= index && prefixMatches(args, name, name.length)) {
                    String[] effectiveArgs = name.length > 1 ? collapse(args, name.length, subCommand.getName()) : args;
                    AnnotationCommandExecutor<CommandSender> subCommandExecutor = new AnnotationCommandExecutor<>(subCommand, this.handlerOf(subCommand));
                    options.addAll(subCommandExecutor.complete(commandSender, effectiveArgs));
                } else if (name.length > index && prefixMatches(args, name, index) && subCommand.visibleLabels().contains(label)) {
                    options.addAll(pathCompletions(subCommand, name[index], sender, partial));
                }
            }
        }
        return new ArrayList<>(options);
    }

    /**
     * @return what to suggest for one word of a path: the word itself, or what the parameter of an argument
     * suggests
     */
    private static List<String> pathCompletions(AnnotationSubCommand subCommand, String token, CommandSender sender, String partial) {
        if (!AnnotationCommandParser.isPathArgument(token)) {
            return startsWithIgnoreCase(token, partial) ? List.of(token) : List.of();
        }

        int index = subCommand.pathParameter(AnnotationCommandParser.pathArgumentName(token));
        List<String> completions = AnnotationCommandExecutor.completions(subCommand.getMethod().getParameters()[index], sender, partial);

        return completions.stream().filter(option -> startsWithIgnoreCase(option, partial)).toList();
    }

    private static boolean prefixMatches(String[] args, String[] name, int count) {
        if (args.length < count || name.length < count) return false;
        for (int i = 0; i < count; i++) {
            if (!AnnotationCommandParser.pathMatches(name[i], args[i])) return false;
        }
        return true;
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
            List<String> allAliases = new ArrayList<>(this.rootAliases);
            List<String> hiddenAliases = AnnotationCommandParser.hiddenRootAliases(this.mainCommands);
            List<String> registeredAliases = new ArrayList<>(allAliases);
            registeredAliases.addAll(hiddenAliases);
            this.setAliases(registeredAliases);

            boolean allMainCommandsHavePermissions = !this.mainCommands.isEmpty() &&
                    this.mainCommands.stream().allMatch(cmd -> cmd.getPermission() != null)
                    && this.subCommands.stream().allMatch(cmd -> cmd.getPermission() == null);

            if (allMainCommandsHavePermissions && SpigotCommandLoader.usesBukkitPermissions()) {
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

    /**
     * Removes this command from the server's command map, under its name, its aliases and the plugin's prefix.
     */
    public void unregister(JavaPlugin plugin) {
        try {
            Field bukkitCommandMap = Bukkit.getServer().getClass().getDeclaredField("commandMap");
            bukkitCommandMap.setAccessible(true);

            CommandMap commandMap = (CommandMap) bukkitCommandMap.get(Bukkit.getServer());
            Field knownCommands = SimpleCommandMap.class.getDeclaredField("knownCommands");
            knownCommands.setAccessible(true);

            Map<?, ?> known = (Map<?, ?>) knownCommands.get(commandMap);
            known.values().removeIf(command -> command == this);
            this.unregister(commandMap);

            if (SpigotCommandLoader.isDebug()) {
                plugin.getLogger().info("Unregistered command: " + this.getCommandName());
            }
        } catch (Exception exception) {
            plugin.getLogger().severe("Unable to unregister command: " + this.getCommandName());
        }
    }

    protected void formatUsage(CommandSender sender) {
        List<String> usageMessages = AnnotationCommandParser.usageLines(this.getCommandName(), this.mainCommands, this.subCommands, permissions(sender));
        FormattingProvider.usage(SpigotCommandLoader.getFormattingProvider(), usageMessages).forEach(component -> send(sender, component));
    }

    protected static void send(CommandSender sender, Component component) {
        sender.sendMessage(LEGACY.serialize(component));
    }
}
