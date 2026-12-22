package com.gambitrate.api.dto;

import com.gambitrate.analysis.OpeningAnalysisStatus;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "OpeningAnalysisStatus",
        description = "Progress of Stockfish opening evaluation for one player.")
public record OpeningAnalysisStatusResponse(
        @Schema(example = "hikaru") String username,
        @Schema(description = "Whether Stockfish analysis is enabled.", example = "true")
        boolean enabled,
        @Schema(description = "Whether a background analysis worker is currently running.", example = "true")
        boolean running,
        @Schema(description = "Stockfish search depth used per position.", example = "12")
        int depth,
        @Schema(description = "Plies replayed from each game before evaluating the position.", example = "12")
        int openingPlies,
        @Schema(description = "Total games stored for the player.", example = "2465")
        long totalGames,
        @Schema(description = "Games processed so far (including games too short to evaluate).",
                example = "1200")
        long analyzedGames,
        @Schema(description = "Games with a stored Stockfish evaluation.", example = "1180")
        long evaluatedGames,
        @Schema(description = "Games still waiting for analysis.", example = "1265")
        long pendingGames,
        @Schema(description = "analyzedGames / totalGames, from 0 to 1.", example = "0.4868")
        double progress,
        @Schema(description = "Last analysis error, if any.", example = "Could not start Stockfish at 'stockfish'.",
                nullable = true)
        String error
) {

    public static OpeningAnalysisStatusResponse from(OpeningAnalysisStatus status) {
        return new OpeningAnalysisStatusResponse(
                status.username(),
                status.enabled(),
                status.running(),
                status.depth(),
                status.openingPlies(),
                status.totalGames(),
                status.analyzedGames(),
                status.evaluatedGames(),
                status.pendingGames(),
                status.progress(),
                status.error()
        );
    }
}
