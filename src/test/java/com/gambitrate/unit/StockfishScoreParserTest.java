package com.gambitrate.unit;

import com.gambitrate.analysis.EngineScore;
import com.gambitrate.analysis.StockfishScoreParser;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class StockfishScoreParserTest {

    @Test
    void parseInfoLine_readsCentipawnScoreAndDepth() {
        Optional<StockfishScoreParser.ParsedInfo> parsed = StockfishScoreParser.parseInfoLine(
                "info depth 12 seldepth 16 multipv 1 score cp 34 nodes 12345 nps 50000 hashfull 3 tbhits 0 time 120 pv e4 e5"
        );

        assertThat(parsed).isPresent();
        assertThat(parsed.get().depth()).isEqualTo(12);
        assertThat(parsed.get().centipawns()).isEqualTo(34);
        assertThat(parsed.get().mate()).isNull();
    }

    @Test
    void parseInfoLine_readsMateScoresIncludingNegative() {
        assertThat(StockfishScoreParser.parseInfoLine(
                "info depth 9 seldepth 12 multipv 1 score mate -3 nodes 800 nps 40000 pv Qh4"
        )).isPresent().get().satisfies(info -> {
            assertThat(info.depth()).isEqualTo(9);
            assertThat(info.mate()).isEqualTo(-3);
            assertThat(info.centipawns()).isNull();
        });

        assertThat(StockfishScoreParser.parseInfoLine(
                "info depth 4 seldepth 5 multipv 1 score mate 2 nodes 100 pv Qh5"
        )).isPresent().get().satisfies(info -> assertThat(info.mate()).isEqualTo(2));
    }

    @Test
    void parseInfoLine_ignoresStringAndNonScoreLines() {
        assertThat(StockfishScoreParser.parseInfoLine(
                "info string NNUE evaluation using nn-1111.nnue"
        )).isEmpty();
        assertThat(StockfishScoreParser.parseInfoLine(
                "info depth 1 seldepth 1 currmove e2e4 currmovenumber 1"
        )).isEmpty();
        assertThat(StockfishScoreParser.parseInfoLine("bestmove e2e4")).isEmpty();
        assertThat(StockfishScoreParser.isBestMove("bestmove e2e4 ponder e7e5")).isTrue();
        assertThat(StockfishScoreParser.isBestMove("info depth 1 score cp 0")).isFalse();
    }

    @Test
    void toPlayerCentipawns_convertsFromSideToMoveToPlayersPerspective() {
        EngineScore whiteToMoveCp = new EngineScore(35, null, 12);
        assertThat(StockfishScoreParser.toPlayerCentipawns(whiteToMoveCp, true, true)).isEqualTo(35);
        assertThat(StockfishScoreParser.toPlayerCentipawns(whiteToMoveCp, true, false)).isEqualTo(-35);

        EngineScore blackToMoveCp = new EngineScore(35, null, 12);
        assertThat(StockfishScoreParser.toPlayerCentipawns(blackToMoveCp, false, true)).isEqualTo(-35);
        assertThat(StockfishScoreParser.toPlayerCentipawns(blackToMoveCp, false, false)).isEqualTo(35);
    }

    @Test
    void toPlayerCentipawns_mapsMateAndClampsExtremeScores() {
        EngineScore mateForSideToMove = new EngineScore(null, 4, 12);
        assertThat(StockfishScoreParser.toPlayerCentipawns(mateForSideToMove, true, true)).isEqualTo(1000);
        assertThat(StockfishScoreParser.toPlayerCentipawns(mateForSideToMove, true, false)).isEqualTo(-1000);
        assertThat(StockfishScoreParser.toPlayerCentipawns(mateForSideToMove, false, false)).isEqualTo(1000);
        assertThat(StockfishScoreParser.toPlayerCentipawns(mateForSideToMove, false, true)).isEqualTo(-1000);

        assertThat(StockfishScoreParser.toPlayerCentipawns(new EngineScore(2400, null, 12), true, true))
                .isEqualTo(1000);
        assertThat(StockfishScoreParser.toPlayerCentipawns(new EngineScore(-2400, null, 12), true, true))
                .isEqualTo(-1000);
        assertThat(StockfishScoreParser.toPlayerCentipawns(new EngineScore(null, -2, 12), true, true))
                .isEqualTo(-1000);
    }
}
