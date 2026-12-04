# Trading research platform

The application is a Java/Spring Boot modular monolith using H2 and the existing Angel One integration.
The analysis workflow includes separate live-tick and historical-candle quality, SMA and RSI indicators,
candlestick-pattern, volume, momentum, trend, market-structure, support/resistance, and liquidity components. None is a forecast or
a trading recommendation. Live order placement is not part of this workflow.

## Configuration and startup

Keep application settings in `src/main/resources/application.yml`. Set `JAVA_HOME` to a Java 17 JDK
and supply the following environment variables before starting the application with `mvnw.cmd spring-boot:run`:

- `ANGEL_ONE_API_KEY`, `ANGEL_ONE_CLIENT_CODE`, `ANGEL_ONE_PASSWORD`, `ANGEL_ONE_TOTP_SECRET`
- `ANGEL_ONE_CLIENT_PUBLIC_IP`, and, if appropriate, `ANGEL_ONE_CLIENT_LOCAL_IP` and `ANGEL_ONE_MAC_ADDRESS`

Do not commit credentials. Rotate credentials previously committed to this repository; removing them
from the current YAML does not remove them from Git history.

## Single analysis request

In Postman, send `POST http://localhost:8080/api/v1/analysis/analyze` with `Content-Type: application/json`:

```json
{
  "instrument": "NIFTY",
  "timeframe": "1m"
}
```

Supported timeframes are `1m`, `3m`, `5m`, `10m`, `15m`, `30m`, `1h`, and `1d`. Defaults are
5 calendar days for `1m`, 60 for `1d`, and 30 for the other intraday intervals, measured from midnight
in `Asia/Kolkata` through the current minute. Only the selected timeframe is fetched per request.
Configure `trading.candles` in `application.yml` to change these lookbacks and the refresh overlap
(one day by default). Oversized windows are rejected before contacting the broker: Angel One's
[historical API](https://smartapi.angelone.in/docs/Historical) limits each request to 30, 60, 100,
100, 200, 200, 400, and 2000 days respectively. Because the window starts at midnight, its actual
span includes the elapsed portion of the current day; choose a lookback below the limit.

The workflow resolves the symbol, uses an existing Angel One session or logs in with configured
credentials, fetches historical OHLCV candles, stores or updates them in H2, and runs its engines.
On later calls it fetches earlier requested ranges if needed and refreshes the recent overlap through
the current minute. Data is keyed by exchange, token, timeframe and candle time to avoid duplicates.
Stored candles are not automatically deleted.

The response includes `candleData` with the requested interval, fetched and stored counts, and
`AVAILABLE`, `NO_DATA`, or `REFRESH_EMPTY`. Fetch errors fail the request instead of silently using
cached candles. A successful fetch does **not** prove that every trading-session candle is present:
internal gaps, corporate actions, calendar completeness, and corrections older than the refresh overlap
are not yet checked. No candle-based prediction engine is connected yet.

The `historical-candle-quality` engine reports potential missing one-minute intervals between observed
completed candles on the same Kolkata calendar date. Gaps are not necessarily errors: trading halts
and special sessions are not checked. It does not check session edges, entirely missing sessions,
freshness or corrections; gaps for other timeframes are not checked. It therefore remains `DEGRADED` even
when no gaps are observed. Duplicate timestamps in a single broker response are rejected before
persistence; a later refresh may still update a previously stored candle at the same timestamp.

For NIFTY and BANKNIFTY, if their WebSocket tokens are configured and the feed is enabled, the workflow
also starts or reuses the connection and waits up to five seconds. `liveFeed.status` reports whether it
is connected, still connecting, disabled, failed, or not configured. A connection does not guarantee
a tick has arrived. Other instruments can use configured historical tokens, but the current live-tick
mapping is limited to these two indices.

The market-data-quality engine checks the latest **stored WebSocket tick** and returns `FRESH`, `STALE`,
or `NO_DATA`. Its timestamp is the app's receipt time, not an exchange timestamp. The 60-second default
freshness limit is configured under `trading.data-quality`. `confidence` and `coveragePercent` are
implementation indicators, not calibrated prediction probabilities.

The `candle-indicators` engine computes 20- and 50-candle simple moving averages of closing prices
from the most recent 50 completed candles, reporting the values in `evidence`. Minute candles are
complete after their full nominal duration; the current market-date daily candle is conservatively excluded even after
the close. Shortened session-ending candles may therefore be included later than their actual close.
The engine returns `INSUFFICIENT_DATA` and `DEGRADED` when fewer than 50 completed candles
are available, and marks calculations `DEGRADED` when the broker refresh was empty. Default daily
lookback of 60 calendar days may not provide 50 trading-day candles. Missing sessions and older data
corrections are not verified; `SUCCESS` means the calculation completed, not that data is complete,
fresh, or suitable for a trade. No validity window or forecast confidence is asserted.

The separate `rsi` engine calculates RSI(14) using Wilder smoothing of completed closing prices.
It seeds with the first 14 price changes and smooths across all remaining candles in the requested
lookback; changing the lookback changes the seed and potentially the value. At least 15 completed
candles are required. If both smoothed gains and losses are zero the result is `UNDEFINED`, rather
than inventing a value. The result remains `DEGRADED` even when available because freshness and
gaps are not verified; it is descriptive, not an overbought/oversold trade recommendation. See
[Zerodha Varsity: Indicators (Part 1)](https://zerodha.com/varsity/chapter/indicators-part-1/)
for educational context; the seed and flat-price handling above are this application's choices.

The `candlestick-patterns` engine evaluates only the latest completed candle and, for two-candle
patterns, the immediately preceding completed candle. Implemented identifiers are in the Java
`CandlestickPattern` enum and appear by name in `evidence`:

- `DOJI`: body is at most 10% of the high-low range.
- `HAMMER` and `SHOOTING_STAR`: nonzero body at most 30% of the range, dominant lower or upper
  shadow respectively at least twice the body, opposite shadow no longer than the body.
- `BULLISH_ENGULFING` / `BEARISH_ENGULFING`: opposite-colored bodies with the latest body containing
  the preceding body, including equal boundaries.
- `BULLISH_HARAMI` / `BEARISH_HARAMI`: opposite-colored bodies with the latest body strictly inside
  the preceding body.

These are geometric rules; trend context, reversal confirmation, and candle completeness are not
validated. More than one pattern can match. A zero-range candle is unclassifiable, not a doji.
Two-candle patterns require intraday timestamps one selected interval apart on the same market date, or adjacent calendar
dates in `Asia/Kolkata` for `1d`. Without a trading calendar this deliberately skips daily pairs
across weekends and holidays, and reports `DEGRADED` when the prior candle is missing or not adjacent.
An empty broker refresh also produces `DEGRADED`. The same completion rules as the indicator engine
apply; `SUCCESS` means evaluation completed, not that data is fresh or suitable for trading.

The other candle-based research engines report evidence using completed candles only:

- `volume` compares the latest candle with the average of the preceding 20. A zero in this window
  is treated as potentially unavailable data and returns `VOLUME_UNAVAILABLE`; this can happen for
  indices. Its ratio does not account for intraday seasonality.
- `trend` compares SMA(5) and SMA(20) using 20 candles, without claiming trend strength.
- `momentum` calculates percentage price change between the latest completed close and the close
  10 observed candles earlier: `(latest - earlier) / earlier * 100`, rounded to four decimals.
  It needs 11 completed candles; a zero earlier close makes it undefined. It remains `DEGRADED`
  because gaps, freshness and sessions are not verified; the window can span missing candles or
  sessions and is not time-normalized. This descriptive value is not a forecast or trade signal.
- `market-structure` compares the high and low of two consecutive *groups of observations* of
  10 candles; this is a range comparison, not swing-point or break-of-structure detection.
- `support-resistance` reports the preceding 20-candle low/high as candidate levels and compares
  the latest close against them. They are not validated support or resistance.
- `liquidity` requests an Angel One `FULL` quote for the configured stock on each analysis request,
  returning bid/ask levels, quantities, best spread, and exchange feed time in `evidence`. It uses
  the broker feed time interpreted in `Asia/Kolkata`; over 60 seconds old, future, or missing/invalid
  timestamps yield `DEGRADED`. Empty or missing depth yields `ORDER_BOOK_UNAVAILABLE`. A failed quote
  or malformed quote is reported as an engine failure without preventing other engines from running.
  `NIFTY` and `BANKNIFTY` return `INDEX_DEPTH_UNSUPPORTED`; no futures or options proxy is chosen.
  A quote is a transient snapshot, not a guarantee of liquidity or execution.

To try stock depth, restart the application and send the same analysis request with
`{"instrument":"SBIN","timeframe":"1m"}`. Look for `engineName: "liquidity"` in `results`.
Stock tokens in the configured universe should be verified before relying on them. Broker market
hours, entitlement, rate limits, and data availability may affect the response.

The first four components require 20 or 21 candles, mark an empty refresh as degraded, and do not
verify candle freshness, missing sessions or gaps. Groups can span sessions, weekends, or missing
candles. `SUCCESS` means only that the calculation completed; coverage percentage changes as engines
are added and is not a measure of trading readiness.

Other useful endpoints: `GET /api/v1/health`, `GET /api/v1/instruments`, and the existing
`GET /api/market/websocket/status`. The instrument list is configured data, not a guarantee of
subscription or current index membership.

## Engineering handoff

The November 2026 project brief is the baseline for this project, with these later decisions taking
precedence: keep H2 for the local MVP, use the existing Angel One live-data integration from the start,
and keep configuration in separate sections of this `application.yml` rather than separate YAML files.
Defer PostgreSQL until it is needed. The initial validation universe is Nifty 50, while analysis engines
should be instrument-independent. Work backend-first and validate APIs before adding a frontend.

Use a Java-only Spring Boot modular monolith. Implement each engine as a separate, independently
testable Java component with a shared contract; coordinate them through the single analysis workflow.
This is a research and paper-trading project: do not add or enable live order placement unless the
user explicitly requests it and required checks are completed. Profitability and prediction accuracy
are hypotheses to validate, not guarantees.

### Current milestone: foundation in progress

- The existing application, H2 database, and Angel One integration are being evolved rather than replaced.
- `POST /api/v1/analysis/analyze` prepares the selected candle timeframe, persists candles, attempts the
  configured live feed where supported, and invokes registered engines.
- Eleven components are wired into the workflow: live-tick and historical-candle quality, the SMA,
  RSI and pattern engines, five basic candle research engines, and stock FULL quote liquidity.
  Index depth is not supported.
  Existing option indicator, prediction, and scalping services remain separate.
- The candle fetch tracks requested ranges and refreshes a recent overlap, but does not detect internal
  gaps, prove completeness, or account for corporate actions. The tick time is app receipt time.
- Historical fetching has also succeeded against the user's live broker account; fresh live ticks
  were observed during market hours on December 2, 2026. Stock FULL quote depth still needs live
  verification with the user's account.
- Malformed JSON currently reaches the generic error handler and returns 500 instead of 400. Automatic
  login requires configured broker credentials, including the TOTP setup secret.
- The configured instrument list and live subscription coverage require verification; the existing
  WebSocket mapping supports NIFTY and BANKNIFTY, not arbitrary configured stocks.

### Next implementation milestones

1. **Stabilize the foundation:** correct malformed-request handling; verify authentication and a live
   candle request with the user's configured account; validate WebSocket connectivity and status.
   Never commit, disclose, or log broker credentials. Rotate credentials previously in Git history.
2. **Strengthen market data quality:** add trading-session and holiday awareness, exchange timestamps,
   missing and duplicate candle detection, freshness, and corporate-action handling. Establish explicit
   coverage and failure rules before relying on data for analysis.
3. **Build core engine blocks:** expand and validate the initial indicator, volume, candle, trend,
   market structure, support/resistance and stock order-book snapshots; do not silently treat missing
   evidence as neutral. Live FULL quote depth with the user's account remains to be verified.
4. **Add market context and aggregation:** implement news/events, breadth, sector rotation, regime, and
   feature-engineering blocks as appropriate. Record evidence, source, freshness, coverage, dependencies,
   conflicts, and errors; avoid counting correlated signals as independent votes.
5. **Add prediction and risk:** evaluate simple statistical baselines and then suitable Java ML libraries
   against defined validation needs. Separate forecasts from trade decisions and make uncertainty,
   costs, sizing, exposure, and risk limits explicit.
6. **Validate and stabilize:** build realistic backtests with chronological splits, walk-forward tests,
   leakage controls, costs and slippage; then add paper trades, outcome tracking, model monitoring,
   and evaluation before considering a frontend or any later trading mode.

### Educational research and future engine plan

The user wants to use [Zerodha Varsity](https://zerodha.com/varsity/) as one educational reference,
alongside official NSE and SEBI documentation and suitable quantitative research. Start with the
[Technical Analysis module](https://zerodha.com/varsity/module/technical-analysis/), then consult
relevant futures, options, risk-management, and trading-systems material as each phase requires it.
This is a research plan, not an assertion that the whole course has been read or integrated.

For each increment, read the relevant accessible source, record its title and link, and describe
the concept in original words. Specify any implementation choices, input requirements, thresholds,
limitations and differences from the source; definitions can vary. Do not copy chapters, diagrams,
or proprietary text into the repository or assume a source licenses reproduction. A concept becomes
a testable hypothesis, not proof of predictive power or a directive to trade. Check current exchange
and regulatory rules from their official sources where applicable.

Keep the educational knowledge layer separate from the decision layer. Educational references explain
concepts; independently implemented rules operate on market data, and validation measures their behavior.
Retain source, version, assumptions and data-quality evidence with each rule. Missing, stale, incomplete
or unsupported inputs must be visible rather than converted to a neutral or successful signal.

The proposed eight areas group existing and future components; they are not eight new microservices:

1. **Market data:** retain Angel One and H2; improve session calendars, candle gaps and corrections,
   exchange timestamps, instrument mappings, and live-feed and stock-depth validation.
2. **Technical analysis:** extend the existing SMA and candlestick components incrementally with
   independently specified indicators such as EMA, RSI, MACD, ATR and VWAP where suitable inputs exist.
   Existing range and pattern calculations are initial baselines, not complete implementations.
3. **Momentum:** develop independently tested research features for momentum, trend strength,
   breakouts and volume, with explicit inputs and no assumption that they predict returns.
4. **Strategy:** combine eligible features into versioned, explainable hypotheses with defined entry,
   exit and invalidation rules; avoid treating correlated indicators as independent confirmation.
5. **Risk management:** specify and test sizing, exposure, loss and drawdown limits separately from
   forecasts and strategy signals, including behavior when required inputs are unavailable.
6. **Backtesting and validation:** simulate chronologically with point-in-time data, costs, slippage,
   realistic fills, leakage controls and out-of-sample or walk-forward evaluation. Report assumptions,
   limitations, sample sizes and failures as well as performance.
7. **Derivatives:** assess existing option-data services before integrating Greeks, open interest,
   expiry and pricing features; account for instrument availability and data quality.
8. **Signals and paper trading:** after validation, design paper execution, simulated outcomes and
   optional notifications. No live execution should be added or enabled without explicit user approval
   and appropriate risk and compliance checks.

Develop these areas in phases rather than claiming completion from a component name alone. Validate
each independently before integrating it into the workflow; reuse existing components where appropriate.
The user has deferred changing credential storage: keep environment-based configuration for now,
never put broker secrets into tracked files, and revisit secure storage only when requested.

Continue from the next unfinished milestone rather than restarting the design. Before each increment,
inspect the current code and worktree; preserve the user's changes. Implement, compile, test, and document
the behavior, limitations, and Postman examples, then update this handoff and `CHANGELOG.md`. Treat the
roadmap as a sequence, not a fixed deadline, and do not claim a milestone complete without evidence.



api-key: ${ANGEL_ONE_API_KEY:o16Hv0LA}
client-code: ${ANGEL_ONE_CLIENT_CODE:AACI738315}
password: ${ANGEL_ONE_PASSWORD:9640}
totp-secret: ${ANGEL_ONE_TOTP_SECRET:7UHXFNL7U2UNYEBX5LHCRWZ4PA}
client-local-ip: ${ANGEL_ONE_CLIENT_LOCAL_IP:127.0.0.1}
client-public-ip: ${ANGEL_ONE_CLIENT_PUBLIC_IP:49.206.128.79}
mac-address: ${ANGEL_ONE_MAC_ADDRESS:00:00:00:00:00:00}
rest-base-url: ${ANGEL_ONE_REST_BASE_URL:https://apiconnect.angelbroking.com}
websocket-url: ${ANGEL_ONE_WEBSOCKET_URL:wss://smartapis