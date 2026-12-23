package com.gambitrate.repository;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

@Repository
public class OpeningAnalysisRepository {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public OpeningAnalysisRepository(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<PendingGame> findPendingGames(long playerId, int limit) {
        String sql = """
                SELECT id, color, moves_san
                FROM game
                WHERE player_id = :playerId
                  AND opening_eval_analyzed_at IS NULL
                ORDER BY played_at DESC, id DESC
                LIMIT :limit
                """;
        MapSqlParameterSource parameters = new MapSqlParameterSource()
                .addValue("playerId", playerId)
                .addValue("limit", limit);
        return jdbcTemplate.query(sql, parameters, (resultSet, rowNumber) -> new PendingGame(
                resultSet.getLong("id"),
                resultSet.getString("color"),
                resultSet.getString("moves_san")
        ));
    }

    public void saveEvaluations(List<GameEvaluationUpdate> updates) {
        if (updates.isEmpty()) {
            return;
        }
        String sql = """
                UPDATE game
                SET opening_eval_cp = :evalCp,
                    opening_eval_depth = :depth,
                    opening_eval_analyzed_at = now()
                WHERE id = :gameId
                """;
        MapSqlParameterSource[] batch = updates.stream()
                .map(update -> new MapSqlParameterSource()
                        .addValue("evalCp", update.evalCp())
                        .addValue("depth", update.depth())
                        .addValue("gameId", update.gameId()))
                .toArray(MapSqlParameterSource[]::new);
        jdbcTemplate.batchUpdate(sql, batch);
    }

    public AnalysisProgress countProgress(long playerId) {
        String sql = """
                SELECT COUNT(*) AS total_games,
                       COUNT(opening_eval_analyzed_at) AS analyzed_games,
                       COUNT(opening_eval_cp) AS evaluated_games
                FROM game
                WHERE player_id = :playerId
                """;
        return jdbcTemplate.queryForObject(
                sql,
                Map.of("playerId", playerId),
                (resultSet, rowNumber) -> new AnalysisProgress(
                        resultSet.getLong("total_games"),
                        resultSet.getLong("analyzed_games"),
                        resultSet.getLong("evaluated_games")
                )
        );
    }

    public record PendingGame(long id, String color, String movesSan) {
    }

    public record GameEvaluationUpdate(long gameId, Integer evalCp, Short depth) {
    }

    public record AnalysisProgress(long totalGames, long analyzedGames, long evaluatedGames) {
        public long pendingGames() {
            return Math.max(0, totalGames - analyzedGames);
        }
    }
}
