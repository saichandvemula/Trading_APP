package com.example.demo.analysis.core;

import com.example.demo.analysis.AnalysisContext;
import com.example.demo.analysis.AnalysisResult;
import com.example.demo.marketdata.CandleObservation;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class TrendEngine extends CandleResearchEngine {
    @Override
    public String getEngineName() {
        return "trend";
    }

    @Override
    public AnalysisResult analyze(AnalysisContext context) {
        List<CandleObservation> candles = recent(context, 20);
        if (candles.isEmpty()) {
            return insufficient(context, 20);
        }
        BigDecimal sum5 = sum(candles.subList(15, 20));
        BigDecimal sum20 = sum(candles);
        int comparison = sum5.multiply(BigDecimal.valueOf(4)).compareTo(sum20);
        String signal = comparison > 0 ? "SHORT_ABOVE_LONG" : comparison < 0 ? "SHORT_BELOW_LONG" : "EQUAL";
        return result(context, signal, true, List.of(
                "Latest completed candle: " + candles.get(19).time(),
                "SMA(5): " + sum5.divide(BigDecimal.valueOf(5), 4, RoundingMode.HALF_UP),
                "SMA(20): " + sum20.divide(BigDecimal.valueOf(20), 4, RoundingMode.HALF_UP),
                "SMA position describes the selected window; it does not establish trend strength"));
    }

    private BigDecimal sum(List<CandleObservation> candles) {
        return candles.stream().map(CandleObservation::close).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
