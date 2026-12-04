package com.example.demo.analysis.dataquality;

import com.example.demo.analysis.AnalysisContext;
import com.example.demo.analysis.AnalysisEngine;
import com.example.demo.analysis.AnalysisResult;
import com.example.demo.analysis.CompletedCandles;
import com.example.demo.marketdata.CandleObservation;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class HistoricalCandleQualityEngine implements AnalysisEngine {
    private static final ZoneId MARKET_ZONE = ZoneId.of("Asia/Kolkata");

    @Override
    public String getEngineName() {
        return "historical-candle-quality";
    }

    @Override
    public AnalysisResult analyze(AnalysisContext context) {
        List<CandleObservation> candles = CompletedCandles.from(context);
        List<String> evidence = new ArrayList<>();
        evidence.add("Completed candles: " + candles.size());
        evidence.add("Candle refresh status: " + context.candleDataStatus());
        if (candles.isEmpty()) {
            evidence.add("No completed candles available for inspection");
            return result(context, "NO_DATA", evidence);
        }
        evidence.add("Latest completed candle: " + candles.get(candles.size() - 1).time());
        if (!"1m".equals(context.timeframe())) {
            evidence.add("Gap detection is only supported for 1m; completeness is not verified for this timeframe");
            return result(context, "NOT_VERIFIED", evidence);
        }
        long missing = 0;
        int gaps = 0;
        if (candles.stream().anyMatch(candle ->
                candle.time().getEpochSecond() % 60 != 0 || candle.time().getNano() != 0)) {
            throw new IllegalArgumentException("Misaligned historical candle timestamp");
        }
        for (int i = 1; i < candles.size(); i++) {
            Instant previous = candles.get(i - 1).time();
            Instant current = candles.get(i).time();
            Duration distance = Duration.between(previous, current);
            if (distance.isZero() || distance.isNegative()) {
                throw new IllegalArgumentException("Duplicate historical candle timestamp");
            }
            if (previous.atZone(MARKET_ZONE).toLocalDate().equals(current.atZone(MARKET_ZONE).toLocalDate())
                    && distance.compareTo(Duration.ofMinutes(1)) > 0) {
                missing += distance.toMinutes() - 1;
                gaps++;
            }
        }
        if (candles.size() == 1) {
            evidence.add("Only one completed candle; no consecutive pair can be inspected");
        }
        evidence.add("Same-date gaps between observed candles: " + gaps);
        evidence.add("Potential missing minute intervals between observed candles: " + missing);
        evidence.add("Gaps may reflect halts or special sessions; market calendar and trading status not checked");
        evidence.add("Session boundaries, missing full sessions, latest-data freshness and corrections not verified");
        return result(context, gaps > 0 ? "POTENTIAL_GAPS" : "NOT_VERIFIED", evidence);
    }

    private AnalysisResult result(AnalysisContext context, String signal, List<String> evidence) {
        return new AnalysisResult(context.instrument(), getEngineName(), "1.0", context.timeframe(),
                Instant.now(), signal, 0, List.copyOf(evidence), null, "ANGEL_ONE_HISTORICAL",
                AnalysisResult.Status.DEGRADED, null);
    }
}
