package com.example.demo.marketdata;

import com.example.demo.domain.AuthSessionEntity;
import com.example.demo.dto.LoginRequest;
import com.example.demo.exception.AuthenticationRequiredException;
import com.example.demo.exception.SmartApiException;
import com.example.demo.service.AuthService;
import com.example.demo.service.SmartApiClient;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.DateTimeException;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.HashSet;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class CandlePreparationService {
    private static final Logger log = LoggerFactory.getLogger(CandlePreparationService.class);
    private static final ZoneId MARKET_ZONE = ZoneId.of("Asia/Kolkata");
    private static final DateTimeFormatter BROKER_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final InstrumentResolver instrumentResolver;
    private final CandleSettings settings;
    private final CandleFetchCoverageRepository coverage;
    private final CandleStore store;
    private final AuthService auth;
    private final SmartApiClient client;

    public CandlePreparationService(
            InstrumentResolver instrumentResolver, CandleSettings settings,
            CandleFetchCoverageRepository coverage, CandleStore store, AuthService auth, SmartApiClient client
    ) {
        this.instrumentResolver = instrumentResolver;
        this.settings = settings;
        this.coverage = coverage;
        this.store = store;
        this.auth = auth;
        this.client = client;
    }

    public synchronized PreparedCandles prepare(String symbol, CandleTimeframe timeframe) {
        InstrumentResolver.Instrument instrument = instrumentResolver.resolve(symbol);
        int days = timeframe.lookbackDays(settings);
        Instant through = Instant.now().truncatedTo(ChronoUnit.MINUTES);
        Instant from = through.atZone(MARKET_ZONE).toLocalDate().minusDays(days)
                .atStartOfDay(MARKET_ZONE).toInstant();
        if (Duration.between(from, through).compareTo(Duration.ofDays(timeframe.maxDaysPerRequest())) > 0) {
            throw new IllegalArgumentException("Configured lookback exceeds Angel One's "
                    + timeframe.maxDaysPerRequest() + "-day per-request limit for " + timeframe.label());
        }
        AuthSessionEntity session;
        try {
            session = auth.requireSession();
        } catch (AuthenticationRequiredException exception) {
            auth.login(LoginRequest.useConfiguredCredentials());
            session = auth.requireSession();
        }

        Optional<CandleFetchCoverage> existing = coverage.findByExchangeAndSymbolTokenAndTimeframe(
                instrument.exchange(), instrument.token(), timeframe.label());
        List<CandleObservation> fetched = new ArrayList<>();
        Instant coveredFrom = from;
        Instant coveredThrough = through;
        boolean refreshEmpty;
        int outOfRange = 0;
        if (existing.isEmpty()) {
            FetchResult initial = fetch(session, instrument, timeframe, from, through);
            fetched.addAll(initial.candles());
            outOfRange += initial.outOfRange();
            refreshEmpty = fetched.isEmpty();
        } else {
            CandleFetchCoverage range = existing.get();
            if (from.isBefore(range.getFetchedFrom())) {
                Instant prefixEnd = range.getFetchedFrom().isBefore(through) ? range.getFetchedFrom() : through;
                FetchResult prefixResult = fetch(session, instrument, timeframe, from, prefixEnd);
                List<CandleObservation> prefix = prefixResult.candles();
                outOfRange += prefixResult.outOfRange();
                fetched.addAll(prefix);
                if (prefix.isEmpty()) {
                    coveredFrom = range.getFetchedFrom();
                }
            }
            Instant overlap = range.getFetchedThrough().minus(settings.refreshOverlapDays(), ChronoUnit.DAYS);
            Instant refreshFrom = overlap.isAfter(from) ? overlap : from;
            if (refreshFrom.isAfter(through)) {
                refreshFrom = from;
            }
            FetchResult refreshResult = fetch(session, instrument, timeframe, refreshFrom, through);
            List<CandleObservation> refresh = refreshResult.candles();
            outOfRange += refreshResult.outOfRange();
            refreshEmpty = refresh.isEmpty();
            if (refreshEmpty) {
                coveredThrough = range.getFetchedThrough();
            }
            fetched.addAll(refresh);
        }
        List<CandleObservation> stored = store.saveAndLoad(
                instrument, timeframe, from, through, coveredFrom, coveredThrough, fetched);
        String status = stored.isEmpty() ? "NO_DATA" : refreshEmpty ? "REFRESH_EMPTY" : "AVAILABLE";
        String message = switch (status) {
            case "NO_DATA" -> "No candles available for the requested period; check broker data availability.";
            case "REFRESH_EMPTY" -> "Broker returned no in-range candles for the refresh; stored candles may be stale.";
            default -> "Missing or incorrect candles within fetched ranges have not been verified.";
        };
        if (outOfRange > 0) {
            message += " Excluded " + outOfRange + " broker candles outside their requested fetch ranges.";
        }
        CandlePreparation summary = new CandlePreparation(
                "ANGEL_ONE_HISTORICAL", instrument.exchange(), instrument.token(), timeframe.label(),
                days, from, through, stored.size(), fetched.size(), status, message);
        return new PreparedCandles(summary, stored);
    }

    private FetchResult fetch(
            AuthSessionEntity session, InstrumentResolver.Instrument instrument, CandleTimeframe timeframe,
            Instant from, Instant through
    ) {
        JsonNode response = client.candleData(
                session.getJwtToken(), instrument.exchange(), instrument.token(), timeframe.brokerInterval(),
                BROKER_FORMAT.format(from.atZone(MARKET_ZONE)), BROKER_FORMAT.format(through.atZone(MARKET_ZONE))
        );
        JsonNode data = response.path("data");
        if (!data.isArray()) {
            JsonNode status = response.path("status");
            JsonNode errorCode = response.path("errorcode");
            String safeErrorCode = errorCode.isTextual() && errorCode.asText().matches("[A-Za-z0-9_-]{1,32}")
                    ? errorCode.asText() : "unavailable";
            log.warn("Unexpected historical candle response: exchange={}, symbolToken={}, interval={}, from={}, through={}, "
                            + "responseType={}, status={}, errorCode={}, dataType={}, dataShape={}",
                    instrument.exchange(), instrument.token(), timeframe.brokerInterval(),
                    BROKER_FORMAT.format(from.atZone(MARKET_ZONE)),
                    BROKER_FORMAT.format(through.atZone(MARKET_ZONE)),
                    response.getNodeType(),
                    status.isBoolean() ? status.asText() : "missing-or-invalid",
                    safeErrorCode, data.getNodeType(), describeDataShape(data));
            throw new SmartApiException("SmartAPI historical response did not include a data array");
        }
        List<CandleObservation> result = new ArrayList<>();
        Set<Instant> seenTimes = new HashSet<>();
        int outOfRange = 0;
        for (JsonNode row : data) {
            try {
                if (!row.isArray() || row.size() < 6 || !row.path(0).isTextual()
                        || !row.path(5).isIntegralNumber() || !row.path(5).canConvertToLong()) {
                    throw new IllegalArgumentException("Invalid candle fields");
                }
                Instant time = OffsetDateTime.parse(row.get(0).asText()).toInstant();
                BigDecimal open = new BigDecimal(row.get(1).asText());
                BigDecimal high = new BigDecimal(row.get(2).asText());
                BigDecimal low = new BigDecimal(row.get(3).asText());
                BigDecimal close = new BigDecimal(row.get(4).asText());
                long volume = row.get(5).longValue();
                if (low.signum() < 0 || volume < 0
                        || high.compareTo(low) < 0 || open.compareTo(low) < 0 || open.compareTo(high) > 0
                        || close.compareTo(low) < 0 || close.compareTo(high) > 0) {
                    throw new IllegalArgumentException("Invalid candle range or values");
                }
                if (!seenTimes.add(time)) {
                    log.warn("Duplicate historical candle timestamp: exchange={}, symbolToken={}, interval={}, time={}",
                            instrument.exchange(), instrument.token(), timeframe.brokerInterval(), time);
                    throw new SmartApiException("SmartAPI returned duplicate historical candle timestamps");
                }
                if (time.isBefore(from) || time.isAfter(through)) {
                    outOfRange++;
                    continue;
                }
                result.add(new CandleObservation(time, open, high, low, close, volume));
            } catch (IllegalArgumentException | DateTimeException exception) {
                throw new SmartApiException("SmartAPI returned an invalid historical candle", exception);
            }
        }
        if (outOfRange > 0) {
            log.warn("Excluded historical candles outside requested range: exchange={}, symbolToken={}, interval={}, "
                            + "from={}, through={}, count={}",
                    instrument.exchange(), instrument.token(), timeframe.brokerInterval(), from, through, outOfRange);
        }
        return new FetchResult(result, outOfRange);
    }

    private String describeDataShape(JsonNode data) {
        if (!data.isTextual()) {
            return "not-a-string";
        }
        String text = data.textValue().trim();
        if (text.isEmpty()) {
            return "empty-string";
        }
        if (text.startsWith("[")) {
            return "string-starting-with-array";
        }
        if (text.startsWith("{")) {
            return "string-starting-with-object";
        }
        if ("null".equalsIgnoreCase(text)) {
            return "string-null";
        }
        return "other-string";
    }

    public record PreparedCandles(CandlePreparation summary, List<CandleObservation> candles) {
        public PreparedCandles {
            candles = List.copyOf(candles);
        }
    }

    private record FetchResult(List<CandleObservation> candles, int outOfRange) {
    }
}
