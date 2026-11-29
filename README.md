# Trading research platform

The application is a Java/Spring Boot modular monolith using H2 and the existing Angel One integration.
The analysis workflow currently includes one separate engine: live-tick freshness. It is not a forecast
or a trading recommendation. Live order placement is not part of this workflow.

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

Use `1m` for one-minute candles or `1d` for daily candles. Defaults are the previous 5 and 60 calendar
days respectively, from midnight in `Asia/Kolkata` through the current minute. Only the selected
timeframe is fetched per request. Configure `trading.candles` in `application.yml` to change the
lookbacks and the refresh overlap, which defaults to one day.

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

For NIFTY and BANKNIFTY, if their WebSocket tokens are configured and the feed is enabled, the workflow
also starts or reuses the connection and waits up to five seconds. `liveFeed.status` reports whether it
is connected, still connecting, disabled, failed, or not configured. A connection does not guarantee
a tick has arrived. Other instruments can use configured historical tokens, but the current live-tick
mapping is limited to these two indices.

The market-data-quality engine checks the latest **stored WebSocket tick** and returns `FRESH`, `STALE`,
or `NO_DATA`. Its timestamp is the app's receipt time, not an exchange timestamp. The 60-second default
freshness limit is configured under `trading.data-quality`. `confidence` and `coveragePercent` are
implementation indicators, not calibrated prediction probabilities.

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
- Only the market-data-quality engine is wired into the workflow; it checks latest tick freshness.
  Existing indicator, prediction, and scalping services are not yet integrated as workflow engines.
- The candle fetch tracks requested ranges and refreshes a recent overlap, but does not detect internal
  gaps, prove completeness, or account for corporate actions. The tick time is app receipt time.
- Historical fetching and workflow behavior have been tested with a mocked broker; a successful
  end-to-end live broker request has not yet been confirmed.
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
3. **Build core engine blocks:** independently test and integrate indicator, volume, candle, trend,
   market structure, support/resistance, and liquidity engines. Reuse existing logic only after checking
   its assumptions and data requirements; do not silently treat missing evidence as neutral.
4. **Add market context and aggregation:** implement news/events, breadth, sector rotation, regime, and
   feature-engineering blocks as appropriate. Record evidence, source, freshness, coverage, dependencies,
   conflicts, and errors; avoid counting correlated signals as independent votes.
5. **Add prediction and risk:** evaluate simple statistical baselines and then suitable Java ML libraries
   against defined validation needs. Separate forecasts from trade decisions and make uncertainty,
   costs, sizing, exposure, and risk limits explicit.
6. **Validate and stabilize:** build realistic backtests with chronological splits, walk-forward tests,
   leakage controls, costs and slippage; then add paper trades, outcome tracking, model monitoring,
   and evaluation before considering a frontend or any later trading mode.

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