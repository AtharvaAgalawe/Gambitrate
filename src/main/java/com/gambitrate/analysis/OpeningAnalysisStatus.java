package com.gambitrate.analysis;

public record OpeningAnalysisStatus(
        String username,
        boolean enabled,
        boolean running,
        int depth,
        int openingPlies,
        long totalGames,
        long analyzedGames,
        long evaluatedGames,
        long pendingGames,
        double progress,
        String error
) {
}
