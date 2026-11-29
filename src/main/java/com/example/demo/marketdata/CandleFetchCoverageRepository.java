package com.example.demo.marketdata;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CandleFetchCoverageRepository extends JpaRepository<CandleFetchCoverage, Long> {
    Optional<CandleFetchCoverage> findByExchangeAndSymbolTokenAndTimeframe(
            String exchange, String symbolToken, String timeframe);
}
