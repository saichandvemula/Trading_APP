package com.example.demo.analysis.dataquality;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "trading.calendar")
public record ManualTradingCalendar(String source, Map<LocalDate, Session> sessions) {
    public ManualTradingCalendar {
        sessions = sessions == null ? Map.of() : Map.copyOf(sessions);
        if (!sessions.isEmpty() && (source == null || source.isBlank())) {
            throw new IllegalArgumentException("A source is required for the manual trading calendar");
        }
        sessions.forEach((date, session) -> {
            if (session == null || (session.closed() && (session.open() != null || session.close() != null))
                    || (!session.closed() && (session.open() == null || session.close() == null
                    || !session.open().isBefore(session.close())))) {
                throw new IllegalArgumentException("Invalid manual trading session for " + date);
            }
        });
    }

    public record Session(boolean closed, LocalTime open, LocalTime close) {
    }
}
