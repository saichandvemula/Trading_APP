package com.example.demo.analysis.core;

import com.example.demo.analysis.AnalysisContext;
import com.example.demo.analysis.AnalysisResult;
import com.example.demo.marketdata.CandleObservation;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class MomentumEngine extends CandleResearchEngine {
    private static final int PERIOD = 10;

    @Override
    public String getEngineName() {
        return "momentum";
    }

    @Override
    public AnalysisResult analyze(AnalysisContext context) {
        List<CandleObservation> candles = recent(context, PERIOD + 1);
        if (candles.isEmpty()) {
            return insufficient(context, PERIOD + 1);
        }
        CandleObservation first = candles.get(0);
        CandleObservation latest = candles.get(PERIOD);
        if (first.close().signum() == 0) {
            return result(context, "UNDEFINED", false, List.of(
                    "Rate of change cannot be calculated from a zero starting close",
                    "Starting candle: " + first.time(),
                    "Latest completed candle: " + latest.time()));
        }
        BigDecimal change = latest.close().subtract(first.close());
        BigDecimal percent = change.multiply(BigDecimal.valueOf(100))
                .divide(first.close(), 4, RoundingMode.HALF_UP);
        String signal = change.signum() > 0 ? "PRICE_INCREASED"
                : change.signum() < 0 ? "PRICE_DECREASED" : "PRICE_UNCHANGED";
        return result(context, signal, false, List.of(
                "Starting completed candle: " + first.time() + ", close: " + first.close().toPlainString(),
                "Latest completed candle: " + latest.time() + ", close: " + latest.close().toPlainString(),
                "Rate of change over 10 observed candle intervals: " + percent.toPlainString() + "%",
                "Intervals may span missing candles or market sessions; this is not a time-normalized return"));
    }
}
