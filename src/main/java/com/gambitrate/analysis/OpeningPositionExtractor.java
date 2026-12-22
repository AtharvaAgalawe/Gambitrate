package com.gambitrate.analysis;

import com.github.bhlangonijr.chesslib.Board;
import com.github.bhlangonijr.chesslib.Side;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
public class OpeningPositionExtractor {

    /**
     * Replay the first {@code plies} SAN moves and return the resulting position.
     * Short games and malformed move lists are skipped (empty).
     */
    public Optional<OpeningPosition> positionAfterPlies(String movesSan, int plies) {
        if (movesSan == null || movesSan.isBlank() || plies < 1) {
            return Optional.empty();
        }
        String[] tokens = movesSan.trim().split("\\s+");
        if (tokens.length < plies) {
            return Optional.empty();
        }
        Board board = new Board();
        try {
            for (int index = 0; index < plies; index++) {
                if (!board.doMove(tokens[index])) {
                    return Optional.empty();
                }
            }
            return Optional.of(new OpeningPosition(board.getFen(), board.getSideToMove() == Side.WHITE));
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
    }

    public record OpeningPosition(String fen, boolean whiteToMove) {
    }
}
