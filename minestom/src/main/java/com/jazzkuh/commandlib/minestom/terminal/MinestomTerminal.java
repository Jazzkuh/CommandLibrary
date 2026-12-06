package com.jazzkuh.commandlib.minestom.terminal;

import net.minestom.server.MinecraftServer;
import net.minestom.server.command.builder.Command;
import net.minestom.server.command.builder.suggestion.Suggestion;
import net.minestom.server.command.builder.suggestion.SuggestionEntry;
import net.minestom.server.listener.TabCompleteListener;
import org.jetbrains.annotations.ApiStatus;
import org.jline.reader.Candidate;
import org.jline.reader.Completer;
import org.jline.reader.EndOfFileException;
import org.jline.reader.LineReader;
import org.jline.reader.LineReaderBuilder;
import org.jline.reader.ParsedLine;
import org.jline.reader.UserInterruptException;
import org.jline.terminal.Terminal;
import org.jline.terminal.TerminalBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

public class MinestomTerminal {
    private static final String PROMPT = "> ";
    private static final Logger LOGGER = LoggerFactory.getLogger("CommandLibrary");
    private static final AtomicBoolean STARTED = new AtomicBoolean(false);
    private static volatile Terminal terminal;
    static volatile LineReader reader;
    private static volatile boolean running = false;

    @ApiStatus.Internal
    public static void start() {
        // Two console threads would both read from stdin and split typed commands
        // between them (e.g. "stop" arriving as "st" and "op"), so only ever start one.
        if (!STARTED.compareAndSet(false, true)) {
            LOGGER.warn("Ignoring duplicate console terminal start; only one terminal may read from stdin.",
                    new IllegalStateException("MinestomTerminal.start() called more than once"));
            return;
        }

        running = true;
        final Thread thread = new Thread(null, () -> {
            final Terminal localTerminal;
            try {
                localTerminal = TerminalBuilder.terminal();
            } catch (IOException e) {
                LOGGER.error("Failed to create console terminal.", e);
                return;
            }
            final LineReader localReader = LineReaderBuilder.builder()
                    .completer(new MinestomCompleter())
                    .terminal(localTerminal)
                    .build();
            terminal = localTerminal;
            reader = localReader;

            while (running) {
                try {
                    final String command = localReader.readLine(PROMPT);
                    final var commandManager = MinecraftServer.getCommandManager();
                    commandManager.execute(commandManager.getConsoleSender(), command);
                } catch (UserInterruptException e) {
                    System.exit(0);
                    return;
                } catch (EndOfFileException e) {
                    return;
                } catch (RuntimeException e) {
                    // The terminal is closed underneath us during shutdown.
                    if (!running) return;
                    LOGGER.error("Failed to handle console input.", e);
                }
            }
        }, "CommandLibrary");
        thread.setDaemon(true);
        thread.start();
    }

    @ApiStatus.Internal
    public static void stop() {
        running = false;
        final Terminal current = terminal;
        if (current != null) {
            try {
                current.close();
            } catch (IOException e) {
                LOGGER.error("Failed to close console terminal.", e);
            }
            reader = null;
        }
    }

    private static final class MinestomCompleter implements Completer {
        @Override
        public void complete(LineReader reader, ParsedLine line, List<Candidate> candidates) {
            final var commandManager = MinecraftServer.getCommandManager();
            final var consoleSender = commandManager.getConsoleSender();
            if (line.wordIndex() == 0) {
                final String commandString = line.word().toLowerCase();
                candidates.addAll(
                        commandManager.getDispatcher().getCommands().stream()
                                .map(Command::getName)
                                .filter(name -> commandString.isBlank() || name.toLowerCase().startsWith(commandString))
                                .map(Candidate::new)
                                .toList()
                );
            } else {
                final String text = line.line();
                final Suggestion suggestion = TabCompleteListener.getSuggestion(consoleSender, text);
                if (suggestion != null) {
                    suggestion.getEntries().stream()
                            .map(SuggestionEntry::getEntry)
                            .map(Candidate::new)
                            .forEach(candidates::add);
                }
            }
        }
    }
}