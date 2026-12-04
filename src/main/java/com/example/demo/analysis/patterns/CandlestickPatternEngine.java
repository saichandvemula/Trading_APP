package com.example.demo.analysis.patterns;

import com.example.demo.analysis.AnalysisContext;
import com.example.demo.analysis.AnalysisEngine;
import com.example.demo.analysis.AnalysisResult;
import com.example.demo.analysis.CompletedCandles;
import com.example.demo.marketdata.CandleObservation;
import com.example.demo.marketdata.CandleTimeframe;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class CandlestickPatternEngine implements AnalysisEngine {
    private static final String NAME = "candlestick-patterns";
    private static final BigDecimal TENTH = new BigDecimal("0.1");
    private static final BigDecimal THIRD = new BigDecimal("0.3");
    private static final BigDecimal TWO = new BigDecimal("2");
    private static final ZoneId MARKET_ZONE = ZoneId.of("Asia/Kolkata");

    @Override
    public String getEngineName() {
        return NAME;
    }

    @Override
    public AnalysisResult analyze(AnalysisContext context) {
        List<CandleObservation> candles = CompletedCandles.from(context);
        if (candles.isEmpty()) {
            return result(context, "INSUFFICIENT_DATA", AnalysisResult.Status.DEGRADED,
                    List.of("No completed candles available"));
        }
        CandleObservation latest = candles.get(candles.size() - 1);
        validate(latest);
        List<String> evidence = new ArrayList<>();
        evidence.add("Latest completed candle: " + latest.time());
        evidence.add("Candle refresh status: " + context.candleDataStatus());
        if (latest.high().compareTo(latest.low()) == 0) {
            evidence.add("Zero-range candle cannot be classified");
            return result(context, "UNCLASSIFIABLE", AnalysisResult.Status.DEGRADED, evidence);
        }

        List<CandlestickPattern> patterns = new ArrayList<>();
        detectSingle(latest, patterns);
        boolean pairAvailable = false;
        if (candles.size() >= 2) {
            CandleObservation previous = candles.get(candles.size() - 2);
            validate(previous);
            if (previous.time().equals(latest.time())) {
                throw new IllegalArgumentException("Duplicate candle timestamp");
            }
            if (consecutive(previous, latest, context.timeframe())) {
                pairAvailable = true;
                detectPair(previous, latest, patterns);
            }
        }
        evidence.add("Detected patterns: " + (patterns.isEmpty() ? "NONE" : patterns.toString()));
        if (!pairAvailable) {
            evidence.add("Two-candle patterns not evaluated: prior candle missing or not adjacent");
        }
        evidence.add("Candle gaps, market trend and historical corrections have not been verified");
        evidence.add("Patterns describe candle shapes, not predictions or trading recommendations");
        AnalysisResult.Status status = pairAvailable && "AVAILABLE".equals(context.candleDataStatus())
                ? AnalysisResult.Status.SUCCESS : AnalysisResult.Status.DEGRADED;
        return result(context, patterns.isEmpty() ? "NO_PATTERN" : "PATTERNS_DETECTED", status, evidence);
    }

    private void detectSingle(CandleObservation candle, List<CandlestickPattern> patterns) {
        BigDecimal body = candle.close().subtract(candle.open()).abs();
        BigDecimal range = candle.high().subtract(candle.low());
        BigDecimal upper = candle.high().subtract(candle.open().max(candle.close()));
        BigDecimal lower = candle.open().min(candle.close()).subtract(candle.low());
        if (body.compareTo(range.multiply(TENTH)) <= 0) {
            patterns.add(CandlestickPattern.DOJI);
        }
        if (body.signum() > 0 && body.compareTo(range.multiply(THIRD)) <= 0) {
            if (lower.compareTo(body.multiply(TWO)) >= 0 && upper.compareTo(body) <= 0) {
                patterns.add(CandlestickPattern.HAMMER);
            }
            if (upper.compareTo(body.multiply(TWO)) >= 0 && lower.compareTo(body) <= 0) {
                patterns.add(CandlestickPattern.SHOOTING_STAR);
            }
        }
    }

    private void detectPair(CandleObservation previous, CandleObservation latest, List<CandlestickPattern> patterns) {
        int previousDirection = previous.close().compareTo(previous.open());
        int latestDirection = latest.close().compareTo(latest.open());
        if (previousDirection < 0 && latestDirection > 0) {
            if (latest.open().compareTo(previous.close()) <= 0
                    && latest.close().compareTo(previous.open()) >= 0) {
                patterns.add(CandlestickPattern.BULLISH_ENGULFING);
            }
            if (latest.open().compareTo(previous.close()) > 0
                    && latest.close().compareTo(previous.open()) < 0) {
                patterns.add(CandlestickPattern.BULLISH_HARAMI);
            }
        } else if (previousDirection > 0 && latestDirection < 0) {
            if (latest.open().compareTo(previous.close()) >= 0
                    && latest.close().compareTo(previous.open()) <= 0) {
                patterns.add(CandlestickPattern.BEARISH_ENGULFING);
            }
            if (latest.open().compareTo(previous.close()) < 0
                    && latest.close().compareTo(previous.open()) > 0) {
                patterns.add(CandlestickPattern.BEARISH_HARAMI);
            }
        }
    }

    private boolean consecutive(CandleObservation previous, CandleObservation latest, String timeframe) {
        CandleTimeframe selected = CandleTimeframe.parse(timeframe);
        if (selected == CandleTimeframe.ONE_DAY) {
            return previous.time().atZone(MARKET_ZONE).toLocalDate().plusDays(1)
                    .equals(latest.time().atZone(MARKET_ZONE).toLocalDate());
        }
        return previous.time().atZone(MARKET_ZONE).toLocalDate()
                .equals(latest.time().atZone(MARKET_ZONE).toLocalDate())
                && Duration.between(previous.time(), latest.time()).equals(Duration.ofMinutes(selected.minutes()));
    }

    private void validate(CandleObservation candle) {
        if (candle.time() == null || candle.open() == null || candle.high() == null
                || candle.low() == null || candle.close() == null || candle.low().signum() < 0
                || candle.high().compareTo(candle.low()) < 0
                || candle.open().compareTo(candle.low()) < 0 || candle.open().compareTo(candle.high()) > 0
                || candle.close().compareTo(candle.low()) < 0 || candle.close().compareTo(candle.high()) > 0) {
            throw new IllegalArgumentException("Invalid candle OHLC values");
        }
    }

    private AnalysisResult result(
            AnalysisContext context, String signal, AnalysisResult.Status status, List<String> evidence
    ) {
        return new AnalysisResult(context.instrument(), NAME, "1.0", context.timeframe(), Instant.now(),
                signal, 0, List.copyOf(evidence), null, "ANGEL_ONE_HISTORICAL", status, null);
    }
}
