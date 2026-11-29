package com.jazzkuh.commandlib.minestom.terminal;

import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class TerminalColorConverter {
    private static final boolean SUPPORT_HEX_COLOR = true;
    private static final boolean SUPPORT_COLOR = true;

    private static final String RGB_ANSI = "\u001B[38;2;%d;%d;%dm";
    private static final String ANSI_RESET = "\u001B[m";
    private static final String LOOKUP = "0123456789abcdefklmnor";
    private static final String[] ANSI_CODES = new String[]{
            getAnsiColor(NamedTextColor.BLACK, "\u001B[0;30m"),
            getAnsiColor(NamedTextColor.DARK_BLUE, "\u001B[0;34m"),
            getAnsiColor(NamedTextColor.DARK_GREEN, "\u001B[0;32m"),
            getAnsiColor(NamedTextColor.DARK_AQUA, "\u001B[0;36m"),
            getAnsiColor(NamedTextColor.DARK_RED, "\u001B[0;31m"),
            getAnsiColor(NamedTextColor.DARK_PURPLE, "\u001B[0;35m"),
            getAnsiColor(NamedTextColor.GOLD, "\u001B[0;33m"),
            getAnsiColor(NamedTextColor.GRAY, "\u001B[0;37m"),
            getAnsiColor(NamedTextColor.DARK_GRAY, "\u001B[0;30;1m"),
            getAnsiColor(NamedTextColor.BLUE, "\u001B[0;34;1m"),
            getAnsiColor(NamedTextColor.GREEN, "\u001B[0;32;1m"),
            getAnsiColor(NamedTextColor.AQUA, "\u001B[0;36;1m"),
            getAnsiColor(NamedTextColor.RED, "\u001B[0;31;1m"),
            getAnsiColor(NamedTextColor.LIGHT_PURPLE, "\u001B[0;35;1m"),
            getAnsiColor(NamedTextColor.YELLOW, "\u001B[0;33;1m"),
            getAnsiColor(NamedTextColor.WHITE, "\u001B[0;37;1m"),
            "\u001B[5m",
            "\u001B[1m",
            "\u001B[9m",
            "\u001B[4m",
            "\u001B[3m",
            ANSI_RESET,
    };
    private static final Pattern RGB_PATTERN = Pattern.compile(LegacyComponentSerializer.SECTION_CHAR + "#([\\da-fA-F]{6})");
    private static final Pattern NAMED_PATTERN = Pattern.compile(LegacyComponentSerializer.SECTION_CHAR + "([\\da-fk-orA-FK-OR])");

    private TerminalColorConverter() {
    }

    private static String getAnsiColor(NamedTextColor color, String fallback) {
        return getAnsiColorFromHexColor(color.value(), fallback);
    }

    private static String getAnsiColorFromHexColor(int color, String fallback) {
        return SUPPORT_HEX_COLOR ? String.format(RGB_ANSI, (color >> 16) & 0xFF, (color >> 8) & 0xFF, color & 0xFF) : fallback;
    }

    private static String getAnsiColorFromHexColor(int color) {
        return getAnsiColorFromHexColor(color, "");
    }

    public static String format(String string) {
        if (string.indexOf(LegacyComponentSerializer.SECTION_CHAR) == -1) {
            return string;
        }

        string = RGB_PATTERN.matcher(string).replaceAll(match -> {
            if (SUPPORT_COLOR) {
                String hex = match.group(1);
                return getAnsiColorFromHexColor(Integer.parseInt(hex, 16));
            } else {
                return "";
            }
        });

        Matcher matcher = NAMED_PATTERN.matcher(string);
        StringBuilder builder = new StringBuilder();
        while (matcher.find()) {
            int format = LOOKUP.indexOf(Character.toLowerCase(matcher.group().charAt(1)));
            if (format != -1) {
                matcher.appendReplacement(builder, SUPPORT_COLOR ? ANSI_CODES[format] : "");
            } else {
                matcher.appendReplacement(builder, matcher.group());
            }
        }
        matcher.appendTail(builder);

        if (SUPPORT_COLOR) {
            builder.append(ANSI_RESET);
        }
        return builder.toString();
    }
}