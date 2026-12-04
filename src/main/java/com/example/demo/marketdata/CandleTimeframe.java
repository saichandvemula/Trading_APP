package com.example.demo.marketdata;

import java.util.Locale;
import java.util.Arrays;

public enum CandleTimeframe {
    ONE_MINUTE("1m", "ONE_MINUTE", 1, 30),
    THREE_MINUTE("3m", "THREE_MINUTE", 3, 60),
    FIVE_MINUTE("5m", "FIVE_MINUTE", 5, 100),
    TEN_MINUTE("10m", "TEN_MINUTE", 10, 100),
    FIFTEEN_MINUTE("15m", "FIFTEEN_MINUTE", 15, 200),
    THIRTY_MINUTE("30m", "THIRTY_MINUTE", 30, 200),
    ONE_HOUR("1h", "ONE_HOUR", 60, 400),
    ONE_DAY("1d", "ONE_DAY", 0, 2000);

    private final String label;
    private final String brokerInterval;
    private final int minutes;
    private final int maxDaysPerRequest;

    CandleTimeframe(String label, String brokerInterval, int minutes, int maxDaysPerRequest) {
        this.label = label;
        this.brokerInterval = brokerInterval;
        this.minutes = minutes;
        this.maxDaysPerRequest = maxDaysPerRequest;
    }

    public String label() {
        return label;
    }

    public String brokerInterval() {
        return brokerInterval;
    }

    public int lookbackDays(CandleSettings settings) {
        return switch (this) {
            case ONE_MINUTE -> settings.oneMinuteLookbackDays();
            case ONE_DAY -> settings.oneDayLookbackDays();
            default -> settings.intradayLookbackDays();
        };
    }

    public int minutes() {
        return minutes;
    }

    public int maxDaysPerRequest() {
        return maxDaysPerRequest;
    }

    public static CandleTimeframe parse(String value) {
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(values()).filter(timeframe -> timeframe.label.equals(normalized)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unsupported timeframe; use 1m, 3m, 5m, 10m, 15m, 30m, 1h or 1d"));
    }
}
