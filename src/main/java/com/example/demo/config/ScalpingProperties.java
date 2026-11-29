package com.example.demo.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "trading.scalping")
public record ScalpingProperties(
        @Min(2) int minTicks,
        @Positive int lookbackMinutes,
        @Positive int staleAfterSeconds,
        @Positive double minMovePercent,
        @Positive double strongMovePercent
) {
}
