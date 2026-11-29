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
