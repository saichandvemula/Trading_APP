package com.example.demo.marketdata;

import com.example.demo.config.Nifty50Properties;
import org.springframework.stereotype.Component;

@Component
public class InstrumentResolver {
    private final Nifty50Properties universe;

    public InstrumentResolver(Nifty50Properties universe) {
        this.universe = universe;
    }

    public Instrument resolve(String symbol) {
        return switch (symbol) {
            case "NIFTY" -> new Instrument("NSE", "99926000");
            case "BANKNIFTY" -> new Instrument("NSE", "99926009");
            default -> universe.nifty50().stream()
                    .filter(stock -> stock.symbol().equalsIgnoreCase(symbol))
                    .findFirst()
                    .map(stock -> new Instrument(stock.exchange(), stock.token()))
                    .orElseThrow(() -> new IllegalArgumentException("Instrument is not configured: " + symbol));
        };
    }

    public record Instrument(String exchange, String token) {
    }
}
