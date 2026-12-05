package com.example.demo.analysis.dataquality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.example.demo.analysis.AnalysisContext;
import com.example.demo.analysis.AnalysisResult;
import com.example.demo.marketdata.CandleObservation;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

class HistoricalCandleQualityEngineTest {
    private static final Instant START = Instant.parse("2026-12-01T04:00:00Z");
    private final HistoricalCandleQualityEngine engine = new HistoricalCandleQualityEngine(
            new ManualTradingCalendar(null, null));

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

    @Test
    void checksEveryIntradayTimeframeWithoutAssumingEpochAlignedCandles() {
        int[] minutes = {3, 5, 10, 15, 30, 60};
        String[] timeframes = {"3m", "5m", "10m", "15m", "30m", "1h"};
        for (int i = 0; i < minutes.length; i++) {
            long interval = minutes[i] * 60L;
            AnalysisResult result = engine.analyze(context(timeframes[i], START.plusSeconds(5 * interval),
                    List.of(candle(START.plusSeconds(3 * interval)), candle(START),
                            candle(START.plusSeconds(interval)), candle(START.plusSeconds(5 * interval)))));
            assertEquals("POTENTIAL_GAPS", result.signal());
            assertTrue(result.evidence().contains("Same-date gaps between observed candles: 1"));
            assertTrue(result.evidence().contains(
                    "Potential missing " + timeframes[i] + " intervals between observed candles: 1"));
            assertTrue(result.evidence().contains("Same-date pairs with irregular interval spacing: 0"));
        }
    }

    @Test
    void reportsIrregularSpacingWithoutEstimatingMissingIntervals() {
        AnalysisResult result = engine.analyze(context("15m", START.plusSeconds(3600),
                List.of(candle(START), candle(START.plusSeconds(20 * 60L)))));
        assertEquals("IRREGULAR_SPACING", result.signal());
        assertTrue(result.evidence().contains("Same-date pairs with irregular interval spacing: 1"));
        assertTrue(result.evidence().contains("Potential missing 15m intervals between observed candles: 0"));
    }

    @Test
    void intradayDayBoundaryAndOneCandleDoNotImplyCompleteness() {
        AnalysisResult result = engine.analyze(context("1h", START.plusSeconds(90000),
                List.of(candle(START), candle(START.plusSeconds(86400)))));
        assertEquals("NOT_VERIFIED", result.signal());
        assertTrue(result.evidence().contains("Same-date gaps between observed candles: 0"));
        AnalysisResult single = engine.analyze(context("15m", START.plusSeconds(900), List.of(candle(START))));
        assertTrue(single.evidence().contains("Only one completed candle; no consecutive pair can be inspected"));
    }

    @Test
    void manualCalendarReportsMissingSessionsAndFreshnessWithoutAssumingHolidays() {
        LocalDate first = LocalDate.parse("2026-12-01");
        ManualTradingCalendar.Session open = new ManualTradingCalendar.Session(false,
                LocalTime.of(9, 30), LocalTime.of(10, 0));
        ManualTradingCalendar.Session closed = new ManualTradingCalendar.Session(true, null, null);
        HistoricalCandleQualityEngine configured = new HistoricalCandleQualityEngine(new ManualTradingCalendar(
                "Example test notices", Map.of(first, open, first.plusDays(1), closed, first.plusDays(2), open)));
        Instant firstOpen = Instant.parse("2026-12-01T04:00:00Z");
        AnalysisResult result = configured.analyze(context("15m", Instant.parse("2026-12-03T05:00:00Z"),
                List.of(candle(firstOpen), candle(firstOpen.plusSeconds(900)))));
        assertEquals("SESSION_ANOMALY", result.signal());
        assertTrue(result.evidence().contains("Dates without a configured session or closure: 0"));
        assertTrue(result.evidence().contains("Potential entirely missing elapsed sessions: 1"));
        assertTrue(result.evidence().contains("Latest candle matches expected configured session: false"));
        assertEquals(AnalysisResult.Status.DEGRADED, result.status());
        AnalysisResult unknown = new HistoricalCandleQualityEngine(new ManualTradingCalendar(
                "Example test notices", Map.of(first, open))).analyze(context(
                        "15m", Instant.parse("2026-12-03T05:00:00Z"), List.of(candle(firstOpen))));
        assertTrue(unknown.evidence().contains("Dates without a configured session or closure: 2"));
        assertTrue(unknown.evidence().contains("Latest candle freshness cannot be assessed from the incomplete calendar"));
        assertThrows(IllegalArgumentException.class, () -> new ManualTradingCalendar(null, Map.of(first, open)));
    }

    @Test
    void manualCalendarIdentifiesClosedDaysAndSessionBoundaries() {
        LocalDate date = LocalDate.parse("2026-12-01");
        ManualTradingCalendar.Session open = new ManualTradingCalendar.Session(false,
                LocalTime.of(9, 30), LocalTime.of(10, 0));
        HistoricalCandleQualityEngine configured = new HistoricalCandleQualityEngine(new ManualTradingCalendar(
                "Example test notices", Map.of(date, open)));
        AnalysisResult result = configured.analyze(context("15m", Instant.parse("2026-12-01T05:00:00Z"),
                List.of(candle(Instant.parse("2026-12-01T03:45:00Z")),
                        candle(Instant.parse("2026-12-01T04:15:00Z")))));
        assertEquals("POTENTIAL_GAPS", result.signal());
        assertTrue(result.evidence().contains("Candles outside configured sessions or on closed dates: 1"));
        assertTrue(result.evidence().contains("Latest candle matches expected configured session: true"));
    }

    @Test
    void manualCalendarPropertiesBindDateKeysAndSpecialSessionTimes() {
        MapConfigurationPropertySource source = new MapConfigurationPropertySource(Map.of(
                "trading.calendar.source", "Example test notices",
                "trading.calendar.sessions[2026-12-01].closed", "false",
                "trading.calendar.sessions[2026-12-01].open", "09:30",
                "trading.calendar.sessions[2026-12-01].close", "10:00",
                "trading.calendar.sessions[2026-12-02].closed", "true"));
        ManualTradingCalendar calendar = new Binder(source)
                .bind("trading.calendar", Bindable.of(ManualTradingCalendar.class)).get();
        assertEquals(LocalTime.of(9, 30), calendar.sessions().get(LocalDate.parse("2026-12-01")).open());
        assertTrue(calendar.sessions().get(LocalDate.parse("2026-12-02")).closed());
    }

    private AnalysisContext context(String timeframe, Instant now, List<CandleObservation> candles) {
        return new AnalysisContext("NIFTY", timeframe, now, candles, "AVAILABLE");
    }

    private CandleObservation candle(Instant time) {
        return new CandleObservation(time, BigDecimal.TEN, BigDecimal.TEN,
                BigDecimal.TEN, BigDecimal.TEN, 1);
    }
}
