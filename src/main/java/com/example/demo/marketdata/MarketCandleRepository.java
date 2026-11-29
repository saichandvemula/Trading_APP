package com.example.demo.marketdata;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MarketCandleRepository extends JpaRepository<MarketCandle, Long> {
    List<MarketCandle> findByExchangeAndSymbolTokenAndTimeframeAndCandleTimeBetween(
            String exchange, String symbolToken, String timeframe, Instant from, Instant through);
}
