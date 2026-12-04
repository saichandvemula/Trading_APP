package com.example.demo.marketdata;

import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "trading.candles")
public record CandleSettings(
        @Positive int oneMinuteLookbackDays,
        @Positive int oneDayLookbackDays,
        @Positive int intradayLookbackDays,
        @Positive int refreshOverlapDays
) {
}
