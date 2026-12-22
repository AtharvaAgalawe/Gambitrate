package com.gambitrate.analysis;

import com.gambitrate.config.AnalysisProperties;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

@Component
public class StockfishChessEngine implements ChessEngine {

    private static final Logger log = LoggerFactory.getLogger(StockfishChessEngine.class);
    private static final String EOF = "\u0000EOF";

    private final AnalysisProperties properties;

    private Process process;
    private BufferedWriter writer;
    private BlockingQueue<String> lines;

    public StockfishChessEngine(AnalysisProperties properties) {
        this.properties = properties;
    }

    @Override
    public synchronized EngineScore evaluate(String fen, int depth) {
        if (!properties.enabled()) {
            throw new EngineUnavailableException("Stockfish analysis is disabled.");
        }
        try {
            ensureStarted();
            send("position fen " + fen);
            send("go depth " + depth);
            return awaitScore();
        } catch (EngineUnavailableException exception) {
            stopProcess();
            throw exception;
        } catch (IOException | RuntimeException exception) {
            stopProcess();
            throw new EngineUnavailableException("Stockfish failed: " + exception.getMessage(), exception);
        }
    }

    private void ensureStarted() throws IOException {
        if (process != null && process.isAlive() && writer != null && lines != null) {
            return;
        }
        stopProcess();
        ProcessBuilder builder = new ProcessBuilder(properties.stockfishPath());
        builder.redirectErrorStream(true);
        try {
            process = builder.start();
        } catch (IOException exception) {
            throw new EngineUnavailableException(
                    "Could not start Stockfish at '" + properties.stockfishPath() + "': " + exception.getMessage(),
                    exception
            );
        }
        lines = new LinkedBlockingQueue<>();
        BlockingQueue<String> queue = lines;
        Process started = process;
        Thread reader = new Thread(() -> {
            try (BufferedReader buffered = new BufferedReader(
                    new InputStreamReader(started.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = buffered.readLine()) != null) {
                    queue.offer(line);
                }
            } catch (IOException exception) {
                log.debug("stockfish_reader_stopped message={}", exception.getMessage());
            } finally {
                queue.offer(EOF);
            }
        }, "gambitrate-stockfish-reader");
        reader.setDaemon(true);
        reader.start();

        writer = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
        send("uci");
        awaitLine("uciok"::equals, "uciok");
        send("setoption name Threads value 1");
        send("setoption name Hash value 16");
        send("isready");
        awaitLine("readyok"::equals, "readyok");
        log.info("stockfish_started path={}", properties.stockfishPath());
    }

    private void send(String command) throws IOException {
        writer.write(command);
        writer.newLine();
        writer.flush();
    }

    private String nextLine(String waitingFor) {
        try {
            String line = lines.poll(properties.timeout().toMillis(), TimeUnit.MILLISECONDS);
            if (line == null) {
                throw new EngineUnavailableException(
                        "Stockfish timed out after " + properties.timeout().toSeconds() + "s waiting for " + waitingFor + "."
                );
            }
            if (EOF.equals(line)) {
                throw new EngineUnavailableException("Stockfish exited while waiting for " + waitingFor + ".");
            }
            return line;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new EngineUnavailableException("Interrupted while waiting for Stockfish.");
        }
    }

    private void awaitLine(Predicate<String> matches, String expected) {
        while (true) {
            String line = nextLine(expected);
            if (matches.test(line)) {
                return;
            }
        }
    }

    private EngineScore awaitScore() {
        Integer depth = null;
        Integer centipawns = null;
        Integer mate = null;
        while (true) {
            String line = nextLine("bestmove");
            if (StockfishScoreParser.isBestMove(line)) {
                if (depth == null) {
                    throw new EngineUnavailableException("Stockfish returned no score.");
                }
                return new EngineScore(centipawns, mate, depth);
            }
            Optional<StockfishScoreParser.ParsedInfo> parsed = StockfishScoreParser.parseInfoLine(line);
            if (parsed.isPresent()) {
                StockfishScoreParser.ParsedInfo info = parsed.get();
                depth = info.depth();
                centipawns = info.centipawns();
                mate = info.mate();
            }
        }
    }

    @PreDestroy
    public synchronized void close() {
        stopProcess();
    }

    private void stopProcess() {
        if (writer != null) {
            try {
                send("quit");
            } catch (IOException ignored) {
                // Process may already be gone.
            }
        }
        if (process != null) {
            process.destroy();
            try {
                if (!process.waitFor(500, TimeUnit.MILLISECONDS)) {
                    process.destroyForcibly();
                }
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                process.destroyForcibly();
            }
        }
        process = null;
        writer = null;
        lines = null;
    }
}
