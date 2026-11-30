package com.example.demo.analysis.core;

import com.example.demo.analysis.AnalysisContext;
import com.example.demo.analysis.AnalysisResult;
import com.example.demo.marketdata.CandleObservation;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class SupportResistanceEngine extends CandleResearchEngine {
    @Override
    public String getEngineName() {
        return "support-resistance";
    }

    @Override
    public AnalysisResult analyze(AnalysisContext context) {
        List<CandleObservation> candles = recent(context, 21);
        if (candles.isEmpty()) {
            return insufficient(context, 21);
        }
        List<CandleObservation> previous = candles.subList(0, 20);
        BigDecimal low = previous.stream().map(CandleObservation::low).min(BigDecimal::compareTo).orElseThrow();
        BigDecimal high = previous.stream().map(CandleObservation::high).max(BigDecimal::compareTo).orElseThrow();
        CandleObservation latest = candles.get(20);
        String signal = latest.close().compareTo(high) > 0 ? "CLOSE_ABOVE_RANGE"
                : latest.close().compareTo(low) < 0 ? "CLOSE_BELOW_RANGE" : "CLOSE_INSIDE_RANGE";
        return result(context, signal, true, List.of(
                "Latest completed candle: " + latest.time(),
                "Latest close: " + latest.close().toPlainString(),
                "Prior 20-candle low (candidate support): " + low.toPlainString(),
                "Prior 20-candle high (candidate resistance): " + high.toPlainString(),
                "Extremes are descriptive candidates, not validated support or resistance"));
    }
}
