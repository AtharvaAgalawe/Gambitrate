package com.gambitrate.analysis;

import com.gambitrate.config.AnalysisProperties;
import com.gambitrate.domain.Player;
import com.gambitrate.repository.OpeningAnalysisRepository;
import com.gambitrate.repository.OpeningAnalysisRepository.AnalysisProgress;
import com.gambitrate.repository.OpeningAnalysisRepository.GameEvaluationUpdate;
import com.gambitrate.repository.OpeningAnalysisRepository.PendingGame;
import com.gambitrate.repository.PlayerRepository;
import com.gambitrate.service.PlayerNotSyncedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

@Service
public class OpeningAnalysisService {

    private static final Logger log = LoggerFactory.getLogger(OpeningAnalysisService.class);

    private final PlayerRepository playerRepository;
    private final OpeningAnalysisRepository analysisRepository;
    private final OpeningPositionExtractor positionExtractor;
    private final ChessEngine chessEngine;
    private final AnalysisProperties properties;
    private final Executor analysisExecutor;

    private final Set<String> running = ConcurrentHashMap.newKeySet();
    private final ConcurrentHashMap<String, String> errors = new ConcurrentHashMap<>();

    public OpeningAnalysisService(
            PlayerRepository playerRepository,
            OpeningAnalysisRepository analysisRepository,
            OpeningPositionExtractor positionExtractor,
            ChessEngine chessEngine,
            AnalysisProperties properties,
            @Qualifier("analysisTaskExecutor") Executor analysisExecutor
    ) {
        this.playerRepository = playerRepository;
        this.analysisRepository = analysisRepository;
        this.positionExtractor = positionExtractor;
        this.chessEngine = chessEngine;
        this.properties = properties;
        this.analysisExecutor = analysisExecutor;
    }

    public OpeningAnalysisStatus status(String rawUsername) {
        String username = normalizeUsername(rawUsername);
        Player player = findPlayer(username);
        return buildStatus(username, player.getId());
    }

    public OpeningAnalysisStatus start(String rawUsername) {
        String username = normalizeUsername(rawUsername);
        Player player = findPlayer(username);
        if (!properties.enabled()) {
            return buildStatus(username, player.getId());
        }
        AnalysisProgress progress = analysisRepository.countProgress(player.getId());
        if (progress.pendingGames() > 0 && running.add(username)) {
            errors.remove(username);
            try {
                analysisExecutor.execute(() -> analyze(username));
            } catch (RejectedExecutionException exception) {
                running.remove(username);
                errors.put(username, "The analysis queue is full. Try again in a moment.");
            }
        }
        return buildStatus(username, player.getId());
    }

    void analyze(String username) {
        try {
            Player player = findPlayer(username);
            int totalEvaluated = 0;
            int totalSkipped = 0;
            while (true) {
                List<PendingGame> batch = analysisRepository.findPendingGames(player.getId(), properties.batchSize());
                if (batch.isEmpty()) {
                    break;
                }
                List<GameEvaluationUpdate> updates = new ArrayList<>(batch.size());
                for (PendingGame game : batch) {
                    Optional<OpeningPositionExtractor.OpeningPosition> position =
                            positionExtractor.positionAfterPlies(game.movesSan(), properties.openingPlies());
                    if (position.isEmpty()) {
                        updates.add(new GameEvaluationUpdate(game.id(), null, null));
                        totalSkipped++;
                        continue;
                    }
                    OpeningPositionExtractor.OpeningPosition openingPosition = position.get();
                    EngineScore score = chessEngine.evaluate(openingPosition.fen(), properties.depth());
                    boolean playerIsWhite = "white".equalsIgnoreCase(game.color());
                    int evalCp = StockfishScoreParser.toPlayerCentipawns(
                            score,
                            openingPosition.whiteToMove(),
                            playerIsWhite
                    );
                    updates.add(new GameEvaluationUpdate(game.id(), evalCp, (short) score.depth()));
                    totalEvaluated++;
                }
                analysisRepository.saveEvaluations(updates);
                log.info("opening_analysis_batch username={} batch={} evaluated={} skipped={}",
                        username, batch.size(), totalEvaluated, totalSkipped);
            }
            log.info("opening_analysis_finished username={} evaluated={} skipped={}",
                    username, totalEvaluated, totalSkipped);
        } catch (RuntimeException exception) {
            String message = exception.getMessage() == null ? "Stockfish analysis failed." : exception.getMessage();
            errors.put(username, message);
            log.warn("opening_analysis_failed username={} message={}", username, message);
        } finally {
            running.remove(username);
        }
    }

    private OpeningAnalysisStatus buildStatus(String username, long playerId) {
        AnalysisProgress progress = analysisRepository.countProgress(playerId);
        long total = progress.totalGames();
        double ratio = total == 0 ? 1.0 : (double) progress.analyzedGames() / total;
        double rounded = Math.round(ratio * 10000.0) / 10000.0;
        return new OpeningAnalysisStatus(
                username,
                properties.enabled(),
                running.contains(username),
                properties.depth(),
                properties.openingPlies(),
                total,
                progress.analyzedGames(),
                progress.evaluatedGames(),
                progress.pendingGames(),
                rounded,
                errors.get(username)
        );
    }

    private Player findPlayer(String username) {
        return playerRepository.findByUsername(username)
                .orElseThrow(() -> new PlayerNotSyncedException(username));
    }

    private static String normalizeUsername(String username) {
        return username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
    }
}
