package com.example.demo.analysis.core;

import com.example.demo.analysis.AnalysisContext;
import com.example.demo.analysis.AnalysisEngine;
import com.example.demo.analysis.AnalysisResult;
import com.example.demo.analysis.CompletedCandles;
import com.example.demo.marketdata.CandleObservation;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

abstract class CandleResearchEngine implements AnalysisEngine {
    protected List<CandleObservation> recent(AnalysisContext context, int count) {
        List<CandleObservation> completed = CompletedCandles.from(context);
        if (completed.size() < count) {
            return List.of();
        }
        List<CandleObservation> window = completed.subList(completed.size() - count, completed.size());
        for (int i = 0; i < window.size(); i++) {
            CandleObservation candle = window.get(i);
            if (candle.open() == null || candle.high() == null || candle.low() == null || candle.close() == null
                    || candle.low().signum() < 0 || candle.high().compareTo(candle.low()) < 0
                    || candle.open().compareTo(candle.low()) < 0 || candle.open().compareTo(candle.high()) > 0
                    || candle.close().compareTo(candle.low()) < 0 || candle.close().compareTo(candle.high()) > 0
                    || candle.volume() < 0 || (i > 0 && candle.time().equals(window.get(i - 1).time()))) {
                throw new IllegalArgumentException("Invalid or duplicate candle data in analysis window");
            }
        }
        return window;
    }

    protected AnalysisResult insufficient(AnalysisContext context, int required) {
        return result(context, "INSUFFICIENT_DATA", false,
                List.of("At least " + required + " completed candles are required"));
    }

    protected AnalysisResult result(AnalysisContext context, String signal, boolean complete, List<String> facts) {
        List<String> evidence = new ArrayList<>(facts);
        evidence.add("Candle refresh status: " + context.candleDataStatus());
        evidence.add("Candle freshness, gaps, trading sessions and historical corrections have not been verified");
        evidence.add("Research observation only; not a prediction or trading recommendation");
        AnalysisResult.Status status = complete && "AVAILABLE".equals(context.candleDataStatus())
                ? AnalysisResult.Status.SUCCESS : AnalysisResult.Status.DEGRADED;
        return new AnalysisResult(context.instrument(), getEngineName(), "1.0", context.timeframe(),
                Instant.now(), signal, 0, List.copyOf(evidence), null, "ANGEL_ONE_HISTORICAL", status, null);
    }
}
