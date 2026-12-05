package com.example.demo.analysis.indicator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.demo.analysis.AnalysisContext;
import com.example.demo.analysis.AnalysisResult;
import com.example.demo.marketdata.CandleObservation;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class RsiEngineTest {
    private static final Instant START = Instant.parse("2026-12-01T04:00:00Z");
    private final RsiEngine engine = new RsiEngine();

    @Test
    void matchesPublishedWilderExampleWithComparablePrecision() {
        List<String> prices = List.of("54.8", "56.8", "57.85", "59.85", "60.57", "61.1",
                "62.17", "60.6", "62.35", "62.15", "62.35", "61.45", "62.8", "61.37", "62.5", "62.57");
        List<CandleObservation> candles = new ArrayList<>();
        for (int i = 0; i < prices.size(); i++) {
            BigDecimal price = new BigDecimal(prices.get(i));
            candles.add(new CandleObservation(START.plusSeconds(i * 60L), price, price, price, price, 0));
        }
        AnalysisResult result = engine.analyze(context(candles, prices.size() * 60L, "AVAILABLE"));
        assertTrue(result.evidence().contains("RSI(14), Wilder smoothing: 74.3355"));
    }

    @Test
    void calculatesWilderSmoothingAfterSeedAndExcludesIncompleteCandle() {
        List<CandleObservation> candles = new ArrayList<>();
        for (int i = 0; i <= 14; i++) {
            candles.add(candle(i, i % 2 == 0 ? 100 : 101));
        }
        candles.add(candle(15, 101));
        candles.add(candle(16, 200));
        AnalysisResult result = engine.analyze(context(candles, 16 * 60L + 10, "AVAILABLE"));
        assertEquals("INDICATOR_AVAILABLE", result.signal());
        assertEquals(AnalysisResult.Status.DEGRADED, result.status());
        assertTrue(result.evidence().contains("RSI(14), Wilder smoothing: 53.5714"));
        assertTrue(result.evidence().contains("Latest completed candle: " + START.plusSeconds(15 * 60L)));
    }

    @Test
    void reportsAllGainsAllLossesAndFlatPrices() {
        List<CandleObservation> up = new ArrayList<>();
        List<CandleObservation> down = new ArrayList<>();
        List<CandleObservation> flat = new ArrayList<>();
        for (int i = 0; i < 15; i++) {
            up.add(candle(i, 100 + i));
            down.add(candle(i, 100 - i));
            flat.add(candle(i, 100));
        }
        assertTrue(engine.analyze(context(up, 900, "AVAILABLE")).evidence()
                .contains("RSI(14), Wilder smoothing: 100.0000"));
        assertTrue(engine.analyze(context(down, 900, "AVAILABLE")).evidence()
                .contains("RSI(14), Wilder smoothing: 0.0000"));
        assertEquals("UNDEFINED", engine.analyze(context(flat, 900, "AVAILABLE")).signal());
    }

    @Test
    void insufficientRefreshAndDuplicateCandlesAreExplicit() {
        List<CandleObservation> candles = new ArrayList<>();
        for (int i = 0; i < 15; i++) {
            candles.add(candle(i, 100 + i));
        }
        assertEquals("INSUFFICIENT_DATA", engine.analyze(context(candles, 14 * 60L, "AVAILABLE")).signal());
        AnalysisResult emptyRefresh = engine.analyze(context(candles, 900, "REFRESH_EMPTY"));
        assertEquals(AnalysisResult.Status.DEGRADED, emptyRefresh.status());
        assertTrue(emptyRefresh.evidence().contains("Candle refresh status: REFRESH_EMPTY"));
        candles.set(14, candles.get(13));
        assertThrows(IllegalArgumentException.class, () -> engine.analyze(context(candles, 900, "AVAILABLE")));
    }

    @Test
    void dailyCurrentCandleIsExcluded() {
        Instant today = Instant.parse("2026-12-01T04:00:00Z");
        List<CandleObservation> candles = new ArrayList<>();
        for (int i = 15; i >= 0; i--) {
            BigDecimal price = BigDecimal.valueOf(i == 0 ? 200 : 100);
            candles.add(new CandleObservation(today.minusSeconds(i * 86400L), price, price, price, price, 0));
        }
        AnalysisResult result = engine.analyze(new AnalysisContext(
                "NIFTY", "1d", today.plusSeconds(3600), candles, "AVAILABLE"));
        assertEquals("UNDEFINED", result.signal());
        assertTrue(result.evidence().contains("Latest completed candle: " + today.minusSeconds(86400)));
    }

    private AnalysisContext context(List<CandleObservation> candles, long elapsed, String refresh) {
        return new AnalysisContext("NIFTY", "1m", START.plusSeconds(elapsed), candles, refresh);
    }

    private CandleObservation candle(int minute, int close) {
        BigDecimal value = BigDecimal.valueOf(close);
        return new CandleObservation(START.plusSeconds(minute * 60L), value, value, value, value, 0);
    }
}
