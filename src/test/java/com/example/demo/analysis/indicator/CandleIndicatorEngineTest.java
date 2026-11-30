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

        assertEquals(AnalysisResult.Status.SUCCESS, result.status());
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
        assertEquals(AnalysisResult.Status.SUCCESS, result.status());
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
