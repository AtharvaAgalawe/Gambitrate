package com.gambitrate.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.gambitrate.analysis.ChessEngine;
import com.gambitrate.analysis.EngineScore;
import com.gambitrate.analysis.OpeningPositionExtractor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Testcontainers
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "gambitrate.analysis.enabled=true",
                "gambitrate.analysis.opening-plies=4",
                "gambitrate.analysis.depth=8",
                "gambitrate.analysis.batch-size=3",
                "gambitrate.analysis.timeout=2s"
        }
)
class OpeningAnalysisIT {

    private static final String PLAYER = "evaluser";
    private static final String MOVES_A = "e4 e5 Nf3 Nc6";
    private static final String MOVES_B = "e4 e5 Nf3 d6";
    private static final String MOVES_C = "e4 e5 Nf3 Nf6";
    private static final String MOVES_SHORT = "e4 e5";

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private OpeningPositionExtractor positionExtractor;

    @MockitoBean
    private ChessEngine chessEngine;

    @BeforeEach
    void resetDatabase() {
        jdbcTemplate.execute("TRUNCATE TABLE move, game, player RESTART IDENTITY CASCADE");
    }

    @Test
    void analysis_evaluatesGamesAndOpeningsExposePlayerPerspectiveAverages() throws Exception {
        seedPlayer();
        String fenA = fenAfter(MOVES_A);
        String fenB = fenAfter(MOVES_B);
        String fenC = fenAfter(MOVES_C);
        when(chessEngine.evaluate(eq(fenA), eq(8))).thenReturn(new EngineScore(100, null, 8));
        when(chessEngine.evaluate(eq(fenB), eq(8))).thenReturn(new EngineScore(40, null, 8));
        when(chessEngine.evaluate(eq(fenC), eq(8))).thenReturn(new EngineScore(-60, null, 8));

        insertGame("white-a-1", "rapid", "white", "win", "B01", "Scandinavian Defense", MOVES_A, 1);
        insertGame("white-a-2", "rapid", "white", "win", "B01", "Scandinavian Defense", MOVES_A, 2);
        insertGame("white-b-1", "rapid", "white", "draw", "B01", "Scandinavian Defense", MOVES_B, 3);
        insertGame("white-c-1", "rapid", "white", "loss", "B01", "Scandinavian Defense", MOVES_C, 4);
        insertGame("white-short-1", "rapid", "white", "loss", "B01", "Scandinavian Defense", MOVES_SHORT, 5);
        insertGame("black-a-1", "rapid", "black", "win", "B01", "Scandinavian Defense", MOVES_A, 6);

        ResponseEntity<JsonNode> started = restTemplate.postForEntity(
                "/api/players/" + PLAYER + "/analysis", null, JsonNode.class
        );
        assertThat(started.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(started.getBody()).isNotNull();
        assertThat(started.getBody().path("username").asText()).isEqualTo(PLAYER);

        JsonNode status = awaitAnalysisFinished();
        assertThat(status.path("enabled").asBoolean()).isTrue();
        assertThat(status.path("running").asBoolean()).isFalse();
        assertThat(status.path("depth").asInt()).isEqualTo(8);
        assertThat(status.path("openingPlies").asInt()).isEqualTo(4);
        assertThat(status.path("totalGames").asLong()).isEqualTo(6);
        assertThat(status.path("analyzedGames").asLong()).isEqualTo(6);
        assertThat(status.path("evaluatedGames").asLong()).isEqualTo(5);
        assertThat(status.path("pendingGames").asLong()).isZero();
        assertThat(status.path("progress").asDouble()).isCloseTo(1.0, org.assertj.core.data.Offset.offset(0.0001));
        assertThat(status.path("error").isNull()).isTrue();

        // White to move facing +100 cp -> +100 for a white player, -100 for a black player.
        Map<String, Object> whiteA = gameEval("white-a-1");
        assertThat(((Number) whiteA.get("opening_eval_cp")).intValue()).isEqualTo(100);
        assertThat(((Number) whiteA.get("opening_eval_depth")).intValue()).isEqualTo(8);
        assertThat(whiteA.get("opening_eval_analyzed_at")).isNotNull();
        Map<String, Object> blackA = gameEval("black-a-1");
        assertThat(((Number) blackA.get("opening_eval_cp")).intValue()).isEqualTo(-100);
        Map<String, Object> shortGame = gameEval("white-short-1");
        assertThat(shortGame.get("opening_eval_cp")).isNull();
        assertThat(shortGame.get("opening_eval_analyzed_at")).isNotNull();

        // White group: (100 + 100 + 40 - 60) / 4 = 45 centipawns = 0.45 pawns, 4 of 5 games evaluated.
        JsonNode openings = restTemplate.getForEntity(
                "/api/players/" + PLAYER + "/openings?timeClass=rapid&minGames=5", JsonNode.class
        ).getBody();
        assertThat(openings).isNotNull();
        assertThat(openings.path("openings")).hasSize(1);
        JsonNode whiteGroup = openings.path("openings").get(0);
        assertThat(whiteGroup.path("color").asText()).isEqualTo("white");
        assertThat(whiteGroup.path("games").asLong()).isEqualTo(5);
        assertThat(whiteGroup.path("avgOpeningEval").asDouble())
                .isCloseTo(0.45, org.assertj.core.data.Offset.offset(0.0001));
        assertThat(whiteGroup.path("openingEvalGames").asLong()).isEqualTo(4);
        assertThat(whiteGroup.path("openingEvalCoverage").asDouble())
                .isCloseTo(0.8, org.assertj.core.data.Offset.offset(0.0001));

        // Calling start again is idempotent: nothing is pending, no more engine calls.
        restTemplate.postForEntity("/api/players/" + PLAYER + "/analysis", null, JsonNode.class);
        JsonNode afterRepeat = restTemplate.getForEntity(
                "/api/players/" + PLAYER + "/analysis/status", JsonNode.class
        ).getBody();
        assertThat(afterRepeat).isNotNull();
        assertThat(afterRepeat.path("evaluatedGames").asLong()).isEqualTo(5);
        verify(chessEngine, times(5)).evaluate(anyString(), anyInt());
    }

    @Test
    void analysis_returns404ForUnsyncedPlayer() {
        ResponseEntity<JsonNode> response = restTemplate.getForEntity(
                "/api/players/nobody/analysis/status", JsonNode.class
        );

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().path("status").asInt()).isEqualTo(404);
    }

    private JsonNode awaitAnalysisFinished() throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5000;
        JsonNode status = null;
        while (System.currentTimeMillis() < deadline) {
            status = restTemplate.getForEntity(
                    "/api/players/" + PLAYER + "/analysis/status", JsonNode.class
            ).getBody();
            if (status != null
                    && !status.path("running").asBoolean()
                    && status.path("pendingGames").asLong() == 0
                    && status.path("totalGames").asLong() > 0) {
                return status;
            }
            Thread.sleep(50);
        }
        return status;
    }

    private String fenAfter(String movesSan) {
        return positionExtractor.positionAfterPlies(movesSan, 4)
                .orElseThrow()
                .fen();
    }

    private Map<String, Object> gameEval(String chesscomId) {
        return jdbcTemplate.queryForMap("""
                SELECT opening_eval_cp, opening_eval_depth, opening_eval_analyzed_at
                FROM game
                WHERE chesscom_id = ?
                """, chesscomId);
    }

    private void seedPlayer() {
        jdbcTemplate.update("""
                INSERT INTO player (username, created_at)
                VALUES (?, now())
                """, PLAYER);
    }

    private void insertGame(
            String chesscomId,
            String timeClass,
            String color,
            String result,
            String eco,
            String opening,
            String movesSan,
            int sequence
    ) {
        OffsetDateTime playedAt = OffsetDateTime.of(2024, 3, 1, 12, 0, 0, 0, ZoneOffset.UTC)
                .plusMinutes(sequence);
        jdbcTemplate.update("""
                INSERT INTO game (
                    chesscom_id, player_id, played_at, time_class, time_control,
                    base_seconds, increment_seconds, color, result, termination,
                    player_rating, opponent_rating, eco_code, opening_name, moves_san, pgn
                )
                VALUES (?, 1, ?, ?, '600+5', 600, 5, ?, ?, ?, 1500, 1550, ?, ?, ?, '')
                """,
                chesscomId,
                playedAt,
                timeClass,
                color,
                result,
                result.equals("win") ? "checkmate" : result.equals("draw") ? "agreement" : "resign",
                eco,
                opening,
                movesSan
        );
    }
}
