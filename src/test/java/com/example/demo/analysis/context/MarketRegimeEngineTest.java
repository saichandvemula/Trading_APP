package com.example.demo.analysis.context;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.demo.analysis.AnalysisContext;
import com.example.demo.analysis.AnalysisResult;
import com.example.demo.marketdata.CandleObservation;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class MarketRegimeEngineTest {
    private static final Instant START = Instant.parse("2026-11-30T04:00:00Z");
    private final MarketRegimeEngine engine = new MarketRegimeEngine();

    @Test
    void identifiesUptrendWithAlignedSmAsAndSeparation() {
        AnalysisResult result = engine.analyze(context(prices(50, 100, 1), "AVAILABLE"));
        assertEquals("UPTREND", result.signal());
        assertEquals(AnalysisResult.Status.DEGRADED, result.status());
        assertTrue(result.evidence().stream().anyMatch(line -> line.startsWith("SMA(20):")));
    }

    @Test
    void identifiesDowntrendWithAlignedSmAsAndSeparation() {
        AnalysisResult result = engine.analyze(context(prices(50, 150, -1), "AVAILABLE"));
        assertEquals("DOWNTREND", result.signal());
    }

    @Test
    void reportsRangeWhenTrendThresholdIsNotMet() {
        AnalysisResult result = engine.analyze(context(prices(50, 100, 0), "AVAILABLE"));
        assertEquals("RANGE_BOUND", result.signal());
    }

    @Test
    void requiresFiftyCompletedCandles() {
        AnalysisResult result = engine.analyze(context(prices(49, 100, 1), "AVAILABLE"));
        assertEquals("INSUFFICIENT_DATA", result.signal());
        assertEquals(AnalysisResult.Status.DEGRADED, result.status());
    }

    private AnalysisContext context(List<CandleObservation> candles, String status) {
        return new AnalysisContext("NIFTY", "1m",
                START.plusSeconds(50 * 60L), candles, status);
    }

    private List<CandleObservation> prices(int count, int start, int step) {
        List<CandleObservation> candles = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            long close = start + i * (long) step;
            BigDecimal price = BigDecimal.valueOf(close);
            candles.add(new CandleObservation(
                    START.plusSeconds(i * 60L),
                    price, price.add(BigDecimal.ONE), price.subtract(BigDecimal.ONE),
                    price, 100));
        }
        return candles;
    }
}
