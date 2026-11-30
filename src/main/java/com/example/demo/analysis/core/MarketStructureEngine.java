package com.example.demo.analysis.core;

import com.example.demo.analysis.AnalysisContext;
import com.example.demo.analysis.AnalysisResult;
import com.example.demo.marketdata.CandleObservation;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class MarketStructureEngine extends CandleResearchEngine {
    @Override
    public String getEngineName() {
        return "market-structure";
    }

    @Override
    public AnalysisResult analyze(AnalysisContext context) {
        List<CandleObservation> candles = recent(context, 20);
        if (candles.isEmpty()) {
            return insufficient(context, 20);
        }
        List<CandleObservation> earlier = candles.subList(0, 10);
        List<CandleObservation> later = candles.subList(10, 20);
        BigDecimal oldHigh = high(earlier);
        BigDecimal oldLow = low(earlier);
        BigDecimal newHigh = high(later);
        BigDecimal newLow = low(later);
        int highComparison = newHigh.compareTo(oldHigh);
        int lowComparison = newLow.compareTo(oldLow);
        String signal = highComparison > 0 && lowComparison > 0 ? "HIGHER_RANGE"
                : highComparison < 0 && lowComparison < 0 ? "LOWER_RANGE" : "MIXED_RANGE";
        return result(context, signal, true, List.of(
                "Latest completed candle: " + candles.get(19).time(),
                "Earlier 10-candle high/low: " + oldHigh.toPlainString() + " / " + oldLow.toPlainString(),
                "Recent 10-candle high/low: " + newHigh.toPlainString() + " / " + newLow.toPlainString(),
                "Range comparison is not swing-point or break-of-structure detection"));
    }

    private BigDecimal high(List<CandleObservation> candles) {
        return candles.stream().map(CandleObservation::high).max(BigDecimal::compareTo).orElseThrow();
    }

    private BigDecimal low(List<CandleObservation> candles) {
        return candles.stream().map(CandleObservation::low).min(BigDecimal::compareTo).orElseThrow();
    }
}
