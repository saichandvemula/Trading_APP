package com.example.demo.analysis;

import com.example.demo.marketdata.CandleObservation;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;

public final class CompletedCandles {
    private static final ZoneId MARKET_ZONE = ZoneId.of("Asia/Kolkata");

    private CompletedCandles() {
    }

    public static List<CandleObservation> from(AnalysisContext context) {
        return context.candles().stream()
                .sorted(Comparator.comparing(CandleObservation::time))
                .filter(candle -> switch (context.timeframe()) {
                    case "1m" -> !candle.time().plusSeconds(60).isAfter(context.requestedAt());
                    case "1d" -> candle.time().atZone(MARKET_ZONE).toLocalDate()
                            .isBefore(context.requestedAt().atZone(MARKET_ZONE).toLocalDate());
                    default -> throw new IllegalArgumentException("Unsupported candle timeframe: " + context.timeframe());
                })
                .toList();
    }
}
