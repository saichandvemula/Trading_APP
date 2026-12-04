package com.example.demo.analysis.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

class MomentumEngineTest {
    private static final Instant START = Instant.parse("2026-12-01T04:00:00Z");
    private final MomentumEngine engine = new MomentumEngine();

    @Test
    void calculatesRateFromLatestElevenCompletedCandlesEvenWhenUnsorted() {
        List<CandleObservation> candles = candles(12, 100, 1);
        Collections.reverse(candles);
        AnalysisResult result = engine.analyze(context(candles, 11 * 60L + 10, "AVAILABLE"));
        assertEquals("PRICE_INCREASED", result.signal());
        assertEquals(AnalysisResult.Status.DEGRADED, result.status());
        assertTrue(result.evidence().contains("Rate of change over 10 observed candle intervals: 10.0000%"));
        assertTrue(result.evidence().contains("Latest completed candle: " + START.plusSeconds(600) + ", close: 110"));
    }

    @Test
    void reportsNegativeAndZeroChangeAndEmptyRefresh() {
        AnalysisResult down = engine.analyze(context(candles(11, 100, -1), 660, "REFRESH_EMPTY"));
        assertEquals("PRICE_DECREASED", down.signal());
        assertTrue(down.evidence().contains("Rate of change over 10 observed candle intervals: -10.0000%"));
        assertTrue(down.evidence().contains("Candle refresh status: REFRESH_EMPTY"));
        assertEquals("PRICE_UNCHANGED", engine.analyze(context(candles(11, 100, 0), 660, "AVAILABLE")).signal());
    }

    @Test
    void handlesInsufficientZeroAndDuplicateInput() {
        assertEquals("INSUFFICIENT_DATA",
                engine.analyze(context(candles(10, 100, 1), 600, "AVAILABLE")).signal());
        AnalysisResult zero = engine.analyze(context(candles(11, 0, 1), 660, "AVAILABLE"));
        assertEquals("UNDEFINED", zero.signal());
        assertEquals(AnalysisResult.Status.DEGRADED, zero.status());
        List<CandleObservation> duplicate = candles(11, 100, 1);
        duplicate.set(10, duplicate.get(9));
        assertThrows(IllegalArgumentException.class, () -> engine.analyze(context(duplicate, 660, "AVAILABLE")));
    }

    @Test
    void supportsDailyCompletedCandlesAndExcludesCurrentDate() {
        Instant today = Instant.parse("2026-12-01T04:00:00Z");
        List<CandleObservation> candles = new ArrayList<>();
        for (int i = 11; i >= 0; i--) {
            int price = i == 0 ? 500 : 100 + (11 - i);
            candles.add(candle(today.minusSeconds(i * 86400L), price));
        }
        AnalysisResult result = engine.analyze(new AnalysisContext(
                "NIFTY", "1d", today.plusSeconds(3600), candles, "AVAILABLE"));
        assertEquals("PRICE_INCREASED", result.signal());
        assertTrue(result.evidence().contains("Rate of change over 10 observed candle intervals: 10.0000%"));
    }

    private AnalysisContext context(List<CandleObservation> candles, long elapsed, String refresh) {
        return new AnalysisContext("NIFTY", "1m", START.plusSeconds(elapsed), candles, refresh);
    }

    private List<CandleObservation> candles(int count, int initial, int step) {
        List<CandleObservation> candles = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            candles.add(candle(START.plusSeconds(i * 60L), initial + i * step));
        }
        return candles;
    }

    private CandleObservation candle(Instant time, int price) {
        BigDecimal value = BigDecimal.valueOf(price);
        return new CandleObservation(time, value, value, value, value, 0);
    }
}
