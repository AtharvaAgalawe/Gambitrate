package com.gambitrate.analysis;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class StockfishScoreParser {

    private static final Pattern INFO_PATTERN = Pattern.compile(
            "^info\\s+depth\\s+(\\d+)\\b.*?\\bscore\\s+(cp|mate)\\s+(-?\\d+)"
    );

    private StockfishScoreParser() {
    }

    public static Optional<ParsedInfo> parseInfoLine(String line) {
        if (line == null || !line.startsWith("info ") || line.startsWith("info string")) {
            return Optional.empty();
        }
        Matcher matcher = INFO_PATTERN.matcher(line);
        if (!matcher.find()) {
            return Optional.empty();
        }
        int depth = Integer.parseInt(matcher.group(1));
        String kind = matcher.group(2);
        int value = Integer.parseInt(matcher.group(3));
        if ("mate".equals(kind)) {
            return Optional.of(new ParsedInfo(depth, null, value));
        }
        return Optional.of(new ParsedInfo(depth, value, null));
    }

    public static boolean isBestMove(String line) {
        return line != null && line.startsWith("bestmove");
    }

    /**
     * Convert a raw side-to-move score into centipawns from the player's point of view.
     * Mate scores are mapped to +/-10 pawns (1000 cp) and centipawns are clamped to that range.
     */
    public static int toPlayerCentipawns(EngineScore score, boolean whiteToMove, boolean playerIsWhite) {
        if (score.mate() != null) {
            int whiteMate = whiteToMove ? score.mate() : -score.mate();
            int playerMate = playerIsWhite ? whiteMate : -whiteMate;
            return playerMate > 0 ? 1000 : -1000;
        }
        int rawCp = score.centipawns() == null ? 0 : score.centipawns();
        int whiteCp = whiteToMove ? rawCp : -rawCp;
        int playerCp = playerIsWhite ? whiteCp : -whiteCp;
        return Math.max(-1000, Math.min(1000, playerCp));
    }

    public record ParsedInfo(int depth, Integer centipawns, Integer mate) {
    }
}
