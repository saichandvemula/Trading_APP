package com.example.demo.analysis.core;

import com.example.demo.analysis.AnalysisContext;
import com.example.demo.analysis.AnalysisResult;
import com.example.demo.marketdata.CandleObservation;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class VolumeEngine extends CandleResearchEngine {
    @Override
    public String getEngineName() {
        return "volume";
    }

    @Override
    public AnalysisResult analyze(AnalysisContext context) {
        List<CandleObservation> candles = recent(context, 21);
        if (candles.isEmpty()) {
            return insufficient(context, 21);
        }
        if (candles.stream().anyMatch(candle -> candle.volume() == 0)) {
            return result(context, "VOLUME_UNAVAILABLE", false,
                    List.of("A zero-volume candle is present; volume may be unavailable for this instrument"));
        }
        BigDecimal sum = candles.subList(0, 20).stream()
                .map(candle -> BigDecimal.valueOf(candle.volume())).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal latest = BigDecimal.valueOf(candles.get(20).volume());
        BigDecimal average = sum.divide(BigDecimal.valueOf(20), 4, RoundingMode.HALF_UP);
        BigDecimal ratio = latest.multiply(BigDecimal.valueOf(20)).divide(sum, 4, RoundingMode.HALF_UP);
        return result(context, "VOLUME_AVAILABLE", true, List.of(
                "Latest completed candle: " + candles.get(20).time(),
                "Latest volume: " + latest.toPlainString(),
                "Prior 20-candle average volume: " + average.toPlainString(),
                "Latest/prior average volume ratio: " + ratio.toPlainString(),
                "Volume meaning and intraday seasonality depend on the instrument and broker"));
    }
}
