package com.example.demo.service;

import com.example.demo.config.ScalpingProperties;
import com.example.demo.domain.MarketTickEntity;
import com.example.demo.domain.SignalDirection;
import com.example.demo.domain.TradingSignalEntity;
import com.example.demo.dto.ScalpingSignalDto;
import com.example.demo.repository.MarketTickRepository;
import com.example.demo.repository.TradingSignalRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ScalpingService {

    private final MarketTickRepository marketTickRepository;
    private final TradingSignalRepository tradingSignalRepository;
    private final ScalpingProperties properties;

    public ScalpingService(
            MarketTickRepository marketTickRepository,
            TradingSignalRepository tradingSignalRepository,
            ScalpingProperties properties
    ) {
        this.marketTickRepository = marketTickRepository;
        this.tradingSignalRepository = tradingSignalRepository;
        this.properties = properties;
    }

    @Transactional(readOnly = true)
    public ScalpingSignalDto signal(String stockName, Integer requestedLookbackMinutes) {
        String normalizedStockName = normalize(stockName);
        int lookbackMinutes = requestedLookbackMinutes == null || requestedLookbackMinutes <= 0
                ? properties.lookbackMinutes()
                : requestedLookbackMinutes;
        Instant now = Instant.now();
        List<MarketTickEntity> ticks = marketTickRepository
                .findByStockNameAndTickTimeAfterOrderByTickTimeDesc(normalizedStockName, now.minusSeconds(lookbackMinutes * 60L))
                .stream()
                .sorted(Comparator.comparing(MarketTickEntity::getTickTime))
                .toList();

        if (ticks.size() < properties.minTicks()) {
            return empty(normalizedStockName, "NO_DATA", ticks.size(), "Not enough recent WebSocket ticks for scalping");
        }

        MarketTickEntity first = ticks.get(0);
        MarketTickEntity latest = ticks.get(ticks.size() - 1);
        boolean stale = Duration.between(latest.getTickTime(), now).getSeconds() > properties.staleAfterSeconds();
        BigDecimal movePercent = percentChange(first.getLastTradedPrice(), latest.getLastTradedPrice());
        BigDecimal shortMomentumPercent = shortMomentum(ticks);
        TradingSignalEntity optionSignal = tradingSignalRepository
                .findTopByStockNameOrderByGeneratedAtDesc(normalizedStockName)
                .orElse(null);
        SignalDirection optionDirection = optionSignal == null ? null : optionSignal.getDirection();

        int score = 0;
        List<String> reasons = new ArrayList<>();
        if (stale) {
            reasons.add("latest tick is stale");
        }

        score += directionalScore(movePercent, BigDecimal.valueOf(properties.minMovePercent()), BigDecimal.valueOf(properties.strongMovePercent()));
        score += directionalScore(shortMomentumPercent, BigDecimal.valueOf(properties.minMovePercent()), BigDecimal.valueOf(properties.strongMovePercent()));

        if (score > 0) {
            reasons.add("short-term price momentum is bullish");
        } else if (score < 0) {
            reasons.add("short-term price momentum is bearish");
        } else {
            reasons.add("price movement is below scalping threshold");
        }

        if (optionDirection == SignalDirection.BULLISH) {
            score += 15;
            reasons.add("latest option signal is bullish");
        } else if (optionDirection == SignalDirection.BEARISH) {
            score -= 15;
            reasons.add("latest option signal is bearish");
        } else if (optionDirection == SignalDirection.SIDEWAYS || optionDirection == SignalDirection.NO_TRADE) {
            score = score * 70 / 100;
            reasons.add("latest option signal does not confirm a trade");
        }

        String action = action(score, stale);
        int confidence = stale ? 0 : Math.min(Math.abs(score), 100);
        return new ScalpingSignalDto(
                normalizedStockName,
                action,
                confidence,
                round(latest.getLastTradedPrice()),
                round(movePercent),
                round(shortMomentumPercent),
                optionDirection == null ? "UNKNOWN" : optionDirection.name(),
                ticks.size(),
                stale,
                String.join("; ", reasons),
                now
        );
    }

    private ScalpingSignalDto empty(String stockName, String action, int ticksUsed, String reason) {
        return new ScalpingSignalDto(
                stockName,
                action,
                0,
                null,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                "UNKNOWN",
                ticksUsed,
                true,
                reason,
                Instant.now()
        );
    }

    private int directionalScore(BigDecimal movePercent, BigDecimal minMovePercent, BigDecimal strongMovePercent) {
        BigDecimal absolute = movePercent.abs();
        if (absolute.compareTo(minMovePercent) < 0) {
            return 0;
        }
        int score = absolute.compareTo(strongMovePercent) >= 0 ? 35 : 20;
        return movePercent.compareTo(BigDecimal.ZERO) > 0 ? score : -score;
    }

    private String action(int score, boolean stale) {
        if (stale) {
            return "NO_DATA";
        }
        if (score >= 45) {
            return "BUY_CALL";
        }
        if (score <= -45) {
            return "BUY_PUT";
        }
        return "WAIT";
    }

    private BigDecimal shortMomentum(List<MarketTickEntity> ticks) {
        int startIndex = Math.max(0, ticks.size() - 4);
        return percentChange(ticks.get(startIndex).getLastTradedPrice(), ticks.get(ticks.size() - 1).getLastTradedPrice());
    }

    private BigDecimal percentChange(BigDecimal from, BigDecimal to) {
        if (from == null || to == null || from.compareTo(BigDecimal.ZERO) == 0) {
            return BigDecimal.ZERO;
        }
        return to.subtract(from)
                .multiply(BigDecimal.valueOf(100))
                .divide(from, 4, RoundingMode.HALF_UP);
    }

    private BigDecimal round(BigDecimal value) {
        return value == null ? null : value.setScale(2, RoundingMode.HALF_UP);
    }

    private String normalize(String value) {
        return value == null ? null : value.trim().toUpperCase(Locale.ENGLISH);
    }
}
