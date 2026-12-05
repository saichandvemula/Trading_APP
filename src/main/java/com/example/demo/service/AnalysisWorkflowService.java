package com.example.demo.service;

import com.example.demo.analysis.AnalysisContext;
import com.example.demo.analysis.AnalysisEngine;
import com.example.demo.analysis.AnalysisResult;
import com.example.demo.analysis.AnalysisWorkflowResponse;
import com.example.demo.marketdata.CandlePreparationService;
import com.example.demo.marketdata.CandleTimeframe;
import com.example.demo.marketdata.LiveFeedPreparation;
import com.example.demo.marketdata.LiveFeedPreparationService;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;

@Service
public class AnalysisWorkflowService {

    private final List<AnalysisEngine> engines;
    private final CandlePreparationService candlePreparationService;
    private final LiveFeedPreparationService liveFeedPreparationService;

    public AnalysisWorkflowService(
            List<AnalysisEngine> engines, CandlePreparationService candlePreparationService,
            LiveFeedPreparationService liveFeedPreparationService
    ) {
        this.engines = List.copyOf(engines);
        this.candlePreparationService = candlePreparationService;
        this.liveFeedPreparationService = liveFeedPreparationService;
    }

    public AnalysisWorkflowResponse analyze(String instrument, String timeframe) {
        String normalizedInstrument = instrument.trim().toUpperCase(Locale.ROOT);
        CandleTimeframe selectedTimeframe = CandleTimeframe.parse(timeframe);
        CandlePreparationService.PreparedCandles prepared =
                candlePreparationService.prepare(normalizedInstrument, selectedTimeframe);
        LiveFeedPreparation liveFeed = liveFeedPreparationService.prepare(normalizedInstrument);
        AnalysisContext context = new AnalysisContext(
                normalizedInstrument, selectedTimeframe.label(), Instant.now(), prepared.candles(),
                prepared.summary().status());
        List<AnalysisResult> results = engines.stream()
                .map(engine -> runEngine(engine, context))
                .toList();
        int failedEngines = (int) results.stream()
                .filter(result -> result.status() == AnalysisResult.Status.FAILED)
                .count();
        int successfulEngines = (int) results.stream()
                .filter(result -> result.status() == AnalysisResult.Status.SUCCESS)
                .count();
        int degradedEngines = (int) results.stream()
                .filter(result -> result.status() == AnalysisResult.Status.DEGRADED)
                .count();
        int coveragePercent = results.isEmpty() ? 0 : successfulEngines * 100 / results.size();

        return new AnalysisWorkflowResponse(
                normalizedInstrument,
                selectedTimeframe.label(),
                Instant.now(),
                prepared.summary(),
                liveFeed,
                results.size(),
                successfulEngines,
                degradedEngines,
                failedEngines,
                coveragePercent,
                "Percentage of engines reporting SUCCESS; not calculation coverage, data completeness or accuracy",
                results
        );
    }

    private AnalysisResult runEngine(AnalysisEngine engine, AnalysisContext context) {
        try {
            return engine.analyze(context);
        } catch (RuntimeException exception) {
            return AnalysisResult.failed(context, engine.getEngineName(), exception);
        }
    }
}
