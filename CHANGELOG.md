# Changelog

## Unreleased

- Added server-generated HTTP correlation IDs, sanitized engine/provider error handling and
  metadata-only workflow/engine audit records; audit persistence failures fail the analysis request.
- Return HTTP 400 for malformed or missing JSON bodies.
- Documented the decision to organize new work by capability, drawing on `transaction_workflow`
  without wholesale restructuring.
- Added an independent market-regime research engine using 20- and 50-candle SMA alignment.
- Added a degraded EMA(20)/EMA(50) crossover research observation, without simulated or live execution.
- Exclude and report valid historical candles returned outside a requested fetch range; empty in-range
  refreshes retain stored data without advancing coverage, while malformed candles still fail.
- Added an optional manually maintained session calendar with explicit unknown-date and candle-freshness
  evidence; no calendar dates are supplied or automatically verified.
- Store binary WebSocket exchange timestamps separately and use them for live feed freshness; report
  missing exchange times explicitly. Candle engines remain degraded while their input quality is unverified.
- Added degraded-engine count and clarified the existing coverage percentage without changing its formula.
- Checked RSI against a published Wilder-style example; EMA and MACD still require independent
  charting-platform comparisons with matching seeds and lookbacks.
- Extended historical candle quality checks to all supported intraday intervals, reporting irregular
  spacing separately without claiming full session or calendar completeness.
- Added an independent MACD(12,26,9) research engine using completed candles and SMA-seeded EMAs.
- Added an independent EMA(20) research engine using completed candles and an SMA seed.
- Added a momentum research engine measuring 10-observation close-to-close percentage change;
  results remain degraded while candle quality is unverified.
- Added Angel One 3m, 5m, 10m, 15m, 30m and 1h candle timeframes, configurable intraday lookback,
  request-limit checks, and interval-aware completion and pattern adjacency.
- Added an independent RSI(14) research engine using completed candles and Wilder smoothing;
  results remain degraded until candle freshness and completeness can be verified.
- Added a historical candle quality engine that identifies potential same-date minute gaps without
  asserting calendar completeness, and rejects duplicate timestamps within each broker response.
- Documented the Varsity-informed research handoff, eight proposed engine areas, validation sequence,
  and continued use of Angel One and H2.
- Added stock bid/ask depth and spread snapshots from Angel One FULL quotes to the liquidity engine;
  indices, stale/missing snapshots and broker failures are reported explicitly.
- Added initial independent volume, trend, market-structure, and support/resistance research
  calculations; the liquidity component explicitly reports unavailable order-book data.
- Added an independent candlestick-pattern engine and enum for doji, hammer, shooting star,
  bullish/bearish engulfing, and bullish/bearish harami; pair evaluation requires adjacent candles.
- Added an independent candle indicator engine for 20- and 50-period simple moving averages, with
  completed-candle, insufficient-data, and empty-refresh handling.
- Added the shared analysis-engine contract, workflow endpoint, and live-tick freshness engine.
- Added Angel One historical candle preparation for selected 1-minute or daily timeframes, H2 persistence,
  incremental range refresh, and explicit data/feed status.
- Kept H2 and the existing Angel One integration. PostgreSQL migration and additional engines remain future work.
- Removed broker credential defaults from YAML; environment configuration and credential rotation are required.
- Documented the current milestone, outstanding issues, and incremental engineering roadmap in `README.md`.
