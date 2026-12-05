package com.example.demo.analysis.indicator;

import com.example.demo.analysis.AnalysisContext;
import com.example.demo.analysis.AnalysisEngine;
import com.example.demo.analysis.AnalysisResult;
import com.example.demo.analysis.CompletedCandles;
import com.example.demo.marketdata.CandleObservation;
import com.example.demo.marketdata.CandleTimeframe;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.Duration;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class EmaCrossoverEngine implements AnalysisEngine {
    private static final int FAST = 20;
    private static final int SLOW = 50;
    private static final ZoneId MARKET_ZONE = ZoneId.of("Asia/Kolkata");

    @Override
    public String getEngineName() {
        return "ema-crossover";
    }

    @Override
    public AnalysisResult analyze(AnalysisContext context) {
        List<CandleObservation> candles = CompletedCandles.from(context);
        List<String> evidence = new ArrayList<>();
        evidence.add("Candle refresh status: " + context.candleDataStatus());
        evidence.add("EMA crossover is an experimental index-point research baseline, not an order");
        if (candles.size() < SLOW + 1) {
            evidence.add("EMA(20)/EMA(50) crossover requires at least 51 completed candles; found " + candles.size());
            return result(context, "INSUFFICIENT_DATA", evidence);
        }
        for (int i = 0; i < candles.size(); i++) {
            CandleObservation candle = candles.get(i);
            if (candle.close() == null || candle.close().signum() < 0
                    || (i > 0 && candle.time().equals(candles.get(i - 1).time()))) {
                throw new IllegalArgumentException("Invalid or duplicate completed candle data");
            }
        }
        CandleObservation previousCandle = candles.get(candles.size() - 2);
        CandleObservation latestCandle = candles.get(candles.size() - 1);
        CandleTimeframe timeframe = CandleTimeframe.parse(context.timeframe());
        boolean adjacent = timeframe == CandleTimeframe.ONE_DAY
                ? previousCandle.time().atZone(MARKET_ZONE).toLocalDate().plusDays(1)
                        .equals(latestCandle.time().atZone(MARKET_ZONE).toLocalDate())
                : previousCandle.time().atZone(MARKET_ZONE).toLocalDate()
                        .equals(latestCandle.time().atZone(MARKET_ZONE).toLocalDate())
                        && Duration.between(previousCandle.time(), latestCandle.time())
                                .equals(Duration.ofMinutes(timeframe.minutes()));
        if (!adjacent) {
            evidence.add("Crossover not evaluated: latest completed candle pair is not known to be adjacent");
            evidence.add("Session calendar and historical candle completeness are not verified");
            return result(context, "PAIR_NOT_VERIFIED", evidence);
        }
        List<BigDecimal> closes = candles.stream().map(CandleObservation::close).toList();
        List<BigDecimal> fast = EmaSeries.calculate(closes, FAST);
        List<BigDecimal> slow = EmaSeries.calculate(closes, SLOW);
        int fastLast = fast.size() - 1;
        int slowLast = slow.size() - 1;
        int previous = fast.get(fastLast - 1).compareTo(slow.get(slowLast - 1));
        int current = fast.get(fastLast).compareTo(slow.get(slowLast));
        String signal = previous <= 0 && current > 0 ? "CROSS_UP"
                : previous >= 0 && current < 0 ? "CROSS_DOWN" : "NO_CROSS";
        evidence.add("Previous completed candle: " + candles.get(candles.size() - 2).time());
        evidence.add("Latest completed candle: " + candles.get(candles.size() - 1).time());
        evidence.add("EMA(20): " + format(fast.get(fastLast)));
        evidence.add("EMA(50): " + format(slow.get(slowLast)));
        evidence.add("Crossovers use unrounded EMA values; equal prior values are eligible for a cross");
        evidence.add("EMAs use SMA seeds and all completed candles in the requested lookback");
        evidence.add("Freshness, earlier gaps, session continuity and corrections are not verified");
        evidence.add("No position, fill, backtest result or trading recommendation is implied");
        return result(context, signal, evidence);
    }

    private String format(BigDecimal value) {
        return value.setScale(4, RoundingMode.HALF_UP).toPlainString();
    }

    private AnalysisResult result(AnalysisContext context, String signal, List<String> evidence) {
        return new AnalysisResult(context.instrument(), getEngineName(), "1.0", context.timeframe(), Instant.now(),
                signal, 0, List.copyOf(evidence), null, "ANGEL_ONE_HISTORICAL", AnalysisResult.Status.DEGRADED, null);
    }
}
