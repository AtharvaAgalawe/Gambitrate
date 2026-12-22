package com.gambitrate.analysis;

/**
 * Raw Stockfish score from the side-to-move's point of view, exactly as reported by UCI.
 */
public record EngineScore(Integer centipawns, Integer mate, int depth) {
}
