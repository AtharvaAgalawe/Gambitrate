package com.gambitrate.unit;

import com.gambitrate.analysis.OpeningPositionExtractor;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class OpeningPositionExtractorTest {

    private final OpeningPositionExtractor extractor = new OpeningPositionExtractor();

    @Test
    void positionAfterPlies_returnsFenAndSideToMove() {
        Optional<OpeningPositionExtractor.OpeningPosition> position =
                extractor.positionAfterPlies("e4 e5 Nf3 Nc6 Bc4", 5);

        assertThat(position).isPresent();
        assertThat(position.get().whiteToMove()).isFalse();
        assertThat(position.get().fen()).isEqualTo(
                "r1bqkbnr/pppp1ppp/2n5/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R b KQkq - 3 3"
        );
    }

    @Test
    void positionAfterPlies_reportsWhiteToMoveAfterEvenPlies() {
        Optional<OpeningPositionExtractor.OpeningPosition> position =
                extractor.positionAfterPlies("e4 e5 Nf3 Nc6 Bc4 Bc5", 6);

        assertThat(position).isPresent();
        assertThat(position.get().whiteToMove()).isTrue();
        assertThat(position.get().fen()).startsWith("r1bqk1nr/pppp1ppp/2n5/2b1p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w");
    }

    @Test
    void positionAfterPlies_skipsGamesShorterThanTheOpeningWindow() {
        assertThat(extractor.positionAfterPlies("e4 e5 Nf3", 12)).isEmpty();
        assertThat(extractor.positionAfterPlies("", 12)).isEmpty();
        assertThat(extractor.positionAfterPlies(null, 12)).isEmpty();
    }

    @Test
    void positionAfterPlies_skipsIllegalMoveLists() {
        assertThat(extractor.positionAfterPlies("e4 e5 Nf6 Nf6", 4)).isEmpty();
        assertThat(extractor.positionAfterPlies("not-a-move d5", 2)).isEmpty();
    }
}
