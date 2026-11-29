package com.example.demo.analysis.dataquality;

import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "trading.data-quality")
public record MarketDataQualityProperties(
        @Positive int staleAfterSeconds
) {
}
