package com.example.demo.analysis;

import java.time.Instant;
import java.util.List;
import com.example.demo.marketdata.CandlePreparation;
import com.example.demo.marketdata.LiveFeedPreparation;

public record AnalysisWorkflowResponse(
        String instrument,
        String timeframe,
        Instant completedAt,
        CandlePreparation candleData,
        LiveFeedPreparation liveFeed,
        int totalEngines,
        int successfulEngines,
        int degradedEngines,
        int failedEngines,
        int coveragePercent,
        String coverageMeaning,
        List<AnalysisResult> results
) {
}
