# Changelog

## Unreleased

- Added the shared analysis-engine contract, workflow endpoint, and live-tick freshness engine.
- Added Angel One historical candle preparation for selected 1-minute or daily timeframes, H2 persistence,
  incremental range refresh, and explicit data/feed status.
- Kept H2 and the existing Angel One integration. PostgreSQL migration and additional engines remain future work.
- Removed broker credential defaults from YAML; environment configuration and credential rotation are required.
- Documented the current milestone, outstanding issues, and incremental engineering roadmap in `README.md`.
