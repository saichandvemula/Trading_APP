package com.example.demo.analysis.dataquality;

import com.example.demo.analysis.AnalysisContext;
import com.example.demo.analysis.AnalysisEngine;
import com.example.demo.analysis.AnalysisResult;
import com.example.demo.domain.MarketTickEntity;
import com.example.demo.repository.MarketTickRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class MarketDataQualityEngine implements AnalysisEngine {

    private static final String ENGINE_NAME = "market-data-quality";

    private final MarketTickRepository marketTickRepository;
    private final MarketDataQualityProperties properties;

    public MarketDataQualityEngine(
            MarketTickRepository marketTickRepository,
            MarketDataQualityProperties properties
    ) {
        this.marketTickRepository = marketTickRepository;
        this.properties = properties;
    }

    @Override
    public String getEngineName() {
        return ENGINE_NAME;
    }

    @Override
    @Transactional(readOnly = true)
    public AnalysisResult analyze(AnalysisContext context) {
        String instrument = context.instrument().trim().toUpperCase(Locale.ROOT);
        Instant analyzedAt = Instant.now();
        Optional<MarketTickEntity> latest = marketTickRepository
                .findTopByStockNameOrderByTickTimeDesc(instrument);

        if (latest.isEmpty()) {
            return result(
                    context,
                    instrument,
                    analyzedAt,
                    "NO_DATA",
                    0,
                    List.of("No persisted live tick was found for this instrument"),
                    null,
                    AnalysisResult.Status.DEGRADED
            );
        }

        MarketTickEntity tick = latest.get();
        Instant exchangeTime = tick.getExchangeTime();
        if (exchangeTime == null) {
            return result(context, instrument, analyzedAt, "EXCHANGE_TIME_UNAVAILABLE", 0,
                    List.of("Exchange timestamp is unavailable; receipt time cannot establish feed freshness",
                            "Last tick receipt time: " + tick.getTickTime()),
                    null, AnalysisResult.Status.DEGRADED);
        }
        long ageSeconds = Duration.between(exchangeTime, analyzedAt).getSeconds();
        Instant validUntil = exchangeTime.plusSeconds(properties.staleAfterSeconds());
        if (ageSeconds < 0 || ageSeconds > properties.staleAfterSeconds()) {
            return result(
                    context,
                    instrument,
                    analyzedAt,
                    "STALE",
                    0,
                    List.of(
                            "Exchange timestamp age in seconds: " + ageSeconds,
                            "Last exchange timestamp: " + exchangeTime,
                            "Last tick receipt time: " + tick.getTickTime()
                    ),
                    validUntil,
                    AnalysisResult.Status.DEGRADED
            );
        }

        return result(
                context,
                instrument,
                analyzedAt,
                "FRESH",
                100,
                List.of(
                        "Latest live tick is " + ageSeconds + " seconds old",
                        "Last exchange timestamp: " + exchangeTime,
                        "Last tick receipt time: " + tick.getTickTime(),
                        "A fresh exchange message does not guarantee a recent trade",
                        "Last traded price: " + tick.getLastTradedPrice()
                ),
                validUntil,
                AnalysisResult.Status.SUCCESS
        );
    }

    private AnalysisResult result(
            AnalysisContext context,
            String instrument,
            Instant analyzedAt,
            String signal,
            int confidence,
            List<String> evidence,
            Instant validUntil,
            AnalysisResult.Status status
    ) {
        return new AnalysisResult(
                instrument,
                ENGINE_NAME,
                "1.0",
                context.timeframe(),
                analyzedAt,
                signal,
                confidence,
                evidence,
                validUntil,
                "ANGEL_ONE_WEBSOCKET",
                status,
                null
        );
    }
}
