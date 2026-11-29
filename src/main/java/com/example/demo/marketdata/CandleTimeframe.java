package com.example.demo.marketdata;

import java.util.Locale;

public enum CandleTimeframe {
    ONE_MINUTE("1m", "ONE_MINUTE"),
    ONE_DAY("1d", "ONE_DAY");

    private final String label;
    private final String brokerInterval;

    CandleTimeframe(String label, String brokerInterval) {
        this.label = label;
        this.brokerInterval = brokerInterval;
    }

    public String label() {
        return label;
    }

    public String brokerInterval() {
        return brokerInterval;
    }

    public int lookbackDays(CandleSettings settings) {
        return this == ONE_MINUTE ? settings.oneMinuteLookbackDays() : settings.oneDayLookbackDays();
    }

    public static CandleTimeframe parse(String value) {
        return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "1m" -> ONE_MINUTE;
            case "1d" -> ONE_DAY;
            default -> throw new IllegalArgumentException("Unsupported timeframe; use 1m or 1d");
        };
    }
}
