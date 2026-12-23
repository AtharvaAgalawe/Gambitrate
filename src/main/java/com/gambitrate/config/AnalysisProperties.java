package com.gambitrate.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Validated
@ConfigurationProperties(prefix = "gambitrate.analysis")
public record AnalysisProperties(
        boolean enabled,
        @NotBlank String stockfishPath,
        @Min(1) @Max(40) int depth,
        @Min(2) @Max(80) int openingPlies,
        @Min(1) @Max(500) int batchSize,
        @NotNull Duration timeout
) {

    public AnalysisProperties {
        if (timeout != null && (timeout.isZero() || timeout.isNegative())) {
            throw new IllegalArgumentException("gambitrate.analysis.timeout must be positive");
        }
    }
}
