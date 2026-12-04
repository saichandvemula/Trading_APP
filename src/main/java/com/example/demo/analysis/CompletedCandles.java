package com.example.demo.analysis;

import com.example.demo.marketdata.CandleObservation;
import com.example.demo.marketdata.CandleTimeframe;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;

public final class CompletedCandles {
    private static final ZoneId MARKET_ZONE = ZoneId.of("Asia/Kolkata");

    private CompletedCandles() {
    }

    public static List<CandleObservation> from(AnalysisContext context) {
        CandleTimeframe timeframe = CandleTimeframe.parse(context.timeframe());
        return context.candles().stream()
                .sorted(Comparator.comparing(CandleObservation::time))
                .filter(candle -> timeframe == CandleTimeframe.ONE_DAY
                        ? candle.time().atZone(MARKET_ZONE).toLocalDate()
                                .isBefore(context.requestedAt().atZone(MARKET_ZONE).toLocalDate())
                        : !candle.time().plusSeconds(timeframe.minutes() * 60L).isAfter(context.requestedAt()))
                .toList();
    }
}
