package com.example.demo.analysis;

import java.time.Instant;
import java.util.List;

public record AnalysisResult(
        String instrument,
        String engineName,
        String engineVersion,
        String timeframe,
        Instant analyzedAt,
        String signal,
        int confidence,
        List<String> evidence,
        Instant validUntil,
        String source,
        Status status,
        String error
) {
    public enum Status {
        SUCCESS,
        DEGRADED,
        FAILED
    }

    public static AnalysisResult failed(AnalysisContext context, String engineName, RuntimeException exception) {
        return new AnalysisResult(
                context.instrument(),
                engineName,
                "1.0",
                context.timeframe(),
                Instant.now(),
                "UNAVAILABLE",
                0,
                List.of(),
                null,
                null,
                Status.FAILED,
                exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage()
        );
    }
}
