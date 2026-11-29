package com.example.demo.marketdata;

import java.math.BigDecimal;
import java.time.Instant;

public record CandleObservation(
        Instant time, BigDecimal open, BigDecimal high, BigDecimal low, BigDecimal close, long volume
) {
}
