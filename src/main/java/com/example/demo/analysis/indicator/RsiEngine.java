package com.example.demo.analysis.indicator;

import com.example.demo.analysis.AnalysisContext;
import com.example.demo.analysis.AnalysisEngine;
import com.example.demo.analysis.AnalysisResult;
import com.example.demo.analysis.CompletedCandles;
import com.example.demo.marketdata.CandleObservation;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
public class RsiEngine implements AnalysisEngine {
    private static final int PERIOD = 14;

    @Override
    public String getEngineName() {
        return "rsi";
    }

    @Override
    public AnalysisResult analyze(AnalysisContext context) {
        List<CandleObservation> candles = CompletedCandles.from(context);
        List<String> evidence = new ArrayList<>();
        evidence.add("Candle refresh status: " + context.candleDataStatus());
        evidence.add("RSI uses all completed candles in the requested lookback; changing the lookback can change its seed");
        if (candles.size() < PERIOD + 1) {
            evidence.add("RSI(14) requires at least 15 completed candles; found " + candles.size());
            return result(context, "INSUFFICIENT_DATA", evidence);
        }
        for (int i = 0; i < candles.size(); i++) {
            CandleObservation candle = candles.get(i);
            if (candle.close() == null || candle.close().signum() < 0
                    || (i > 0 && candle.time().equals(candles.get(i - 1).time()))) {
                throw new IllegalArgumentException("Invalid or duplicate completed candle data");
            }
        }
        Optional<BigDecimal> value = WilderRsi.calculate(candles.stream().map(CandleObservation::close).toList(), PERIOD);
        evidence.add("Latest completed candle: " + candles.get(candles.size() - 1).time());
        if (value.isEmpty()) {
            evidence.add("RSI is undefined because both smoothed gains and losses are zero");
            return result(context, "UNDEFINED", evidence);
        }
        evidence.add("RSI(14), Wilder smoothing: " + value.get().setScale(4, RoundingMode.HALF_UP).toPlainString());
        evidence.add("Candle freshness, missing intervals and corrections have not been verified");
        evidence.add("Descriptive research indicator, not a prediction or trading recommendation");
        return result(context, "INDICATOR_AVAILABLE", evidence);
    }

    private AnalysisResult result(AnalysisContext context, String signal, List<String> evidence) {
        return new AnalysisResult(context.instrument(), getEngineName(), "1.0", context.timeframe(), Instant.now(),
                signal, 0, List.copyOf(evidence), null, "ANGEL_ONE_HISTORICAL", AnalysisResult.Status.DEGRADED, null);
    }
}
