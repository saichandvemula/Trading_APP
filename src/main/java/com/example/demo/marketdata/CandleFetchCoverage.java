package com.example.demo.marketdata;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;

@Entity
@Table(name = "candle_fetch_coverage", uniqueConstraints = @UniqueConstraint(
        name = "uk_candle_fetch_coverage", columnNames = {"exchange", "symbol_token", "timeframe"}))
public class CandleFetchCoverage {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(nullable = false, length = 32)
    private String exchange;
    @Column(name = "symbol_token", nullable = false, length = 64)
    private String symbolToken;
    @Column(nullable = false, length = 8)
    private String timeframe;
    @Column(nullable = false)
    private Instant fetchedFrom;
    @Column(nullable = false)
    private Instant fetchedThrough;

    protected CandleFetchCoverage() {
    }

    public CandleFetchCoverage(String exchange, String symbolToken, String timeframe, Instant from, Instant through) {
        this.exchange = exchange;
        this.symbolToken = symbolToken;
        this.timeframe = timeframe;
        this.fetchedFrom = from;
        this.fetchedThrough = through;
    }

    public Instant getFetchedFrom() {
        return fetchedFrom;
    }

    public Instant getFetchedThrough() {
        return fetchedThrough;
    }

    public void extend(Instant from, Instant through) {
        if (from.isBefore(fetchedFrom)) {
            fetchedFrom = from;
        }
        if (through.isAfter(fetchedThrough)) {
            fetchedThrough = through;
        }
    }
}
