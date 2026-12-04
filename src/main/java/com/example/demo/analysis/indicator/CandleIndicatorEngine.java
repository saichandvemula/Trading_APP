package com.example.demo.analysis.indicator;

import com.example.demo.analysis.AnalysisContext;
import com.example.demo.analysis.AnalysisEngine;
import com.example.demo.analysis.AnalysisResult;
import com.example.demo.analysis.CompletedCandles;
import com.example.demo.marketdata.CandleObservation;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class CandleIndicatorEngine implements AnalysisEngine {

    private static final String NAME = "candle-indicators";
    private static final int SHORT_PERIOD = 20;
    private static final int LONG_PERIOD = 50;

    @Override
    public String getEngineName() {
        return NAME;
    }

    @Override
    public AnalysisResult analyze(AnalysisContext context) {
        List<CandleObservation> ordered = context.candles().stream()
                .sorted(Comparator.comparing(CandleObservation::time))
                .toList();
        for (int i = 0; i < ordered.size(); i++) {
            CandleObservation candle = ordered.get(i);
            if (candle.close() == null || candle.close().signum() < 0
                    || (i > 0 && candle.time().equals(ordered.get(i - 1).time()))) {
                throw new IllegalArgumentException("Invalid or duplicate candle data");
            }
        }

        List<CandleObservation> completed = CompletedCandles.from(context);
        if (completed.size() < LONG_PERIOD) {
            return result(context, "INSUFFICIENT_DATA", AnalysisResult.Status.DEGRADED, List.of(
                    "At least 50 completed candles are required; found " + completed.size(),
                    "Current daily candle and incomplete intraday candles are excluded"));
        }

        CandleObservation latest = completed.get(completed.size() - 1);
        boolean refreshAvailable = "AVAILABLE".equals(context.candleDataStatus());
        return result(context, "INDICATORS_AVAILABLE",
                refreshAvailable ? AnalysisResult.Status.SUCCESS : AnalysisResult.Status.DEGRADED,
                List.of(
                        "Latest completed candle: " + latest.time(),
                        "Latest close: " + latest.close().toPlainString(),
                        "SMA(20): " + sma(completed, SHORT_PERIOD).toPlainString(),
                        "SMA(50): " + sma(completed, LONG_PERIOD).toPlainString(),
                        "Candle refresh status: " + context.candleDataStatus(),
                        "Candle gaps and historical corrections have not been verified",
                        "Indicators are descriptive and are not trading recommendations"));
    }

    private BigDecimal sma(List<CandleObservation> candles, int period) {
        BigDecimal sum = candles.subList(candles.size() - period, candles.size()).stream()
                .map(CandleObservation::close)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return sum.divide(BigDecimal.valueOf(period), 4, RoundingMode.HALF_UP);
    }

    private AnalysisResult result(
            AnalysisContext context, String signal, AnalysisResult.Status status, List<String> evidence
    ) {
        return new AnalysisResult(
                context.instrument(), NAME, "1.0", context.timeframe(), Instant.now(), signal, 0,
                evidence, null, "ANGEL_ONE_HISTORICAL", status, null);
    }
}
