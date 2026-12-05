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
import org.springframework.stereotype.Component;

@Component
public class MacdEngine implements AnalysisEngine {
    private static final int FAST_PERIOD = 12;
    private static final int SLOW_PERIOD = 26;
    private static final int SIGNAL_PERIOD = 9;
    private static final int MIN_CANDLES = SLOW_PERIOD + SIGNAL_PERIOD - 1;

    @Override
    public String getEngineName() {
        return "macd";
    }

    @Override
    public AnalysisResult analyze(AnalysisContext context) {
        List<CandleObservation> candles = CompletedCandles.from(context);
        List<String> evidence = new ArrayList<>();
        evidence.add("Candle refresh status: " + context.candleDataStatus());
        evidence.add("MACD uses all completed candles in the requested lookback; changing the lookback can change its seed");
        if (candles.size() < MIN_CANDLES) {
            evidence.add("MACD(12,26,9) requires at least 34 completed candles; found " + candles.size());
            return result(context, "INSUFFICIENT_DATA", evidence);
        }
        for (int i = 0; i < candles.size(); i++) {
            CandleObservation candle = candles.get(i);
            if (candle.close() == null || candle.close().signum() < 0
                    || (i > 0 && candle.time().equals(candles.get(i - 1).time()))) {
                throw new IllegalArgumentException("Invalid or duplicate completed candle data");
            }
        }
        List<BigDecimal> closes = candles.stream().map(CandleObservation::close).toList();
        List<BigDecimal> fast = EmaSeries.calculate(closes, FAST_PERIOD);
        List<BigDecimal> slow = EmaSeries.calculate(closes, SLOW_PERIOD);
        List<BigDecimal> macdSeries = new ArrayList<>();
        for (int i = 0; i < slow.size(); i++) {
            macdSeries.add(fast.get(i + SLOW_PERIOD - FAST_PERIOD).subtract(slow.get(i)));
        }
        List<BigDecimal> signalSeries = EmaSeries.calculate(macdSeries, SIGNAL_PERIOD);
        BigDecimal macd = macdSeries.get(macdSeries.size() - 1);
        BigDecimal signal = signalSeries.get(signalSeries.size() - 1);
        evidence.add("Latest completed candle: " + candles.get(candles.size() - 1).time());
        evidence.add("MACD(12,26): " + format(macd));
        evidence.add("Signal EMA(9): " + format(signal));
        evidence.add("MACD histogram: " + format(macd.subtract(signal)));
        evidence.add("Candle freshness, missing intervals and corrections have not been verified");
        evidence.add("Descriptive research indicator, not a prediction or trading recommendation");
        return result(context, "INDICATOR_AVAILABLE", evidence);
    }

    private String format(BigDecimal value) {
        return value.setScale(4, RoundingMode.HALF_UP).toPlainString();
    }

    private AnalysisResult result(AnalysisContext context, String signal, List<String> evidence) {
        return new AnalysisResult(context.instrument(), getEngineName(), "1.0", context.timeframe(), Instant.now(),
                signal, 0, List.copyOf(evidence), null, "ANGEL_ONE_HISTORICAL", AnalysisResult.Status.DEGRADED, null);
    }
}
