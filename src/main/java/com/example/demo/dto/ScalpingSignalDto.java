package com.example.demo.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record ScalpingSignalDto(
        String stockName,
        String action,
        int confidence,
        BigDecimal latestPrice,
        BigDecimal movePercent,
        BigDecimal shortMomentumPercent,
        String optionDirection,
        int ticksUsed,
        boolean stale,
        String reason,
        Instant generatedAt
) {
}
