package com.example.demo.analysis.context;

import com.example.demo.analysis.AnalysisContext;
import com.example.demo.analysis.AnalysisEngine;
import com.example.demo.analysis.AnalysisResult;
import com.example.demo.analysis.CompletedCandles;
import com.example.demo.marketdata.CandleObservation;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class MarketRegimeEngine implements AnalysisEngine {
    @Override
    public String getEngineName() {
        return "market-regime";
    }

    @Override
    public AnalysisResult analyze(AnalysisContext context) {
        List<CandleObservation> completed = CompletedCandles.from(context);
        if (completed.size() < 50) {
            return result(context, "INSUFFICIENT_DATA", List.of(
                    "Completed candles: " + completed.size(),
                    "At least 50 completed candles are required"));
        }

        List<CandleObservation> latest50 = completed.subList(completed.size() - 50, completed.size());
        List<CandleObservation> latest20 = latest50.subList(30, 50);

        BigDecimal sma20 = average(latest20);
        BigDecimal sma50 = average(latest50);
        BigDecimal latestClose = latest50.get(49).close();
        BigDecimal threshold = sma50.multiply(BigDecimal.valueOf(0.005));

        String signal;
        if (latestClose.compareTo(sma20) > 0
                && sma20.compareTo(sma50) > 0
                && sma20.subtract(sma50).compareTo(threshold) >= 0) {
            signal = "UPTREND";
        } else if (latestClose.compareTo(sma20) < 0
                && sma20.compareTo(sma50) < 0
                && sma50.subtract(sma20).compareTo(threshold) >= 0) {
            signal = "DOWNTREND";
        } else {
            signal = "RANGE_BOUND";
        }

        List<String> evidence = List.of(
                "Latest completed candle: " + latest50.get(49).time(),
                "SMA(20): " + sma20.setScale(4, RoundingMode.HALF_UP),
                "SMA(50): " + sma50.setScale(4, RoundingMode.HALF_UP),
                "Latest close: " + latestClose,
                "Rule: aligned SMAs and 0.5% separation indicate trend; otherwise range-bound",
                "Candle freshness, gaps, sessions and corrections are not verified",
                "Descriptive research regime, not a prediction or trading recommendation");
        return result(context, signal, evidence);
    }

    private BigDecimal average(List<CandleObservation> candles) {
        return candles.stream()
                .map(CandleObservation::close)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(candles.size()), 4, RoundingMode.HALF_UP);
    }

    private AnalysisResult result(AnalysisContext context, String signal, List<String> evidence) {
        return new AnalysisResult(
                context.instrument(),
                getEngineName(),
                "1.0",
                context.timeframe(),
                Instant.now(),
                signal,
                0,
                evidence,
                null,
                "ANGEL_ONE_HISTORICAL",
                AnalysisResult.Status.DEGRADED,
                null);
    }
}
