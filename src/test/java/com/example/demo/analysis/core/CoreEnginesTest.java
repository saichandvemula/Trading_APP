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

class CoreEnginesTest {
    private static final Instant START = Instant.parse("2026-11-30T04:00:00Z");
    private final VolumeEngine volume = new VolumeEngine();
    private final TrendEngine trend = new TrendEngine();
    private final MarketStructureEngine structure = new MarketStructureEngine();
    private final SupportResistanceEngine levels = new SupportResistanceEngine();

    @Test
    void volumeUsesTwentyPriorCandlesAndExcludesIncompleteCandle() {
        List<CandleObservation> candles = candles(22, 100, 0, 100);
        candles.set(20, candle(20, 100, 200));
        candles.set(21, candle(21, 100, 900));
        Collections.reverse(candles);
        AnalysisResult result = volume.analyze(context(candles, 21 * 60L + 30, "AVAILABLE"));
        assertEquals(AnalysisResult.Status.DEGRADED, result.status());
        assertTrue(result.evidence().contains("Prior 20-candle average volume: 100.0000"));
        assertTrue(result.evidence().contains("Latest/prior average volume ratio: 2.0000"));
    }

    @Test
    void zeroVolumeIsNotReportedAsActualLiquidity() {
        List<CandleObservation> candles = candles(21, 100, 0, 100);
        candles.set(5, candle(5, 100, 0));
        AnalysisResult result = volume.analyze(context(candles, 21 * 60L, "AVAILABLE"));
        assertEquals("VOLUME_UNAVAILABLE", result.signal());
        assertEquals(AnalysisResult.Status.DEGRADED, result.status());
    }

    @Test
    void trendClassifiesBothDirectionsAndFlat() {
        assertEquals("SHORT_ABOVE_LONG", trend.analyze(context(candles(20, 100, 1, 100), 1200, "AVAILABLE")).signal());
        assertEquals("SHORT_BELOW_LONG", trend.analyze(context(candles(20, 120, -1, 100), 1200, "AVAILABLE")).signal());
        AnalysisResult flat = trend.analyze(context(candles(20, 100, 0, 100), 1200, "AVAILABLE"));
        assertEquals("EQUAL", flat.signal());
        assertTrue(flat.evidence().contains("SMA(5): 100.0000"));
        assertTrue(flat.evidence().contains("SMA(20): 100.0000"));
    }

    @Test
    void structureComparesTwoWindowsIncludingMixed() {
        assertEquals("HIGHER_RANGE", structure.analyze(context(candles(20, 100, 1, 100), 1200, "AVAILABLE")).signal());
        assertEquals("LOWER_RANGE", structure.analyze(context(candles(20, 120, -1, 100), 1200, "AVAILABLE")).signal());
        assertEquals("MIXED_RANGE", structure.analyze(context(candles(20, 100, 0, 100), 1200, "AVAILABLE")).signal());
    }

    @Test
    void supportResistanceExcludesLatestCandleFromReference() {
        List<CandleObservation> candles = candles(21, 100, 0, 100);
        candles.set(20, candle(20, 103, 100));
        AnalysisResult result = levels.analyze(context(candles, 1260, "AVAILABLE"));
        assertEquals("CLOSE_ABOVE_RANGE", result.signal());
        assertTrue(result.evidence().contains("Prior 20-candle high (candidate resistance): 101"));
        candles.set(20, candle(20, 97, 100));
        assertEquals("CLOSE_BELOW_RANGE", levels.analyze(context(candles, 1260, "AVAILABLE")).signal());
        candles.set(20, candle(20, 101, 100));
        assertEquals("CLOSE_INSIDE_RANGE", levels.analyze(context(candles, 1260, "AVAILABLE")).signal());
    }

    @Test
    void insufficientRefreshAndDuplicateDataAreReported() {
        List<CandleObservation> shortWindow = candles(19, 100, 0, 100);
        for (CandleResearchEngine engine : List.of(volume, trend, structure, levels)) {
            AnalysisResult result = engine.analyze(context(shortWindow, 1200, "AVAILABLE"));
            assertEquals("INSUFFICIENT_DATA", result.signal());
            assertEquals(AnalysisResult.Status.DEGRADED, result.status());
        }
        AnalysisResult stale = trend.analyze(context(candles(20, 100, 1, 100), 1200, "REFRESH_EMPTY"));
        assertEquals(AnalysisResult.Status.DEGRADED, stale.status());
        List<CandleObservation> duplicate = candles(20, 100, 1, 100);
        duplicate.set(19, duplicate.get(18));
        assertThrows(IllegalArgumentException.class, () -> trend.analyze(context(duplicate, 1200, "AVAILABLE")));
    }

    @Test
    void dailyCurrentCandleDoesNotChangeTrend() {
        Instant today = Instant.parse("2026-12-01T04:00:00Z");
        List<CandleObservation> daily = new ArrayList<>();
        for (int i = 20; i >= 0; i--) {
            Instant time = today.minusSeconds(i * 86400L);
            int price = i == 0 ? 500 : 100;
            daily.add(new CandleObservation(time, bd(price), bd(price + 1), bd(price - 1), bd(price), 100));
        }
        AnalysisResult result = trend.analyze(new AnalysisContext("NIFTY", "1d", today.plusSeconds(60), daily, "AVAILABLE"));
        assertEquals("EQUAL", result.signal());
        assertTrue(result.evidence().contains("Latest completed candle: " + today.minusSeconds(86400)));
    }

    private AnalysisContext context(List<CandleObservation> candles, long elapsed, String status) {
        return new AnalysisContext("NIFTY", "1m", START.plusSeconds(elapsed), candles, status);
    }

    private List<CandleObservation> candles(int count, int start, int step, long volume) {
        List<CandleObservation> candles = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            candles.add(candle(i, start + i * step, volume));
        }
        return candles;
    }

    private CandleObservation candle(int minute, int close, long volume) {
        return new CandleObservation(START.plusSeconds(minute * 60L),
                bd(close), bd(close + 1), bd(close - 1), bd(close), volume);
    }

    private BigDecimal bd(int value) {
        return BigDecimal.valueOf(value);
    }
}
