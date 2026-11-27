package dev.motdev.inbox;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Applies every delivery. Correct only if the broker never redelivers, which no broker promises. */
@Service
public class NaiveHandler {

    private final JdbcTemplate jdbc;

    public NaiveHandler(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public void handle(OrderPaid event) {
        Points.credit(jdbc, event);
    }
}
