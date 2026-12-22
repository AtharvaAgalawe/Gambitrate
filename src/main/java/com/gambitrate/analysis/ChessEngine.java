package com.gambitrate.analysis;

public interface ChessEngine {

    /**
     * Evaluate a FEN position at the requested depth.
     *
     * @return score in side-to-move perspective, as reported by UCI
     */
    EngineScore evaluate(String fen, int depth);
}
