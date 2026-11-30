package com.example.demo.analysis.core;

import com.example.demo.analysis.AnalysisContext;
import com.example.demo.analysis.AnalysisEngine;
import com.example.demo.analysis.AnalysisResult;
import com.example.demo.marketdata.InstrumentResolver;
import com.example.demo.service.AuthService;
import com.example.demo.service.SmartApiClient;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;

@Component
public class LiquidityEngine implements AnalysisEngine {
    private static final long MAX_AGE_SECONDS = 60;
    private static final ZoneId MARKET_ZONE = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter FEED_TIME =
            DateTimeFormatter.ofPattern("dd-MMM-uuuu HH:mm:ss", Locale.ENGLISH)
                    .withResolverStyle(ResolverStyle.STRICT);
    private final InstrumentResolver resolver;
    private final AuthService auth;
    private final SmartApiClient client;

    public LiquidityEngine(InstrumentResolver resolver, AuthService auth, SmartApiClient client) {
        this.resolver = resolver;
        this.auth = auth;
        this.client = client;
    }

    @Override
    public String getEngineName() {
        return "liquidity";
    }

    @Override
    public AnalysisResult analyze(AnalysisContext context) {
        if ("NIFTY".equals(context.instrument()) || "BANKNIFTY".equals(context.instrument())) {
            return result(context, "INDEX_DEPTH_UNSUPPORTED", false, null,
                    List.of("Indices have no directly tradable order book; no proxy contract was selected"));
        }
        InstrumentResolver.Instrument instrument = resolver.resolve(context.instrument());
        JsonNode response = client.fullMarketQuote(auth.requireSession().getJwtToken(),
                instrument.exchange(), List.of(instrument.token()));
        if (response == null || !response.path("data").path("fetched").isArray()) {
            throw new IllegalArgumentException("Invalid Angel One FULL quote response: fetched array missing");
        }
        JsonNode fetched = response.path("data").path("fetched");
        if (fetched.isEmpty()) {
            return result(context, "ORDER_BOOK_UNAVAILABLE", false, null,
                    List.of("Angel One did not return a quote for the requested instrument"));
        }
        if (fetched.size() != 1 || !instrument.token().equals(fetched.get(0).path("symbolToken").asText())
                || !instrument.exchange().equals(fetched.get(0).path("exchange").asText())) {
            throw new IllegalArgumentException("Angel One returned a quote for an unexpected instrument");
        }
        JsonNode quote = fetched.get(0);
        JsonNode depth = quote.path("depth");
        if (!depth.path("buy").isArray() || !depth.path("sell").isArray()) {
            return result(context, "ORDER_BOOK_UNAVAILABLE", false, null,
                    List.of("Angel One quote did not include both depth arrays"));
        }
        List<Level> bids = levels(depth.path("buy"), true);
        List<Level> asks = levels(depth.path("sell"), false);
        if (bids.isEmpty() || asks.isEmpty()) {
            return result(context, "ORDER_BOOK_UNAVAILABLE", false, null,
                    List.of("Angel One returned an empty bid or ask side"));
        }
        Level bid = bids.get(0);
        Level ask = asks.get(0);
        if (bid.price().compareTo(ask.price()) > 0) {
            throw new IllegalArgumentException("Angel One returned crossed bid and ask prices");
        }
        Instant receivedAt = Instant.now();
        BigDecimal spread = ask.price().subtract(bid.price());
        BigDecimal midpoint = ask.price().add(bid.price()).divide(BigDecimal.valueOf(2));
        BigDecimal spreadPercent = spread.multiply(BigDecimal.valueOf(100))
                .divide(midpoint, 4, RoundingMode.HALF_UP);
        List<String> evidence = new ArrayList<>();
        evidence.add("Exchange/token: " + instrument.exchange() + " / " + instrument.token());
        evidence.add("Best bid: " + bid.price().toPlainString() + " quantity: " + bid.quantity());
        evidence.add("Best ask: " + ask.price().toPlainString() + " quantity: " + ask.quantity());
        evidence.add("Spread: " + spread.toPlainString() + " (" + spreadPercent.toPlainString() + "% of midpoint)");
        evidence.add("Depth levels returned: bids=" + bids.size() + ", asks=" + asks.size());
        for (Level level : bids) {
            evidence.add("Bid level: price=" + level.price().toPlainString() + ", quantity=" + level.quantity());
        }
        for (Level level : asks) {
            evidence.add("Ask level: price=" + level.price().toPlainString() + ", quantity=" + level.quantity());
        }
        evidence.add("Quote received at: " + receivedAt);
        boolean fresh = false;
        Instant validUntil = null;
        String timestamp = quote.path("exchFeedTime").asText("");
        try {
            Instant feedTime = LocalDateTime.parse(timestamp, FEED_TIME).atZone(MARKET_ZONE).toInstant();
            Duration age = Duration.between(feedTime, receivedAt);
            fresh = !age.isNegative() && age.compareTo(Duration.ofSeconds(MAX_AGE_SECONDS)) <= 0;
            validUntil = feedTime.plusSeconds(MAX_AGE_SECONDS);
            evidence.add("Exchange feed time: " + feedTime);
            evidence.add("Feed freshness: " + (fresh ? "within 60 seconds" : "stale or in the future"));
        } catch (DateTimeParseException exception) {
            evidence.add("Exchange feed time missing or invalid; freshness cannot be established");
        }
        evidence.add("Snapshot is not a guarantee of executable liquidity; prices and depth can change");
        return result(context, "ORDER_BOOK_AVAILABLE", fresh, validUntil, evidence);
    }

    private AnalysisResult result(
            AnalysisContext context, String signal, boolean fresh, Instant validUntil, List<String> evidence
    ) {
        return new AnalysisResult(context.instrument(), getEngineName(), "1.0", context.timeframe(),
                Instant.now(), signal, 0, List.copyOf(evidence), validUntil, "ANGEL_ONE_FULL_QUOTE",
                fresh ? AnalysisResult.Status.SUCCESS : AnalysisResult.Status.DEGRADED, null);
    }

    private List<Level> levels(JsonNode array, boolean buy) {
        List<Level> result = new ArrayList<>();
        for (JsonNode node : array) {
            JsonNode price = node.path("price");
            JsonNode quantity = node.path("quantity");
            if (!price.isNumber() || !quantity.isIntegralNumber() || !quantity.canConvertToLong()) {
                throw new IllegalArgumentException("Angel One returned an invalid depth level");
            }
            BigDecimal value = price.decimalValue();
            long amount = quantity.longValue();
            if (value.signum() == 0 && amount == 0) {
                continue;
            }
            if (value.signum() <= 0 || amount <= 0) {
                throw new IllegalArgumentException("Angel One returned a non-positive depth price or quantity");
            }
            if (!result.isEmpty()) {
                int order = value.compareTo(result.get(result.size() - 1).price());
                if ((buy && order >= 0) || (!buy && order <= 0)) {
                    throw new IllegalArgumentException("Angel One returned unordered or duplicate depth levels");
                }
            }
            result.add(new Level(value, amount));
        }
        return result;
    }

    private record Level(BigDecimal price, long quantity) {
    }
}
