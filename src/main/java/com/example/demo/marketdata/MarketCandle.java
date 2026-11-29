package com.example.demo.marketdata;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "market_candles", uniqueConstraints = @UniqueConstraint(
        name = "uk_market_candle", columnNames = {"exchange", "symbol_token", "timeframe", "candle_time"}))
public class MarketCandle {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 32)
    private String exchange;
    @Column(name = "symbol_token", nullable = false, length = 64)
    private String symbolToken;
    @Column(nullable = false, length = 8)
    private String timeframe;
    @Column(name = "candle_time", nullable = false)
    private Instant candleTime;
    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal openPrice;
    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal highPrice;
    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal lowPrice;
    @Column(nullable = false, precision = 19, scale = 4)
    private BigDecimal closePrice;
    @Column(nullable = false)
    private long volume;

    protected MarketCandle() {
    }

    public MarketCandle(String exchange, String symbolToken, String timeframe, Instant candleTime) {
        this.exchange = exchange;
        this.symbolToken = symbolToken;
        this.timeframe = timeframe;
        this.candleTime = candleTime;
    }

    public void update(CandleObservation observation) {
        openPrice = observation.open();
        highPrice = observation.high();
        lowPrice = observation.low();
        closePrice = observation.close();
        volume = observation.volume();
    }

    public Instant getCandleTime() {
        return candleTime;
    }

    public CandleObservation toObservation() {
        return new CandleObservation(candleTime, openPrice, highPrice, lowPrice, closePrice, volume);
    }
}
