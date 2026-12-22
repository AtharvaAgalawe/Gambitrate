package com.gambitrate.api;

import com.gambitrate.analysis.OpeningAnalysisService;
import com.gambitrate.api.dto.ApiError;
import com.gambitrate.api.dto.OpeningAnalysisStatusResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/players")
@Validated
@Tag(name = "Analysis")
public class OpeningAnalysisController {

    private final OpeningAnalysisService analysisService;

    public OpeningAnalysisController(OpeningAnalysisService analysisService) {
        this.analysisService = analysisService;
    }

    @PostMapping("/{username}/analysis")
    @Operation(
            summary = "Start Stockfish opening evaluation",
            description = """
                    Queues a background worker that replays each unanalyzed game up to the configured
                    opening window, evaluates the resulting position with Stockfish, and stores the
                    evaluation in centipawns from the player's point of view.

                    Safe to call repeatedly: a running worker is reused and players without pending
                    games return immediately. Returns 202 with the current status.
                    """
    )
    @ApiResponses({
            @ApiResponse(responseCode = "202", description = "Analysis queued or already complete."),
            @ApiResponse(responseCode = "400", description = "Invalid username.",
                    content = @Content(schema = @Schema(implementation = ApiError.class))),
            @ApiResponse(responseCode = "404", description = "Player has not been synced yet.",
                    content = @Content(schema = @Schema(implementation = ApiError.class)))
    })
    public ResponseEntity<OpeningAnalysisStatusResponse> start(
            @PathVariable
            @Pattern(
                    regexp = "^[A-Za-z0-9_-]{1,50}$",
                    message = "username must be 1-50 letters, digits, underscores, or hyphens"
            )
            String username
    ) {
        OpeningAnalysisStatusResponse status = OpeningAnalysisStatusResponse.from(analysisService.start(username));
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(status);
    }

    @GetMapping("/{username}/analysis/status")
    @Operation(
            summary = "Get Stockfish opening evaluation progress",
            description = "Reports how many games have been analyzed and evaluated, and any engine error."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Analysis status."),
            @ApiResponse(responseCode = "400", description = "Invalid username.",
                    content = @Content(schema = @Schema(implementation = ApiError.class))),
            @ApiResponse(responseCode = "404", description = "Player has not been synced yet.",
                    content = @Content(schema = @Schema(implementation = ApiError.class)))
    })
    public OpeningAnalysisStatusResponse status(
            @PathVariable
            @Pattern(
                    regexp = "^[A-Za-z0-9_-]{1,50}$",
                    message = "username must be 1-50 letters, digits, underscores, or hyphens"
            )
            String username
    ) {
        return OpeningAnalysisStatusResponse.from(analysisService.status(username));
    }
}
