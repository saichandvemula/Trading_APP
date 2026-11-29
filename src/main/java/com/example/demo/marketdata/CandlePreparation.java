package com.example.demo.marketdata;

import java.time.Instant;

public record CandlePreparation(
        String source,
        String exchange,
        String symbolToken,
        String timeframe,
        int lookbackCalendarDays,
        Instant requestedFrom,
        Instant requestedThrough,
        int storedCandles,
        int brokerCandles,
        String status,
        String message
) {
}
