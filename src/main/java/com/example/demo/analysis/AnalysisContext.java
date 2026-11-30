package com.example.demo.analysis;

import java.time.Instant;
import java.util.List;
import com.example.demo.marketdata.CandleObservation;

public record AnalysisContext(
        String instrument,
        String timeframe,
        Instant requestedAt,
        List<CandleObservation> candles,
        String candleDataStatus
) {
    public AnalysisContext {
        candles = List.copyOf(candles);
    }

    public AnalysisContext(String instrument, String timeframe, Instant requestedAt) {
        this(instrument, timeframe, requestedAt, List.of(), "NO_DATA");
    }
}
