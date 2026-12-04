package com.example.demo.analysis.indicator;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Optional;

public final class WilderRsi {
    private WilderRsi() {
    }

    public static Optional<BigDecimal> calculate(List<BigDecimal> closes, int period) {
        if (period <= 0 || closes.size() <= period) {
            throw new IllegalArgumentException("RSI requires a positive period and at least period + 1 closes");
        }
        BigDecimal gain = BigDecimal.ZERO;
        BigDecimal loss = BigDecimal.ZERO;
        for (int i = 1; i <= period; i++) {
            BigDecimal change = closes.get(i).subtract(closes.get(i - 1));
            if (change.signum() > 0) {
                gain = gain.add(change);
            } else {
                loss = loss.add(change.abs());
            }
        }
        BigDecimal divisor = BigDecimal.valueOf(period);
        BigDecimal averageGain = gain.divide(divisor, 8, RoundingMode.HALF_UP);
        BigDecimal averageLoss = loss.divide(divisor, 8, RoundingMode.HALF_UP);
        for (int i = period + 1; i < closes.size(); i++) {
            BigDecimal change = closes.get(i).subtract(closes.get(i - 1));
            BigDecimal currentGain = change.signum() > 0 ? change : BigDecimal.ZERO;
            BigDecimal currentLoss = change.signum() < 0 ? change.abs() : BigDecimal.ZERO;
            averageGain = averageGain.multiply(BigDecimal.valueOf(period - 1L)).add(currentGain)
                    .divide(divisor, 8, RoundingMode.HALF_UP);
            averageLoss = averageLoss.multiply(BigDecimal.valueOf(period - 1L)).add(currentLoss)
                    .divide(divisor, 8, RoundingMode.HALF_UP);
        }
        if (averageGain.signum() == 0 && averageLoss.signum() == 0) {
            return Optional.empty();
        }
        if (averageLoss.signum() == 0) {
            return Optional.of(BigDecimal.valueOf(100));
        }
        BigDecimal relativeStrength = averageGain.divide(averageLoss, 8, RoundingMode.HALF_UP);
        return Optional.of(BigDecimal.valueOf(100).subtract(
                BigDecimal.valueOf(100).divide(BigDecimal.ONE.add(relativeStrength), 8, RoundingMode.HALF_UP)));
    }
}
