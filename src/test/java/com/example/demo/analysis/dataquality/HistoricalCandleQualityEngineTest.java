package com.example.demo.analysis.dataquality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.demo.analysis.AnalysisContext;
import com.example.demo.analysis.AnalysisResult;
import com.example.demo.marketdata.CandleObservation;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class HistoricalCandleQualityEngineTest {
    private static final Instant START = Instant.parse("2026-12-01T04:00:00Z");
    private final HistoricalCandleQualityEngine engine = new HistoricalCandleQualityEngine();

    @Test
    void reportsSameDateMissingMinutesAndIgnoresIncompleteCandle() {
        AnalysisResult result = engine.analyze(context("1m", START.plusSeconds(5 * 60L + 30),
                List.of(candle(START.plusSeconds(5 * 60L)), candle(START.plusSeconds(3 * 60L)),
                        candle(START), candle(START.plusSeconds(60)))));
        assertEquals("POTENTIAL_GAPS", result.signal());
        assertEquals(AnalysisResult.Status.DEGRADED, result.status());
        assertTrue(result.evidence().contains("Same-date gaps between observed candles: 1"));
        assertTrue(result.evidence().contains("Potential missing minute intervals between observed candles: 1"));
    }

    @Test
    void dayBoundaryIsNotCountedAsGapOrClaimedComplete() {
        AnalysisResult result = engine.analyze(context("1m", START.plusSeconds(86460),
                List.of(candle(START), candle(START.plusSeconds(86400)))));
        assertEquals("NOT_VERIFIED", result.signal());
        assertTrue(result.evidence().contains("Same-date gaps between observed candles: 0"));
        assertEquals(AnalysisResult.Status.DEGRADED, result.status());
    }

    @Test
    void dailyAndEmptyDataAreExplicitlyUnverified() {
        assertEquals("NOT_VERIFIED", engine.analyze(context("1d", START.plusSeconds(86400),
                List.of(candle(START)))).signal());
        assertEquals("NO_DATA", engine.analyze(context("1m", START, List.of())).signal());
    }

    @Test
    void rejectsDuplicateAndMisalignedCompletedTimestamps() {
        CandleObservation first = candle(START);
        assertThrows(IllegalArgumentException.class,
                () -> engine.analyze(context("1m", START.plusSeconds(180), List.of(first, first))));
        assertThrows(IllegalArgumentException.class,
                () -> engine.analyze(context("1m", START.plusSeconds(180), List.of(candle(START.plusSeconds(1))))));
    }

    private AnalysisContext context(String timeframe, Instant now, List<CandleObservation> candles) {
        return new AnalysisContext("NIFTY", timeframe, now, candles, "AVAILABLE");
    }

    private CandleObservation candle(Instant time) {
        return new CandleObservation(time, BigDecimal.TEN, BigDecimal.TEN,
                BigDecimal.TEN, BigDecimal.TEN, 1);
    }
}
