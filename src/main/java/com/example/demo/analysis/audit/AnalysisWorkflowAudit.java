package com.example.demo.analysis.audit;

import com.example.demo.analysis.AnalysisResult;
import java.time.Instant;
import java.util.List;

public record AnalysisWorkflowAudit(
        String correlationId,
        String instrument,
        String timeframe,
        Instant startedAt,
        Instant completedAt,
        WorkflowStatus workflowStatus,
        List<EngineAudit> engines
) {
    public AnalysisWorkflowAudit {
        correlationId = correlationId == null || correlationId.isBlank() || correlationId.length() > 128
                ? null : correlationId;
        instrument = instrument == null || instrument.length() > 64
                || !instrument.matches("[A-Z0-9][A-Z0-9 .&_-]*") ? null : instrument;
        engines = List.copyOf(engines);
    }

    public enum WorkflowStatus {
        COMPLETED,
        FAILED
    }

    public record EngineAudit(String engineName, AnalysisResult.Status status) {
    }
}
