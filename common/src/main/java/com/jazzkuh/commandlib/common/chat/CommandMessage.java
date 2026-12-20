package com.jazzkuh.commandlib.common.chat;

public enum CommandMessage {
    NO_PERMISSION("You do not have permission to use this command."),
    WRONG_SENDER("You are not allowed to execute this command."),
    INVALID_ARGUMENT("Cannot resolver parameter {0} for type {1}"),
    INVALID_NUMBER("Cannot resolver parameter {0} for type {1}"),
    INVALID_BOOLEAN("Cannot resolver parameter {0} for type {1}"),
    PLAYER_NOT_FOUND("Cannot resolver parameter {0} for type {1}"),
    CONTEXT_RESOLVER_MISSING("A context resolver was not found for: {0}"),
    EXECUTION_ERROR("An error occurred while executing this subcommand: {0}"),
    USAGE_HEADER("Invalid command syntax. Correct command syntax is: "),
    USAGE_HEADER_MULTIPLE("Invalid command syntax. Correct command syntax's are:"),
    USAGE_LINE("{0} - {1}"),
    USAGE_EMPTY("No available command syntaxes."),
    DEFAULT_DESCRIPTION("No description provided"),
    NUMBER_TOO_SMALL("{0} must not be less than {1}"),
    NUMBER_TOO_BIG("{0} must not be more than {1}"),
    MISSING_FLAG_VALUE("{0} needs a value after it"),
    COOLDOWN("You can use this command again in {0}."),
    DISCORD_INVALID_USAGE("Invalid usage."),
    DISCORD_NOT_ENOUGH_ARGUMENTS("Not enough arguments."),
    DISCORD_NO_PERMISSION("You do not have permission to execute this command.");

    private final String defaultText;

    CommandMessage(String defaultText) {
        this.defaultText = defaultText;
    }

    public String getDefaultText() {
        return this.defaultText;
    }
}
