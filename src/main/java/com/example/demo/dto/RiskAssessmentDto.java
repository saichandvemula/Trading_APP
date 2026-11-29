package com.example.demo.dto;

import java.math.BigDecimal;
import java.util.List;

public record RiskAssessmentDto(
        String marketRegime,
        String riskLevel,
        boolean liquidityTrapRisk,
        boolean falseBreakoutRisk,
        boolean falseBreakdownRisk,
        BigDecimal emaSpreadPercent,
        BigDecimal latestUpperWickPercent,
        BigDecimal latestLowerWickPercent,
        List<String> warnings
) {
}
