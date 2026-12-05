package com.example.demo.analysis.indicator;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.List;

final class EmaSeries {
    private static final MathContext PRECISION = MathContext.DECIMAL128;

    private EmaSeries() {
    }

    static List<BigDecimal> calculate(List<BigDecimal> values, int period) {
        BigDecimal sum = values.subList(0, period).stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal ema = sum.divide(BigDecimal.valueOf(period), PRECISION);
        BigDecimal multiplier = BigDecimal.valueOf(2).divide(BigDecimal.valueOf(period + 1L), PRECISION);
        List<BigDecimal> result = new ArrayList<>();
        result.add(ema);
        for (int i = period; i < values.size(); i++) {
            ema = ema.add(values.get(i).subtract(ema).multiply(multiplier, PRECISION), PRECISION);
            result.add(ema);
        }
        return result;
    }
}
