package com.example.demo.analysis.indicator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.demo.analysis.AnalysisContext;
import com.example.demo.analysis.AnalysisResult;
import com.example.demo.marketdata.CandleObservation;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class CandleIndicatorEngineTest {
    private final CandleIndicatorEngine engine = new CandleIndicatorEngine();

    @Test
    void calculatesAveragesFromMostRecentCompletedCandlesRegardlessOfInputOrder() {
        Instant start = Instant.parse("2026-11-30T04:00:00Z");
        List<CandleObservation> candles = minuteCandles(start, 51);
        Collections.reverse(candles);
        AnalysisResult result = engine.analyze(new AnalysisContext(
                "NIFTY", "1m", start.plusSeconds(50 * 60L + 30), candles, "AVAILABLE"));

        assertEquals(AnalysisResult.Status.DEGRADED, result.status());
        assertEquals("INDICATORS_AVAILABLE", result.signal());
        assertTrue(result.evidence().contains("SMA(20): 40.5000"));
        assertTrue(result.evidence().contains("SMA(50): 25.5000"));
        assertTrue(result.evidence().contains("Latest close: 50"));
        assertEquals(0, result.confidence());
        assertNull(result.validUntil());
    }

    @Test
    void reportsInsufficientCompletedCandlesAndExcludesCurrentMinute() {
        Instant start = Instant.parse("2026-11-30T04:00:00Z");
        AnalysisResult result = engine.analyze(new AnalysisContext(
                "NIFTY", "1m", start.plusSeconds(49 * 60L + 30),
                minuteCandles(start, 50), "AVAILABLE"));
        assertEquals(AnalysisResult.Status.DEGRADED, result.status());
        assertEquals("INSUFFICIENT_DATA", result.signal());
        assertTrue(result.evidence().get(0).contains("found 49"));
    }

    @Test
    void excludesCurrentDailyCandleAndIncludesPriorDates() {
        Instant today = Instant.parse("2026-11-30T04:00:00Z");
        List<CandleObservation> candles = new ArrayList<>();
        for (int i = 50; i >= 0; i--) {
            candles.add(candle(today.minusSeconds(i * 86400L), 51 - i));
        }
        AnalysisResult result = engine.analyze(new AnalysisContext(
                "NIFTY", "1d", today.plusSeconds(3600), candles, "AVAILABLE"));
        assertEquals(AnalysisResult.Status.DEGRADED, result.status());
        assertTrue(result.evidence().contains("Latest close: 50"));
        assertTrue(result.evidence().contains("SMA(50): 25.5000"));
    }

    @Test
    void marksEmptyRefreshAsDegradedEvenWhenValuesCanBeCalculated() {
        Instant start = Instant.parse("2026-11-30T04:00:00Z");
        AnalysisResult result = engine.analyze(new AnalysisContext(
                "NIFTY", "1m", start.plusSeconds(50 * 60L),
                minuteCandles(start, 50), "REFRESH_EMPTY"));
        assertEquals(AnalysisResult.Status.DEGRADED, result.status());
        assertTrue(result.evidence().contains("Candle refresh status: REFRESH_EMPTY"));
    }

    @Test
    void rejectsDuplicateTimestamps() {
        Instant start = Instant.parse("2026-11-30T04:00:00Z");
        List<CandleObservation> candles = minuteCandles(start, 50);
        candles.add(candles.get(0));
        assertThrows(IllegalArgumentException.class, () -> engine.analyze(new AnalysisContext(
                "NIFTY", "1m", start.plusSeconds(3600), candles, "AVAILABLE")));
    }

    @Test
    void emaUsesSmaSeedAndSmoothingExcludesIncompleteCandle() {
        Instant start = Instant.parse("2026-11-30T04:00:00Z");
        List<CandleObservation> candles = minuteCandles(start, 22);
        Collections.reverse(candles);
        EmaEngine ema = new EmaEngine();
        AnalysisResult seeded = ema.analyze(new AnalysisContext(
                "NIFTY", "1m", start.plusSeconds(20 * 60L), candles, "AVAILABLE"));
        assertTrue(seeded.evidence().contains("EMA(20): 10.5000"));
        AnalysisResult smoothed = ema.analyze(new AnalysisContext(
                "NIFTY", "1m", start.plusSeconds(21 * 60L + 10), candles, "AVAILABLE"));
        assertEquals("INDICATOR_AVAILABLE", smoothed.signal());
        assertEquals(AnalysisResult.Status.DEGRADED, smoothed.status());
        assertTrue(smoothed.evidence().contains("EMA(20): 11.5000"));
        assertTrue(smoothed.evidence().contains("Latest completed candle: " + start.plusSeconds(20 * 60L)));
    }

    @Test
    void emaHandlesInsufficientRefreshAndDuplicateCandles() {
        Instant start = Instant.parse("2026-11-30T04:00:00Z");
        List<CandleObservation> candles = minuteCandles(start, 20);
        EmaEngine ema = new EmaEngine();
        assertEquals("INSUFFICIENT_DATA", ema.analyze(new AnalysisContext(
                "NIFTY", "1m", start.plusSeconds(19 * 60L), candles, "AVAILABLE")).signal());
        AnalysisResult refresh = ema.analyze(new AnalysisContext(
                "NIFTY", "1m", start.plusSeconds(20 * 60L), candles, "REFRESH_EMPTY"));
        assertEquals(AnalysisResult.Status.DEGRADED, refresh.status());
        assertTrue(refresh.evidence().contains("Candle refresh status: REFRESH_EMPTY"));
        candles.set(19, candles.get(18));
        assertThrows(IllegalArgumentException.class, () -> ema.analyze(new AnalysisContext(
                "NIFTY", "1m", start.plusSeconds(20 * 60L), candles, "AVAILABLE")));
    }

    @Test
    void emaExcludesCurrentDailyCandle() {
        Instant today = Instant.parse("2026-11-30T04:00:00Z");
        List<CandleObservation> candles = new ArrayList<>();
        for (int i = 20; i >= 0; i--) {
            candles.add(candle(today.minusSeconds(i * 86400L), i == 0 ? 500 : 100));
        }
        AnalysisResult result = new EmaEngine().analyze(new AnalysisContext(
                "NIFTY", "1d", today.plusSeconds(3600), candles, "AVAILABLE"));
        assertTrue(result.evidence().contains("EMA(20): 100.0000"));
        assertTrue(result.evidence().contains("Latest completed candle: " + today.minusSeconds(86400)));
    }

    @Test
    void macdCalculatesSeedAndSmoothedValuesAndExcludesIncompleteCandle() {
        Instant start = Instant.parse("2026-11-30T04:00:00Z");
        List<CandleObservation> candles = minuteCandles(start, 35);
        candles.set(34, candle(start.plusSeconds(34 * 60L), 100));
        Collections.reverse(candles);
        MacdEngine macd = new MacdEngine();
        AnalysisResult seeded = macd.analyze(new AnalysisContext(
                "NIFTY", "1m", start.plusSeconds(34 * 60L), candles, "AVAILABLE"));
        assertTrue(seeded.evidence().contains("MACD(12,26): 7.0000"));
        assertTrue(seeded.evidence().contains("Signal EMA(9): 7.0000"));
        assertTrue(seeded.evidence().contains("MACD histogram: 0.0000"));
        AnalysisResult smoothed = macd.analyze(new AnalysisContext(
                "NIFTY", "1m", start.plusSeconds(35 * 60L), candles, "AVAILABLE"));
        assertEquals("INDICATOR_AVAILABLE", smoothed.signal());
        assertEquals(AnalysisResult.Status.DEGRADED, smoothed.status());
        assertTrue(smoothed.evidence().contains("MACD(12,26): 12.1852"));
        assertTrue(smoothed.evidence().contains("Signal EMA(9): 8.0370"));
        assertTrue(smoothed.evidence().contains("MACD histogram: 4.1481"));
    }

    @Test
    void macdReportsInsufficientDataAndRejectsDuplicateCandles() {
        Instant start = Instant.parse("2026-11-30T04:00:00Z");
        List<CandleObservation> candles = minuteCandles(start, 34);
        MacdEngine macd = new MacdEngine();
        AnalysisResult insufficient = macd.analyze(new AnalysisContext(
                "NIFTY", "1m", start.plusSeconds(33 * 60L), candles, "REFRESH_EMPTY"));
        assertEquals("INSUFFICIENT_DATA", insufficient.signal());
        assertTrue(insufficient.evidence().contains("Candle refresh status: REFRESH_EMPTY"));
        candles.set(33, candles.get(32));
        assertThrows(IllegalArgumentException.class, () -> macd.analyze(new AnalysisContext(
                "NIFTY", "1m", start.plusSeconds(34 * 60L), candles, "AVAILABLE")));
    }

    @Test
    void macdHandlesSelectedIntradayTimeframesAndEmptyRefresh() {
        Instant start = Instant.parse("2026-11-30T04:00:00Z");
        for (int minutes : List.of(15, 60)) {
            List<CandleObservation> candles = new ArrayList<>();
            for (int i = 0; i < 35; i++) {
                candles.add(candle(start.plusSeconds(i * minutes * 60L), 100 - i));
            }
            String timeframe = minutes == 15 ? "15m" : "1h";
            AnalysisResult result = new MacdEngine().analyze(new AnalysisContext(
                    "NIFTY", timeframe, start.plusSeconds(34 * minutes * 60L), candles, "REFRESH_EMPTY"));
            assertEquals(AnalysisResult.Status.DEGRADED, result.status());
            assertTrue(result.evidence().contains("Candle refresh status: REFRESH_EMPTY"));
            assertTrue(result.evidence().contains("MACD(12,26): -7.0000"));
            assertTrue(result.evidence().contains("Signal EMA(9): -7.0000"));
            assertTrue(result.evidence().contains("Latest completed candle: "
                    + start.plusSeconds(33 * minutes * 60L)));
        }
    }

    @Test
    void crossoverReportsBothDirectionsOnlyOnCompletedCandles() {
        Instant start = Instant.parse("2026-11-30T04:00:00Z");
        List<CandleObservation> candles = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            candles.add(candle(start.plusSeconds(i * 60L), 100));
        }
        candles.add(candle(start.plusSeconds(50 * 60L), 200));
        EmaCrossoverEngine crossover = new EmaCrossoverEngine();
        assertEquals("INSUFFICIENT_DATA", crossover.analyze(new AnalysisContext(
                "NIFTY", "1m", start.plusSeconds(50 * 60L), candles, "AVAILABLE")).signal());
        AnalysisResult up = crossover.analyze(new AnalysisContext(
                "NIFTY", "1m", start.plusSeconds(51 * 60L), candles, "AVAILABLE"));
        assertEquals("CROSS_UP", up.signal());
        assertEquals(AnalysisResult.Status.DEGRADED, up.status());
        candles.set(50, candle(start.plusSeconds(50 * 60L), 50));
        assertEquals("CROSS_DOWN", crossover.analyze(new AnalysisContext(
                "NIFTY", "1m", start.plusSeconds(51 * 60L), candles, "AVAILABLE")).signal());
        candles.set(50, candle(start.plusSeconds(50 * 60L), 100));
        assertEquals("NO_CROSS", crossover.analyze(new AnalysisContext(
                "NIFTY", "1m", start.plusSeconds(51 * 60L), candles, "AVAILABLE")).signal());
        candles.set(50, candles.get(49));
        assertThrows(IllegalArgumentException.class, () -> crossover.analyze(new AnalysisContext(
                "NIFTY", "1m", start.plusSeconds(51 * 60L), candles, "AVAILABLE")));
    }

    @Test
    void crossoverDoesNotInferCrossFromNonAdjacentCandles() {
        Instant start = Instant.parse("2026-11-30T04:00:00Z");
        List<CandleObservation> candles = minuteCandles(start, 50);
        candles.add(candle(start.plusSeconds(55 * 60L), 200));
        AnalysisResult result = new EmaCrossoverEngine().analyze(new AnalysisContext(
                "NIFTY", "1m", start.plusSeconds(56 * 60L), candles, "AVAILABLE"));
        assertEquals("PAIR_NOT_VERIFIED", result.signal());
        assertEquals(AnalysisResult.Status.DEGRADED, result.status());
    }

    private List<CandleObservation> minuteCandles(Instant start, int count) {
        List<CandleObservation> candles = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            candles.add(candle(start.plusSeconds(i * 60L), i + 1));
        }
        return candles;
    }

    private CandleObservation candle(Instant time, int price) {
        BigDecimal value = BigDecimal.valueOf(price);
        return new CandleObservation(time, value, value, value, value, 0);
    }
}
