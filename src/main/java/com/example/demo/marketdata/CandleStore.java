package com.example.demo.marketdata;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CandleStore {
    private final MarketCandleRepository candles;
    private final CandleFetchCoverageRepository coverage;

    public CandleStore(MarketCandleRepository candles, CandleFetchCoverageRepository coverage) {
        this.candles = candles;
        this.coverage = coverage;
    }

    @Transactional
    public List<CandleObservation> saveAndLoad(
            InstrumentResolver.Instrument instrument, CandleTimeframe timeframe,
            Instant from, Instant through, Instant coveredFrom, Instant coveredThrough,
            List<CandleObservation> observations
    ) {
        String exchange = instrument.exchange();
        String token = instrument.token();
        String interval = timeframe.label();
        Map<Instant, MarketCandle> existing = candles
                .findByExchangeAndSymbolTokenAndTimeframeAndCandleTimeBetween(exchange, token, interval, from, through)
                .stream().collect(Collectors.toMap(MarketCandle::getCandleTime, Function.identity()));
        for (CandleObservation observation : observations) {
            MarketCandle candle = existing.computeIfAbsent(observation.time(),
                    time -> new MarketCandle(exchange, token, interval, time));
            candle.update(observation);
        }
        candles.saveAll(existing.values());

        if (!observations.isEmpty()) {
            CandleFetchCoverage range = coverage.findByExchangeAndSymbolTokenAndTimeframe(exchange, token, interval)
                    .orElseGet(() -> new CandleFetchCoverage(exchange, token, interval, coveredFrom, coveredThrough));
            range.extend(coveredFrom, coveredThrough);
            coverage.save(range);
        }
        return existing.values().stream().map(MarketCandle::toObservation)
                .sorted(java.util.Comparator.comparing(CandleObservation::time))
                .toList();
    }
}
