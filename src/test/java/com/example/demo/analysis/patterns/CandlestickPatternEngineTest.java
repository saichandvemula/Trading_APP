package com.example.demo.analysis.patterns;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.demo.analysis.AnalysisContext;
import com.example.demo.analysis.AnalysisResult;
import com.example.demo.marketdata.CandleObservation;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CandlestickPatternEngineTest {
    private static final Instant START = Instant.parse("2026-11-30T04:00:00Z");
    private final CandlestickPatternEngine engine = new CandlestickPatternEngine();

    @ParameterizedTest
    @CsvSource({
            "DOJI,100,105,95,101",
            "HAMMER,100,101,94,101",
            "SHOOTING_STAR,100,106,100,101"
    })
    void identifiesSingleCandleShapes(CandlestickPattern pattern, String open, String high, String low, String close) {
        AnalysisResult result = analyze(List.of(candle(0, "100", "104", "99", "103"),
                candle(1, open, high, low, close)), 120, "AVAILABLE");
        assertEquals(AnalysisResult.Status.DEGRADED, result.status());
        assertTrue(patterns(result).contains(pattern.name()));
    }

    @ParameterizedTest
    @CsvSource({
            "BULLISH_ENGULFING,110,111,99,100,99,112,98,111",
            "BEARISH_ENGULFING,100,111,99,110,111,112,98,99",
            "BULLISH_HARAMI,110,111,99,100,102,109,101,108",
            "BEARISH_HARAMI,100,111,99,110,108,109,101,102"
    })
    void identifiesTwoCandlePatterns(CandlestickPattern pattern, String o1, String h1, String l1, String c1,
                                      String o2, String h2, String l2, String c2) {
        AnalysisResult result = analyze(List.of(candle(1, o2, h2, l2, c2), candle(0, o1, h1, l1, c1)),
                120, "AVAILABLE");
        assertEquals("PATTERNS_DETECTED", result.signal());
        assertEquals(AnalysisResult.Status.DEGRADED, result.status());
        assertTrue(patterns(result).contains(pattern.name()));
    }

    @Test
    void reportsNoPatternForOrdinaryCandles() {
        AnalysisResult result = analyze(List.of(candle(0, "100", "111", "99", "110"),
                candle(1, "110", "121", "109", "120")), 120, "AVAILABLE");
        assertEquals("NO_PATTERN", result.signal());
        assertEquals("Detected patterns: NONE", patterns(result));
    }

    @Test
    void incompleteCandleIsExcludedAndSingleCandleHasPartialCoverage() {
        AnalysisResult result = analyze(List.of(candle(0, "100", "105", "95", "101"),
                candle(1, "100", "101", "94", "101")), 90, "AVAILABLE");
        assertEquals(AnalysisResult.Status.DEGRADED, result.status());
        assertTrue(patterns(result).contains("DOJI"));
        assertFalse(patterns(result).contains("HAMMER"));
        assertTrue(result.evidence().stream().anyMatch(s -> s.contains("not evaluated")));
    }

    @Test
    void gapSuppressesPairPatternsAndDegradesCoverage() {
        AnalysisResult result = analyze(List.of(candle(0, "110", "111", "99", "100"),
                candle(2, "99", "112", "98", "111")), 180, "AVAILABLE");
        assertEquals(AnalysisResult.Status.DEGRADED, result.status());
        assertFalse(patterns(result).contains("BULLISH_ENGULFING"));
    }

    @Test
    void emptyRefreshAndEmptyOrZeroRangeDataAreExplicitlyDegraded() {
        AnalysisResult refresh = analyze(List.of(candle(0, "100", "111", "99", "110"),
                candle(1, "110", "121", "109", "120")), 120, "REFRESH_EMPTY");
        assertEquals(AnalysisResult.Status.DEGRADED, refresh.status());
        assertTrue(refresh.evidence().contains("Candle refresh status: REFRESH_EMPTY"));
        assertEquals("INSUFFICIENT_DATA", analyze(List.of(), 120, "NO_DATA").signal());
        assertEquals("UNCLASSIFIABLE",
                analyze(List.of(candle(0, "100", "100", "100", "100")), 120, "AVAILABLE").signal());
    }

    @Test
    void refusesInvalidAndDuplicateCandles() {
        assertThrows(IllegalArgumentException.class, () -> analyze(
                List.of(candle(0, "100", "101", "99", "102")), 120, "AVAILABLE"));
        CandleObservation candle = candle(0, "100", "105", "95", "101");
        assertThrows(IllegalArgumentException.class, () -> analyze(List.of(candle, candle), 120, "AVAILABLE"));
    }

    @Test
    void dailyCurrentCandleIsExcludedAndWeekendAdjacencyIsNotAssumed() {
        Instant friday = Instant.parse("2026-11-27T03:45:00Z");
        Instant monday = Instant.parse("2026-11-30T03:45:00Z");
        Instant tuesday = Instant.parse("2026-12-01T03:45:00Z");
        AnalysisResult result = engine.analyze(new AnalysisContext("NIFTY", "1d",
                tuesday.plusSeconds(3600), List.of(
                candleAt(friday, "110", "111", "99", "100"),
                candleAt(monday, "99", "112", "98", "111"),
                candleAt(tuesday, "100", "105", "95", "101")), "AVAILABLE"));
        assertEquals(AnalysisResult.Status.DEGRADED, result.status());
        assertTrue(result.evidence().contains("Latest completed candle: " + monday));
        assertFalse(patterns(result).contains("BULLISH_ENGULFING"));
    }

    @Test
    void fifteenMinutePatternRequiresFullDurationAndAdjacentCandles() {
        List<CandleObservation> candles = List.of(candle(0, "110", "111", "99", "100"),
                candle(15, "99", "112", "98", "111"));
        AnalysisResult incomplete = engine.analyze(new AnalysisContext(
                "NIFTY", "15m", START.plusSeconds(29 * 60L), candles, "AVAILABLE"));
        assertEquals(AnalysisResult.Status.DEGRADED, incomplete.status());
        assertFalse(patterns(incomplete).contains("BULLISH_ENGULFING"));
        AnalysisResult complete = engine.analyze(new AnalysisContext(
                "NIFTY", "15m", START.plusSeconds(30 * 60L), candles, "AVAILABLE"));
        assertEquals(AnalysisResult.Status.DEGRADED, complete.status());
        assertTrue(patterns(complete).contains("BULLISH_ENGULFING"));
    }

    private AnalysisResult analyze(List<CandleObservation> candles, long elapsedSeconds, String status) {
        return engine.analyze(new AnalysisContext("NIFTY", "1m", START.plusSeconds(elapsedSeconds), candles, status));
    }

    private String patterns(AnalysisResult result) {
        return result.evidence().stream().filter(s -> s.startsWith("Detected patterns:")).findFirst().orElseThrow();
    }

    private CandleObservation candle(int minute, String open, String high, String low, String close) {
        return candleAt(START.plusSeconds(minute * 60L), open, high, low, close);
    }

    private CandleObservation candleAt(Instant time, String open, String high, String low, String close) {
        return new CandleObservation(time, new BigDecimal(open), new BigDecimal(high),
                new BigDecimal(low), new BigDecimal(close), 0);
    }
}
