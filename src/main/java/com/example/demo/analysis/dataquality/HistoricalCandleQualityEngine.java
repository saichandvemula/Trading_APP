package com.example.demo.analysis.dataquality;

import com.example.demo.analysis.AnalysisContext;
import com.example.demo.analysis.AnalysisEngine;
import com.example.demo.analysis.AnalysisResult;
import com.example.demo.analysis.CompletedCandles;
import com.example.demo.marketdata.CandleObservation;
import com.example.demo.marketdata.CandleTimeframe;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class HistoricalCandleQualityEngine implements AnalysisEngine {
    private static final ZoneId MARKET_ZONE = ZoneId.of("Asia/Kolkata");
    private final ManualTradingCalendar calendar;

    public HistoricalCandleQualityEngine(ManualTradingCalendar calendar) {
        this.calendar = calendar;
    }

    @Override
    public String getEngineName() {
        return "historical-candle-quality";
    }

    @Override
    public AnalysisResult analyze(AnalysisContext context) {
        List<CandleObservation> candles = CompletedCandles.from(context);
        List<String> evidence = new ArrayList<>();
        evidence.add("Completed candles: " + candles.size());
        evidence.add("Candle refresh status: " + context.candleDataStatus());
        if (candles.isEmpty()) {
            evidence.add("No completed candles available for inspection");
            return result(context, "NO_DATA", evidence);
        }
        evidence.add("Latest completed candle: " + candles.get(candles.size() - 1).time());
        CandleTimeframe timeframe = CandleTimeframe.parse(context.timeframe());
        boolean sessionAnomaly = inspectCalendar(context, candles, timeframe, evidence);
        if (timeframe == CandleTimeframe.ONE_DAY) {
            evidence.add("Only configured daily sessions are inspected; completeness is not verified");
            return result(context, sessionAnomaly ? "SESSION_ANOMALY" : "NOT_VERIFIED", evidence);
        }
        long missing = 0;
        int gaps = 0;
        int irregular = 0;
        long intervalSeconds = timeframe.minutes() * 60L;
        if (candles.stream().anyMatch(candle ->
                candle.time().getEpochSecond() % 60 != 0 || candle.time().getNano() != 0)) {
            throw new IllegalArgumentException("Misaligned historical candle timestamp");
        }
        for (int i = 1; i < candles.size(); i++) {
            Instant previous = candles.get(i - 1).time();
            Instant current = candles.get(i).time();
            Duration distance = Duration.between(previous, current);
            if (distance.isZero() || distance.isNegative()) {
                throw new IllegalArgumentException("Duplicate historical candle timestamp");
            }
            if (previous.atZone(MARKET_ZONE).toLocalDate().equals(current.atZone(MARKET_ZONE).toLocalDate())) {
                if (distance.getSeconds() % intervalSeconds != 0) {
                    irregular++;
                } else if (distance.getSeconds() > intervalSeconds) {
                    missing += distance.getSeconds() / intervalSeconds - 1;
                    gaps++;
                }
            }
        }
        if (candles.size() == 1) {
            evidence.add("Only one completed candle; no consecutive pair can be inspected");
        }
        evidence.add("Same-date gaps between observed candles: " + gaps);
        evidence.add("Potential missing " + ("1m".equals(timeframe.label()) ? "minute" : timeframe.label())
                + " intervals between observed candles: " + missing);
        evidence.add("Same-date pairs with irregular interval spacing: " + irregular);
        evidence.add("Irregular spacing is not included in the potential missing interval count");
        evidence.add("Gaps may reflect halts or special sessions; trading status not checked");
        evidence.add("Calendar observations do not verify candle accuracy, corrections or completeness");
        return result(context, gaps > 0 ? "POTENTIAL_GAPS" : irregular > 0 ? "IRREGULAR_SPACING"
                        : sessionAnomaly ? "SESSION_ANOMALY" : "NOT_VERIFIED",
                evidence);
    }

    private boolean inspectCalendar(AnalysisContext context, List<CandleObservation> candles,
                                    CandleTimeframe timeframe, List<String> evidence) {
        LocalDate first = candles.get(0).time().atZone(MARKET_ZONE).toLocalDate();
        LocalDate today = context.requestedAt().atZone(MARKET_ZONE).toLocalDate();
        long days = ChronoUnit.DAYS.between(first, today);
        if (days < 0 || days > 4000 || calendar.sessions().isEmpty()) {
            evidence.add("Manual session calendar unavailable for inspection; candle freshness is not verified");
            return false;
        }
        long missingDates = 0;
        long missingSessions = 0;
        long outsideSession = 0;
        Instant latestExpected = null;
        java.util.Set<LocalDate> observedDates = candles.stream()
                .map(candle -> candle.time().atZone(MARKET_ZONE).toLocalDate())
                .collect(java.util.stream.Collectors.toSet());
        for (LocalDate day = first; !day.isAfter(today); day = day.plusDays(1)) {
            ManualTradingCalendar.Session session = calendar.sessions().get(day);
            if (session == null) {
                missingDates++;
                continue;
            }
            if (session.closed()) {
                continue;
            }
            ZonedDateTime open = day.atTime(session.open()).atZone(MARKET_ZONE);
            ZonedDateTime close = day.atTime(session.close()).atZone(MARKET_ZONE);
            if (!observedDates.contains(day) && !close.toInstant().isAfter(context.requestedAt())) {
                missingSessions++;
            }
            if (timeframe == CandleTimeframe.ONE_DAY) {
                if (day.isBefore(today)) {
                    latestExpected = open.toInstant();
                }
            } else {
                long seconds = timeframe.minutes() * 60L;
                for (ZonedDateTime start = open; start.isBefore(close); start = start.plusSeconds(seconds)) {
                    if (!start.plusSeconds(seconds).toInstant().isAfter(context.requestedAt())) {
                        latestExpected = start.toInstant();
                    }
                }
            }
        }
        for (CandleObservation candle : candles) {
            ZonedDateTime timestamp = candle.time().atZone(MARKET_ZONE);
            ManualTradingCalendar.Session session = calendar.sessions().get(timestamp.toLocalDate());
            LocalTime time = timestamp.toLocalTime();
            if (session != null && (session.closed() || (timeframe != CandleTimeframe.ONE_DAY
                    && (time.isBefore(session.open()) || !time.isBefore(session.close()))))) {
                outsideSession++;
            }
        }
        evidence.add("Manual calendar source: " + calendar.source());
        evidence.add("Dates without a configured session or closure: " + missingDates);
        evidence.add("Potential entirely missing elapsed sessions: " + missingSessions);
        evidence.add("Candles outside configured sessions or on closed dates: " + outsideSession);
        boolean latestMismatch = false;
        if (missingDates != 0 || latestExpected == null) {
            evidence.add("Latest candle freshness cannot be assessed from the incomplete calendar");
        } else if (timeframe == CandleTimeframe.ONE_DAY) {
            LocalDate lastDate = candles.get(candles.size() - 1).time().atZone(MARKET_ZONE).toLocalDate();
            latestMismatch = !lastDate.equals(latestExpected.atZone(MARKET_ZONE).toLocalDate());
            evidence.add("Latest candle date matches expected configured session: "
                    + !latestMismatch);
        } else {
            latestMismatch = !candles.get(candles.size() - 1).time().equals(latestExpected);
            evidence.add("Latest expected nominally completed candle start: " + latestExpected);
            evidence.add("Latest candle matches expected configured session: " + !latestMismatch);
        }
        evidence.add("Manual calendar must be kept current with NSE notices; halts and data corrections are not verified");
        return missingSessions > 0 || outsideSession > 0 || latestMismatch;
    }

    private AnalysisResult result(AnalysisContext context, String signal, List<String> evidence) {
        return new AnalysisResult(context.instrument(), getEngineName(), "1.0", context.timeframe(),
                Instant.now(), signal, 0, List.copyOf(evidence), null, "ANGEL_ONE_HISTORICAL",
                AnalysisResult.Status.DEGRADED, null);
    }
}
